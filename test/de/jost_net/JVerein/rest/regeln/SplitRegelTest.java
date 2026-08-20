package de.jost_net.JVerein.rest.regeln;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.jost_net.JVerein.rest.regeln.SplitRegel.Zeile;

class SplitRegelTest
{

  private static Zeile z(long id, Long splitId, Integer typ, String betrag)
  {
    return new Zeile(id, splitId, typ, new BigDecimal(betrag));
  }

  @Test
  @DisplayName("Echte Gruppe 8822 aus der Produktionsdatenbank ist gueltig")
  void echteGruppeIstGueltig()
  {
    // 8822 | T1 | 58,00 ; 8823 | T2 | -58,00 ; 8824 | T3 | 20,00 ; 8825 | T3 | 38,00
    List<Zeile> g = List.of(
        z(8822L, 8822L, 1, "58.00"),
        z(8823L, 8822L, 2, "-58.00"),
        z(8824L, 8822L, 3, "20.00"),
        z(8825L, 8822L, 3, "38.00"));
    assertEquals(List.of(), SplitRegel.pruefe(g));
  }

  @Test
  @DisplayName("Echte Gruppe 168 mit zwei negativen Teilen ist gueltig")
  void negativeGruppeIstGueltig()
  {
    List<Zeile> g = List.of(
        z(168L, 168L, 1, "-146.00"),
        z(514L, 168L, 2, "146.00"),
        z(515L, 168L, 3, "-6.00"),
        z(516L, 168L, 3, "-140.00"));
    assertTrue(SplitRegel.istGueltig(g));
  }

  @Test
  @DisplayName("Realer Fall 8516: Hauptbuchung ohne splitTyp, Teil zeigt auf sie")
  void hauptbuchungOhneTypWirdErkannt()
  {
    // 8516 war -73,00 ohne splitId/splitTyp, 8906 trug splitId=8516, splitTyp=3.
    // Beide zaehlten dadurch voll -> -146,00 statt -73,00 im Saldo.
    List<Zeile> g = List.of(
        new Zeile(8516L, null, null, new BigDecimal("-73.00")),
        z(8906L, 8516L, 3, "-73.00"));
    List<String> f = SplitRegel.pruefe(g);
    assertFalse(f.isEmpty(), "kaputte Gruppe muss Befunde liefern");
    assertTrue(f.stream().anyMatch(s -> s.contains("Hauptbuchung (Typ 1)")),
        "fehlende Hauptbuchung muss gemeldet werden, war: " + f);
    assertTrue(f.stream().anyMatch(s -> s.contains("Gegenbuchung (Typ 2)")),
        "fehlende Gegenbuchung muss gemeldet werden, war: " + f);
  }

  @Test
  @DisplayName("Summe der Teile weicht ab")
  void summeStimmtNicht()
  {
    List<Zeile> g = List.of(
        z(1L, 1L, 1, "100.00"),
        z(2L, 1L, 2, "-100.00"),
        z(3L, 1L, 3, "60.00"),
        z(4L, 1L, 3, "30.00"));
    List<String> f = SplitRegel.pruefe(g);
    assertTrue(f.stream().anyMatch(s -> s.contains("Differenz 10.00")),
        "Differenz muss beziffert werden, war: " + f);
  }

  @Test
  @DisplayName("Gegenbuchung mit falschem Vorzeichen")
  void gegenbuchungFalsch()
  {
    List<Zeile> g = List.of(
        z(1L, 1L, 1, "50.00"),
        z(2L, 1L, 2, "50.00"),
        z(3L, 1L, 3, "50.00"));
    assertTrue(SplitRegel.pruefe(g).stream().anyMatch(s -> s.contains("-50.00")));
  }

  @Test
  @DisplayName("Hauptbuchung mit fremder splitId")
  void hauptbuchungMitFremderSplitId()
  {
    List<Zeile> g = List.of(
        z(1L, 99L, 1, "10.00"),
        z(2L, 99L, 2, "-10.00"),
        z(3L, 99L, 3, "10.00"));
    assertTrue(SplitRegel.pruefe(g).stream()
        .anyMatch(s -> s.contains("muss der eigenen id entsprechen")));
  }

  @Test
  @DisplayName("DOUBLE-Drift aus den Echtdaten darf die Regel nicht kippen")
  void doubleDriftWirdToleriert()
  {
    // Gruppe 4084: Typ1 -14999.82 gegen Summe -14999.820000000002
    List<Zeile> g = List.of(
        new Zeile(4084L, 4084L, 1, BigDecimal.valueOf(-14999.82)),
        new Zeile(4085L, 4084L, 2, BigDecimal.valueOf(14999.82)),
        new Zeile(4086L, 4084L, 3, BigDecimal.valueOf(-7499.91)),
        new Zeile(4087L, 4084L, 3, BigDecimal.valueOf(-7499.910000000002)));
    assertEquals(List.of(), SplitRegel.pruefe(g),
        "Cent-Rundung muss die Binaerdrift schlucken");
  }

  @Test
  @DisplayName("Unbekannter splitTyp wird gemeldet")
  void unbekannterTyp()
  {
    List<Zeile> g = List.of(
        z(1L, 1L, 1, "10.00"),
        z(2L, 1L, 2, "-10.00"),
        z(3L, 1L, 3, "10.00"),
        z(4L, 1L, 7, "0.00"));
    assertTrue(SplitRegel.pruefe(g).stream().anyMatch(s -> s.contains("splitTyp 7")));
  }

  @Test
  @DisplayName("Leere Gruppe")
  void leereGruppe()
  {
    assertFalse(SplitRegel.pruefe(List.of()).isEmpty());
  }
}
