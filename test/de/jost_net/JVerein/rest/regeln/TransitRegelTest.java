package de.jost_net.JVerein.rest.regeln;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.jost_net.JVerein.rest.regeln.TransitRegel.Zeile;

class TransitRegelTest
{

  private static Zeile z(long id, long konto, String betrag)
  {
    return new Zeile(id, konto, new BigDecimal(betrag), "13720");
  }

  @Test
  @DisplayName("Echtes Paar vom 12.08.2026 ist gueltig")
  void echtesPaarGueltig()
  {
    List<Zeile> p = List.of(z(9020L, 6L, "6200.00"), z(9024L, 4L, "-6200.00"));
    assertEquals(List.of(), TransitRegel.pruefePaar(p));
  }

  @Test
  @DisplayName("Nur eine Buchung ist kein Transit")
  void einzelneBuchung()
  {
    List<Zeile> p = List.of(z(6373L, 4L, "-73.00"));
    assertTrue(TransitRegel.pruefePaar(p).stream()
        .anyMatch(s -> s.contains("genau zwei Buchungen")));
  }

  @Test
  @DisplayName("Gleiches Konto auf beiden Seiten")
  void gleichesKonto()
  {
    List<Zeile> p = List.of(z(1L, 4L, "50.00"), z(2L, 4L, "-50.00"));
    assertTrue(TransitRegel.pruefePaar(p).stream()
        .anyMatch(s -> s.contains("demselben Konto")));
  }

  @Test
  @DisplayName("Betraege gleichen sich nicht aus")
  void saldoUngleichNull()
  {
    List<Zeile> p = List.of(z(1L, 4L, "50.00"), z(2L, 6L, "-40.00"));
    assertTrue(TransitRegel.pruefePaar(p).stream()
        .anyMatch(s -> s.contains("Saldo 10.00")));
  }

  @Test
  @DisplayName("Unterschiedliche Buchungsart auf beiden Seiten")
  void buchungsartUngleich()
  {
    List<Zeile> p = List.of(
        new Zeile(1L, 4L, new BigDecimal("50.00"), "13720"),
        new Zeile(2L, 6L, new BigDecimal("-50.00"), "52000"));
    assertTrue(TransitRegel.pruefePaar(p).stream()
        .anyMatch(s -> s.contains("dieselbe Buchungsart")));
  }

  @Test
  @DisplayName("Nullbetrag ist kein sinnvoller Transit")
  void nullBetrag()
  {
    List<Zeile> p = List.of(z(1L, 4L, "0.00"), z(2L, 6L, "0.00"));
    assertFalse(TransitRegel.istGueltigesPaar(p));
  }

  @Test
  @DisplayName("Saldo als Befund: 2025 fehlen 73,00")
  void saldoAlsBefund()
  {
    // vereinfachtes Abbild des Jahres 2025: alles paarig ausser Buchung 6373
    List<Zeile> jahr = List.of(
        z(1L, 4L, "-100.00"), z(2L, 6L, "100.00"),
        z(3L, 4L, "-250.00"), z(4L, 6L, "250.00"),
        z(6373L, 4L, "-73.00"));
    assertEquals(new BigDecimal("-73.00"), TransitRegel.saldo(jahr));
  }

  @Test
  @DisplayName("Ausgeglichener Bestand hat Saldo 0,00")
  void saldoAusgeglichen()
  {
    List<Zeile> jahr = List.of(z(1L, 4L, "-100.00"), z(2L, 6L, "100.00"));
    assertEquals(0, TransitRegel.saldo(jahr).signum());
  }
}
