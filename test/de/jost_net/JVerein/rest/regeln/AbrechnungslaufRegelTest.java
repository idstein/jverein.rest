package de.jost_net.JVerein.rest.regeln;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.jost_net.JVerein.rest.regeln.AbrechnungslaufRegel.Zeile;

class AbrechnungslaufRegelTest
{

  private static BigDecimal e(String s)
  {
    return new BigDecimal(s);
  }

  /** Ein Lauf: eine Gegenbuchung ueber -summe, dazu n Einzelbuchungen. */
  private static List<Zeile> lauf(String gegen, String... einzel)
  {
    List<Zeile> z = new ArrayList<>();
    z.add(new Zeile(1, e(gegen), null));
    long id = 2;
    for (String s : einzel)
    {
      z.add(new Zeile(id++, e(s), id));
    }
    return z;
  }

  @Test
  @DisplayName("Ausgeglichener Lauf ergibt keinen Befund")
  void ausgeglichen()
  {
    assertEquals(List.of(),
        AbrechnungslaufRegel.pruefe(53, lauf("-1101.00", "500.00", "601.00")));
  }

  @Test
  @DisplayName("Realer Lauf 59: Gegenbuchung -37218, Einzelbuchungen 37145")
  void lauf59()
  {
    // Die Differenz von 73,00 ist genau der Betrag, der auch beim Geldtransit
    // 2025 fehlt. Der Befund muss die Zahl nennen, sonst hilft er nicht weiter.
    List<Zeile> z = lauf("-37218.00", "37145.00");
    List<String> b = AbrechnungslaufRegel.pruefe(59, z);
    assertEquals(1, b.size(), b.toString());
    assertTrue(b.get(0).contains("-73.00"), b.get(0));
    assertTrue(b.get(0).contains("59"), b.get(0));
  }

  @Test
  @DisplayName("Realer Lauf 55: 72,00 zu viel auf der Einzelseite")
  void lauf55()
  {
    List<String> b = AbrechnungslaufRegel.pruefe(55, lauf("-3218.00", "3290.00"));
    assertEquals(1, b.size());
    assertTrue(b.get(0).contains("72.00"), b.get(0));
  }

  @Test
  @DisplayName("Cent-Toleranz: Binaerdrift ist kein Befund")
  void drift()
  {
    // BETRAG ist DOUBLE. Ein Lauf mit 524 Buchungen sammelt Drift an; exakter
    // Vergleich meldete dann Laeufe, die in Cent aufgehen.
    List<Zeile> z = new ArrayList<>();
    z.add(new Zeile(1, e("-1000.00"), null));
    z.add(new Zeile(2, e("999.999999999998"), 10L));
    z.add(new Zeile(3, e("0.000000000002"), 11L));
    assertEquals(List.of(), AbrechnungslaufRegel.pruefe(1, z));
  }

  @Test
  @DisplayName("Lauf ohne Gegenbuchung: Beobachtung, aber nur Befund wenn er nicht aufgeht")
  void ohneGegenbuchung()
  {
    // Realer Lauf 14: 6 Buchungen, alle mit Sollbuchung, Summe 273.
    List<Zeile> z = List.of(new Zeile(1, e("273.00"), 10L));
    assertTrue(AbrechnungslaufRegel.beobachtung(14, z).contains("nicht erkennbar"));
    assertEquals(1, AbrechnungslaufRegel.pruefe(14, z).size());
  }

  @Test
  @DisplayName("Ungewoehnliche Zusammensetzung allein ist kein Fehler")
  void vieleOhneSollbuchung()
  {
    // Realer Lauf 102: 47 ohne und 46 mit Sollbuchung - und er geht auf.
    // Wer die Zusammensetzung zur Regel macht, meldet ihn faelschlich.
    List<Zeile> z = new ArrayList<>();
    z.add(new Zeile(1, e("-2378.00"), null));
    z.add(new Zeile(2, e("-1000.00"), null));
    z.add(new Zeile(3, e("3378.00"), 10L));

    assertEquals(List.of(), AbrechnungslaufRegel.pruefe(102, z), "er geht auf");
    assertTrue(AbrechnungslaufRegel.beobachtung(102, z).contains("2 Buchungen"));
    assertEquals(2, AbrechnungslaufRegel.anzahlOhneSollbuchung(z));
  }

  @Test
  @DisplayName("Uebliche Form wird nicht kommentiert")
  void keineBeobachtung()
  {
    assertNull(AbrechnungslaufRegel.beobachtung(53, lauf("-100.00", "100.00")));
  }

  @Test
  @DisplayName("Leerer Lauf ist kein Fehler")
  void leer()
  {
    assertEquals(List.of(), AbrechnungslaufRegel.pruefe(1, List.of()));
    assertEquals(List.of(), AbrechnungslaufRegel.pruefe(1, null));
    assertNull(AbrechnungslaufRegel.beobachtung(1, List.of()));
  }
}
