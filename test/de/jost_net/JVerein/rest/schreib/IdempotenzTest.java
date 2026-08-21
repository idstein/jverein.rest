package de.jost_net.JVerein.rest.schreib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class IdempotenzTest
{

  private final AtomicLong uhr = new AtomicLong(1_000_000);

  private Idempotenz merker(long lebensdauer, int hoechstzahl)
  {
    return new Idempotenz(lebensdauer, hoechstzahl, uhr::get);
  }

  @Test
  @DisplayName("Wiederholung mit demselben clientRef liefert dieselbe Antwort")
  void wiederholungLiefertDasGleiche()
  {
    Idempotenz i = merker(10_000, 100);
    assertNull(i.frueheres("abc"));

    i.merke("abc", Map.of("id", 4711L));
    assertEquals(Map.of("id", 4711L), i.frueheres("abc"));
  }

  @Test
  @DisplayName("Verschiedene Schluessel sind verschiedene Vorgaenge")
  void verschiedeneSchluessel()
  {
    Idempotenz i = merker(10_000, 100);
    i.merke("a", Map.of("id", 1L));
    i.merke("b", Map.of("id", 2L));
    assertEquals(Map.of("id", 1L), i.frueheres("a"));
    assertEquals(Map.of("id", 2L), i.frueheres("b"));
  }

  @Test
  @DisplayName("Ohne clientRef wird nichts gemerkt - zwei gleiche Buchungen sind zwei")
  void ohneSchluessel()
  {
    // Inhaltliches Hashing scheidet aus: 222 Buchungen in den Echtdaten teilen
    // sich Konto, Datum, Betrag und Zweck.
    Idempotenz i = merker(10_000, 100);
    i.merke(null, Map.of("id", 1L));
    i.merke("", Map.of("id", 2L));
    i.merke("   ", Map.of("id", 3L));
    assertNull(i.frueheres(null));
    assertNull(i.frueheres(""));
    assertNull(i.frueheres("   "));
    assertEquals(0, i.groesse());
  }

  @Test
  @DisplayName("Nach der Lebensdauer wird der Eintrag vergessen")
  void verfaellt()
  {
    Idempotenz i = merker(10_000, 100);
    i.merke("abc", Map.of("id", 1L));
    uhr.addAndGet(9_999);
    assertNotNull(i.frueheres("abc"));
    uhr.addAndGet(2);
    assertNull(i.frueheres("abc"));
    assertEquals(0, i.groesse());
  }

  @Test
  @DisplayName("Der Merker waechst nicht unbegrenzt")
  void begrenzt()
  {
    Idempotenz i = merker(1_000_000, 3);
    i.merke("a", Map.of("n", 1));
    i.merke("b", Map.of("n", 2));
    i.merke("c", Map.of("n", 3));
    i.merke("d", Map.of("n", 4));

    assertEquals(3, i.groesse());
    assertNull(i.frueheres("a"), "der aelteste faellt heraus");
    assertNotNull(i.frueheres("d"));
  }

  @Test
  @DisplayName("Benutzte Eintraege bleiben laenger als unbenutzte")
  void zuletztBenutztBleibt()
  {
    Idempotenz i = merker(1_000_000, 2);
    i.merke("a", Map.of("n", 1));
    i.merke("b", Map.of("n", 2));
    i.frueheres("a"); // a wird benutzt
    i.merke("c", Map.of("n", 3));

    assertNotNull(i.frueheres("a"));
    assertNull(i.frueheres("b"), "b war am laengsten unbenutzt");
  }

  @Test
  @DisplayName("Das gemerkte Ergebnis ist unveraenderlich")
  void ergebnisUnveraenderlich()
  {
    Idempotenz i = merker(10_000, 100);
    java.util.Map<String, Object> m = new java.util.HashMap<>();
    m.put("id", 1L);
    i.merke("abc", m);
    m.put("id", 2L);

    assertEquals(1L, i.frueheres("abc").get("id"),
        "eine spaetere Aenderung am uebergebenen Map darf nichts umschreiben");
  }
}
