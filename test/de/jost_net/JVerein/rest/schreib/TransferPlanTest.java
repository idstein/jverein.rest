package de.jost_net.JVerein.rest.schreib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.jost_net.JVerein.rest.regeln.TransitRegel;
import de.jost_net.JVerein.rest.schreib.TransferPlan.Angabe;
import de.jost_net.JVerein.rest.schreib.TransferPlan.Paar;

class TransferPlanTest
{

  private static final LocalDate HEUTE = LocalDate.of(2026, 8, 21);

  private static Angabe gut()
  {
    return new Angabe(4L, 7L, new BigDecimal("250.00"), LocalDate.of(2026, 8, 12),
        "Geldtransit Kasse zu Bank", 42L, null, null, null);
  }

  @Test
  @DisplayName("Aus einer Angabe werden zwei Buchungen, die sich aufheben")
  void zweiSeiten()
  {
    assertEquals(List.of(), TransferPlan.pruefe(gut(), HEUTE));
    Paar p = TransferPlan.paar(gut());

    assertEquals(4L, p.abgang().kontoId());
    assertEquals(new BigDecimal("-250.00"), p.abgang().betrag());
    assertEquals(7L, p.zugang().kontoId());
    assertEquals(new BigDecimal("250.00"), p.zugang().betrag());
    assertEquals(p.abgang().datum(), p.zugang().datum());
    assertEquals(p.abgang().buchungsartId(), p.zugang().buchungsartId(),
        "beide Seiten brauchen dieselbe Buchungsart");
  }

  @Test
  @DisplayName("Das Paar erfuellt die Transitregel aus Stufe 0")
  void erfuelltTransitregel()
  {
    Paar p = TransferPlan.paar(gut());
    List<TransitRegel.Zeile> zeilen = List.of(
        new TransitRegel.Zeile(1, p.abgang().kontoId(), p.abgang().betrag(), "1795"),
        new TransitRegel.Zeile(2, p.zugang().kontoId(), p.zugang().betrag(), "1795"));

    assertEquals(List.of(), TransitRegel.pruefePaar(zeilen));
    assertEquals(0, TransitRegel.saldo(zeilen).signum());
  }

  @Test
  @DisplayName("Dasselbe Konto auf beiden Seiten waere keine Umbuchung")
  void gleichesKonto()
  {
    Angabe a = new Angabe(4L, 4L, new BigDecimal("10.00"), HEUTE, "x", 42L, null, null,
        null);
    assertTrue(TransferPlan.pruefe(a, HEUTE).stream()
        .anyMatch(b -> b.contains("dasselbe Konto")), TransferPlan.pruefe(a, HEUTE).toString());
  }

  @Test
  @DisplayName("Die Richtung steckt in den Konten, nicht im Vorzeichen")
  void negativerBetragAbgelehnt()
  {
    // Sonst gaebe es zwei Schreibweisen fuer dieselbe Umbuchung, und die
    // zweite kehrt sie unbemerkt um.
    Angabe a = new Angabe(4L, 7L, new BigDecimal("-10.00"), HEUTE, "x", 42L, null, null,
        null);
    assertTrue(TransferPlan.pruefe(a, HEUTE).stream()
        .anyMatch(b -> b.contains("groesser als null")));

    Angabe null0 = new Angabe(4L, 7L, BigDecimal.ZERO, HEUTE, "x", 42L, null, null, null);
    assertTrue(TransferPlan.pruefe(null0, HEUTE).stream()
        .anyMatch(b -> b.contains("groesser als null")));
  }

  @Test
  @DisplayName("Pflichtangaben werden einzeln benannt")
  void pflichtangaben()
  {
    Angabe leer = new Angabe(null, null, null, null, null, null, null, null, null);
    List<String> b = TransferPlan.pruefe(leer, HEUTE);
    assertTrue(b.stream().anyMatch(x -> x.startsWith("vonKonto")), b.toString());
    assertTrue(b.stream().anyMatch(x -> x.startsWith("nachKonto")), b.toString());
    assertTrue(b.stream().anyMatch(x -> x.startsWith("betrag")), b.toString());
    assertTrue(b.stream().anyMatch(x -> x.startsWith("datum")), b.toString());
    assertTrue(b.stream().anyMatch(x -> x.startsWith("buchungsart")), b.toString());
  }

  @Test
  @DisplayName("Die Datumsgrenzen von JVerein gelten auch hier")
  void datumsgrenzen()
  {
    Angabe zuWeit = new Angabe(4L, 7L, new BigDecimal("10.00"),
        HEUTE.plusYears(11), "x", 42L, null, null, null);
    assertTrue(TransferPlan.pruefe(zuWeit, HEUTE).stream()
        .anyMatch(b -> b.contains("Zukunft")));
  }
}
