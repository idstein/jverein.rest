package de.jost_net.JVerein.rest.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StammdatenAbfrageTest
{

  @Test
  @DisplayName("Konten: ohne Filter alle, mit Filter ohne aufgeloeste")
  void kontenFilter()
  {
    Abfrage alle = StammdatenAbfrage.konten(null);
    // nicht auf "WHERE" pruefen: die Unterabfrage fuer anzahl_buchungen traegt
    // selbst eines. Gemeint ist die WHERE-Klausel der Hauptabfrage.
    assertFalse(alle.sql().contains("\n WHERE "));
    assertTrue(alle.parameter().isEmpty());

    Abfrage offen = StammdatenAbfrage.konten(Boolean.TRUE);
    assertTrue(offen.sql().contains("k.aufloesung IS NULL"));

    // FALSE heisst "auch die aufgeloesten", nicht "nur die aufgeloesten"
    assertFalse(StammdatenAbfrage.konten(Boolean.FALSE).sql().contains("\n WHERE "));
  }

  @Test
  @DisplayName("Konten tragen die Kontoart mit - sonst ist ein Anlagenkonto nicht erkennbar")
  void kontoartKommtMit()
  {
    // Der Schluessel fuer Anlagenkonto ist 2, aber das darf nirgends im Code
    // stehen. Die Zuordnung liefert das Enum von JVerein, nicht diese Abfrage.
    String sql = StammdatenAbfrage.konten(null).sql();
    assertTrue(sql.contains("k.kontoart"));
    assertFalse(sql.contains("kontoart = 2"));
    assertFalse(sql.contains("kontoart < 100"));
  }

  @Test
  @DisplayName("Buchungsarten: der Status-Schluessel wird hereingereicht, nicht verdrahtet")
  void statusSchluesselVonAussen()
  {
    Abfrage a = StammdatenAbfrage.buchungsarten(Boolean.TRUE, 1);
    assertTrue(a.sql().contains("ba.status <> ?"));
    assertEquals(List.of(1), a.parameter());
    // die 1 stammt aus StatusBuchungsart.INACTIVE und darf nicht im SQL stehen
    assertFalse(a.sql().contains("<> 1"));
  }

  @Test
  @DisplayName("Buchungsarten ohne Filter binden keinen Parameter")
  void buchungsartenOhneFilter()
  {
    Abfrage a = StammdatenAbfrage.buchungsarten(null, 1);
    assertFalse(a.sql().contains("ba.status <> ?"));
    assertTrue(a.parameter().isEmpty());
  }

  @Test
  @DisplayName("Buchungsarten liefern ihre Buchungsklasse aufgeloest mit")
  void buchungsklasseAufgeloest()
  {
    String sql = StammdatenAbfrage.buchungsarten(null, 1).sql();
    assertTrue(sql.contains("LEFT JOIN buchungsklasse bk"));
    assertTrue(sql.contains("bk.bezeichnung AS buchungsklasse_bezeichnung"));
    // LEFT, nicht INNER: eine Buchungsart ohne Klasse darf nicht verschwinden
    assertFalse(sql.contains("INNER JOIN"));
  }

  @Test
  @DisplayName("Jede Stammdatenabfrage ist stabil sortiert")
  void stabilSortiert()
  {
    // Ohne zweites Sortierkriterium ist die Reihenfolge bei gleicher Nummer
    // offen - fuer einen Aufrufer, der seitenweise liest, waere das ein Problem.
    assertTrue(StammdatenAbfrage.konten(null).sql().endsWith("ORDER BY k.nummer, k.id"));
    assertTrue(StammdatenAbfrage.buchungsarten(null, 1).sql()
        .endsWith("ORDER BY ba.nummer, ba.id"));
    assertTrue(
        StammdatenAbfrage.buchungsklassen().sql().endsWith("ORDER BY bk.nummer, bk.id"));
    assertTrue(
        StammdatenAbfrage.projekte().sql().endsWith("ORDER BY p.startdatum DESC, p.id"));
  }

  @Test
  @DisplayName("Kein Limit auf Stammdaten - die Mengen sind klein und vollstaendig gemeint")
  void keinLimit()
  {
    // 34 Konten, 69 Buchungsarten, 5 Klassen, 14 Projekte in den Echtdaten.
    // Eine halbe Liste waere fuer einen Aufrufer schlimmer als eine lange.
    for (Abfrage a : List.of(StammdatenAbfrage.konten(null),
        StammdatenAbfrage.buchungsarten(null, 1), StammdatenAbfrage.buchungsklassen(),
        StammdatenAbfrage.projekte()))
    {
      assertFalse(a.sql().contains("LIMIT"), a.sql());
    }
  }
}
