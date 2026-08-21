package de.jost_net.JVerein.rest.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.jost_net.JVerein.rest.sql.BuchungAbfrage.Kriterien;

class BuchungAbfrageTest
{

  private static Kriterien k(LocalDate von, LocalDate bis, Long konto)
  {
    return new Kriterien(von, bis, konto, null, null, null, null, null, null, null);
  }

  @Test
  @DisplayName("Ohne Kriterien: kein WHERE, aber immer LIMIT")
  void ohneKriterien()
  {
    Abfrage a = BuchungAbfrage.suche(Kriterien.leer());
    // nicht auf "WHERE" pruefen: die Basis-SQL enthaelt zwei Unterabfragen,
    // die selbst ein WHERE tragen. Gemeint ist die WHERE-Klausel der
    // Hauptabfrage, und die steht am Zeilenanfang.
    assertFalse(a.sql().contains("\n WHERE "));
    assertTrue(a.sql().contains("LIMIT ? OFFSET ?"));
    assertEquals(List.of(BuchungAbfrage.STANDARD_LIMIT, 0), a.parameter());
  }

  @Test
  @DisplayName("Limit wird gedeckelt, damit list nicht die ganze Tabelle zieht")
  void limitGedeckelt()
  {
    Kriterien gross = new Kriterien(null, null, null, null, null, null, null, null,
        99999, null);
    Abfrage a = BuchungAbfrage.suche(gross);
    assertEquals(BuchungAbfrage.MAX_LIMIT, a.parameter().get(0));
  }

  @Test
  @DisplayName("Negatives oder fehlendes Limit faellt auf den Standard zurueck")
  void limitFallback()
  {
    assertEquals(BuchungAbfrage.STANDARD_LIMIT, BuchungAbfrage.begrenze(null));
    assertEquals(BuchungAbfrage.STANDARD_LIMIT, BuchungAbfrage.begrenze(0));
    assertEquals(BuchungAbfrage.STANDARD_LIMIT, BuchungAbfrage.begrenze(-5));
    assertEquals(50, BuchungAbfrage.begrenze(50));
  }

  @Test
  @DisplayName("Datumsbereich und Konto werden als Parameter gebunden")
  void datumUndKonto()
  {
    Abfrage a = BuchungAbfrage.suche(
        k(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 4L));
    assertTrue(a.sql().contains("b.datum >= ?"));
    assertTrue(a.sql().contains("b.datum <= ?"));
    assertTrue(a.sql().contains("b.konto = ?"));
    assertEquals(5, a.parameter().size(), "3 Filter + limit + offset");
    assertEquals(4L, a.parameter().get(2));
  }

  @Test
  @DisplayName("Betrag wird mit Cent-Toleranz verglichen, nicht exakt")
  void betragMitToleranz()
  {
    Kriterien kr = new Kriterien(null, null, null, null, null,
        new BigDecimal("73.00"), null, null, null, null);
    Abfrage a = BuchungAbfrage.suche(kr);
    // BETRAG ist DOUBLE - "= ?" wuerde an der Binaerdrift scheitern
    assertTrue(a.sql().contains("ABS(b.betrag - ?) < 0.005"), a.sql());
    assertFalse(a.sql().contains("b.betrag = ?"));
  }

  @Test
  @DisplayName("Zwecksuche ist case-insensitiv und parametrisiert")
  void zweckSuche()
  {
    Kriterien kr = new Kriterien(null, null, null, null, null, null, "Geldtransit",
        null, null, null);
    Abfrage a = BuchungAbfrage.suche(kr);
    assertTrue(a.sql().contains("LOWER(b.zweck) LIKE ?"));
    assertEquals("%geldtransit%", a.parameter().get(0));
    // der Suchbegriff darf nicht in die SQL interpoliert werden
    assertFalse(a.sql().contains("Geldtransit"));
  }

  @Test
  @DisplayName("Leerer Suchbegriff erzeugt keine Bedingung")
  void leererZweck()
  {
    Kriterien kr = new Kriterien(null, null, null, null, null, null, "   ", null,
        null, null);
    assertFalse(BuchungAbfrage.suche(kr).sql().contains("LIKE"));
  }

  @Test
  @DisplayName("ohneBeleg filtert in beide Richtungen")
  void ohneBeleg()
  {
    Kriterien mit = new Kriterien(null, null, null, null, null, null, null,
        Boolean.FALSE, null, null);
    Kriterien ohne = new Kriterien(null, null, null, null, null, null, null,
        Boolean.TRUE, null, null);
    assertTrue(BuchungAbfrage.suche(ohne).sql().contains("NOT EXISTS"));
    assertTrue(BuchungAbfrage.suche(mit).sql().contains("EXISTS"));
    assertFalse(BuchungAbfrage.suche(mit).sql().contains("NOT EXISTS"));
  }

  @Test
  @DisplayName("Jahresabschluss per Zeitraum, nicht ueber den FK ABSCHLUSS")
  void abschlussPerZeitraum()
  {
    String sql = BuchungAbfrage.suche(Kriterien.leer()).sql();
    // BUCHUNG.ABSCHLUSS ist in den Echtdaten nur in 8 von 3930 Zeilen gesetzt
    assertTrue(sql.contains("ja.von <= b.datum AND ja.bis >= b.datum"));
    assertFalse(sql.contains("b.abschluss"));
  }

  @Test
  @DisplayName("Zaehlabfrage nutzt dieselben Bedingungen ohne LIMIT")
  void anzahlAbfrage()
  {
    Kriterien kr = k(LocalDate.of(2026, 1, 1), null, 4L);
    Abfrage a = BuchungAbfrage.anzahl(kr);
    assertTrue(a.sql().startsWith("SELECT COUNT(*)"));
    assertTrue(a.sql().contains("b.datum >= ?"));
    assertTrue(a.sql().contains("b.konto = ?"));
    assertFalse(a.sql().contains("LIMIT"));
    assertEquals(2, a.parameter().size(), "limit und offset muessen entfallen");
  }

  @Test
  @DisplayName("Zaehlabfrage ohne Kriterien bleibt gueltig")
  void anzahlOhneKriterien()
  {
    Abfrage a = BuchungAbfrage.anzahl(Kriterien.leer());
    assertEquals("SELECT COUNT(*) AS anzahl FROM buchung b", a.sql());
    assertTrue(a.parameter().isEmpty());
  }

  @Test
  @DisplayName("Splitgruppe wird ueber id ODER splitid gesucht")
  void splitgruppe()
  {
    Abfrage a = BuchungAbfrage.splitgruppe(8516);
    // Eine defekte Hauptbuchung kann ihre eigene splitid nicht gesetzt haben -
    // Fall 8516 in den Echtdaten. Nur ueber splitid gesucht fehlte der Kopf.
    assertTrue(a.sql().contains("b.id = ? OR b.splitid = ?"), a.sql());
    assertEquals(List.of(8516L, 8516L), a.parameter());
    assertFalse(a.sql().contains("LIMIT"), "eine Gruppe wird immer ganz gebraucht");
  }
}
