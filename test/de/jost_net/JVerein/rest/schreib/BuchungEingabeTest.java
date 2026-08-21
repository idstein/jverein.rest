package de.jost_net.JVerein.rest.schreib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BuchungEingabeTest
{

  private static final LocalDate HEUTE = LocalDate.of(2026, 8, 21);

  private static BuchungEingabe mit(Long konto, LocalDate datum, String betrag)
  {
    return new BuchungEingabe(konto, datum, betrag == null ? null : new BigDecimal(betrag),
        null, null, null, null, null, null, null, null, null, null, null);
  }

  @Test
  @DisplayName("Konto, Datum und Betrag sind Pflicht - wie in BuchungImpl.plausi()")
  void pflichtfelder()
  {
    List<String> b = BuchungEingabe.leer().pruefe(HEUTE);
    assertEquals(3, b.size(), b.toString());
    assertTrue(b.stream().anyMatch(x -> x.startsWith("konto")), b.toString());
    assertTrue(b.stream().anyMatch(x -> x.startsWith("datum")), b.toString());
    assertTrue(b.stream().anyMatch(x -> x.startsWith("betrag")), b.toString());
  }

  @Test
  @DisplayName("Vollstaendige Angabe ergibt keinen Befund")
  void vollstaendig()
  {
    assertEquals(List.of(), mit(4L, HEUTE, "73.00").pruefe(HEUTE));
  }

  @Test
  @DisplayName("Betrag null ist ein Betrag, nicht ein fehlender")
  void betragNull()
  {
    // Eine Buchung ueber 0,00 ist fachlich zulaessig; fehlend ist etwas anderes.
    assertEquals(List.of(), mit(4L, HEUTE, "0.00").pruefe(HEUTE));
  }

  @Test
  @DisplayName("Zehn Jahre voraus ist erlaubt, elf nicht")
  void grenzeZukunft()
  {
    assertEquals(List.of(), mit(4L, HEUTE.plusYears(10), "1.00").pruefe(HEUTE));
    List<String> b = mit(4L, HEUTE.plusYears(10).plusDays(1), "1.00").pruefe(HEUTE);
    assertEquals(1, b.size(), b.toString());
    assertTrue(b.get(0).contains("Zukunft"), b.get(0));
  }

  @Test
  @DisplayName("Fuenfzig Jahre zurueck ist erlaubt, einundfuenfzig nicht")
  void grenzeVergangenheit()
  {
    assertEquals(List.of(), mit(4L, HEUTE.minusYears(50), "1.00").pruefe(HEUTE));
    List<String> b = mit(4L, HEUTE.minusYears(50).minusDays(1), "1.00").pruefe(HEUTE);
    assertEquals(1, b.size(), b.toString());
    assertTrue(b.get(0).contains("zurueck"), b.get(0));
  }

  @Test
  @DisplayName("Bei einer Aenderung ist ein nicht angegebenes Feld kein Fehler")
  void aenderungTeilweise()
  {
    BuchungEingabe nurZweck = new BuchungEingabe(null, null, null, "neuer Zweck", null,
        null, null, null, null, null, null, null, null, null);
    assertEquals(List.of(), nurZweck.pruefeAenderung(HEUTE));
    assertFalse(nurZweck.istLeer());
  }

  @Test
  @DisplayName("Eine Aenderung ohne ein einziges Feld waere wirkungslos")
  void aenderungLeer()
  {
    List<String> b = BuchungEingabe.leer().pruefeAenderung(HEUTE);
    assertEquals(1, b.size(), b.toString());
    assertTrue(b.get(0).contains("Kein Feld"), b.get(0));
  }

  @Test
  @DisplayName("Auch bei einer Aenderung gelten die Datumsgrenzen")
  void aenderungDatumsgrenze()
  {
    BuchungEingabe weit = new BuchungEingabe(null, HEUTE.plusYears(20), null, null, null,
        null, null, null, null, null, null, null, null, null);
    assertFalse(weit.pruefeAenderung(HEUTE).isEmpty());
  }
}
