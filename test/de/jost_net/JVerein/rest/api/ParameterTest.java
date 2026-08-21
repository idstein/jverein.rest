package de.jost_net.JVerein.rest.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ParameterTest
{

  private static Parameter p(String name, String wert)
  {
    return Parameter.aus(Map.of(name, wert));
  }

  @Test
  @DisplayName("Nicht angegeben und leer sind beide kein Filter")
  void leerIstKeinFilter() throws Exception
  {
    assertNull(Parameter.aus(Map.of()).text("zweck"));
    assertNull(p("zweck", "   ").text("zweck"));
    assertNull(p("von", "").datum("von"));
  }

  @Test
  @DisplayName("Datum in ISO und in deutscher Schreibweise")
  void datumBeideFormen() throws Exception
  {
    LocalDate erwartet = LocalDate.of(2026, 3, 15);
    assertEquals(erwartet, p("von", "2026-03-15").datum("von"));
    assertEquals(erwartet, p("von", "15.03.2026").datum("von"));
  }

  @Test
  @DisplayName("Unverstaendliches Datum ist ein Aufruferfehler, kein Standardwert")
  void datumUngueltig()
  {
    UngueltigerParameter e = assertThrows(UngueltigerParameter.class,
        () -> p("von", "gestern").datum("von"));
    assertTrue(e.getMessage().contains("von"), e.getMessage());
    assertThrows(UngueltigerParameter.class, () -> p("von", "2026-13-01").datum("von"));
    assertThrows(UngueltigerParameter.class, () -> p("von", "32.01.2026").datum("von"));
  }

  @Test
  @DisplayName("Betrag deutsch und englisch, Tausenderpunkt inklusive")
  void betragBeideSchreibweisen() throws Exception
  {
    assertEquals(new BigDecimal("73.00"), p("betrag", "73,00").betrag("betrag"));
    assertEquals(new BigDecimal("73.00"), p("betrag", "73.00").betrag("betrag"));
    assertEquals(new BigDecimal("1234.56"), p("betrag", "1.234,56").betrag("betrag"));
    assertEquals(new BigDecimal("1234.56"), p("betrag", "1234.56").betrag("betrag"));
    assertEquals(new BigDecimal("-37145.00"), p("betrag", "-37.145,00").betrag("betrag"));
  }

  @Test
  @DisplayName("Betrag ohne Komma: Punkt bleibt Dezimaltrennzeichen")
  void betragMehrdeutig() throws Exception
  {
    // Dokumentiert den einen Fall, der nicht aufloesbar ist. 1.234 koennte
    // deutsch 1234 meinen; hier gilt die englische Lesart.
    assertEquals(new BigDecimal("1.234"), p("betrag", "1.234").betrag("betrag"));
  }

  @Test
  @DisplayName("Wahrheitswerte streng: alles Unbekannte ist ein Fehler")
  void jaNeinStreng() throws Exception
  {
    assertEquals(Boolean.TRUE, p("ohneBeleg", "true").jaNein("ohneBeleg"));
    assertEquals(Boolean.TRUE, p("ohneBeleg", "1").jaNein("ohneBeleg"));
    assertEquals(Boolean.TRUE, p("ohneBeleg", "Ja").jaNein("ohneBeleg"));
    assertEquals(Boolean.FALSE, p("ohneBeleg", "false").jaNein("ohneBeleg"));
    assertEquals(Boolean.FALSE, p("ohneBeleg", "0").jaNein("ohneBeleg"));
    assertNull(Parameter.aus(Map.of()).jaNein("ohneBeleg"));

    // Boolean.parseBoolean wuerde hier still false liefern - und der Aufrufer
    // bekaeme eine plausible, aber falsche Antwort.
    assertThrows(UngueltigerParameter.class,
        () -> p("ohneBeleg", "vielleicht").jaNein("ohneBeleg"));
  }

  @Test
  @DisplayName("Zahlen werden nicht gerundet oder abgeschnitten")
  void zahlStreng()
  {
    assertThrows(UngueltigerParameter.class, () -> p("konto", "4,5").zahl("konto"));
    assertThrows(UngueltigerParameter.class, () -> p("konto", "vier").zahl("konto"));
    assertThrows(UngueltigerParameter.class, () -> p("limit", "100x").ganzzahl("limit"));
  }

  @Test
  @DisplayName("Pflichtfeld nennt den fehlenden Namen")
  void pflichtfeld()
  {
    UngueltigerParameter e = assertThrows(UngueltigerParameter.class,
        () -> Parameter.aus(Map.of()).pflichtText("datei"));
    assertTrue(e.getMessage().contains("datei"), e.getMessage());
  }

  @Test
  @DisplayName("roh trennt leer von nicht angegeben - beim Schreiben ist das der Unterschied")
  void rohTrenntLeerVonFehlend()
  {
    // Ein Servlet-Container liefert fuer "?zweck=" eine leere Zeichenkette und
    // fuer ein fehlendes zweck null. text() macht daraus beides null, was beim
    // Filtern richtig ist. Beim Schreiben waere es falsch: ein einmal gesetzter
    // Zweck liesse sich dann nie wieder entfernen.
    assertEquals("", p("zweck", "").roh("zweck"));
    assertNull(Parameter.aus(Map.of()).roh("zweck"));

    assertNull(p("zweck", "").text("zweck"), "beim Filtern bleibt leer gleich fehlend");
  }

  @Test
  @DisplayName("roh laesst den Wert unangetastet, auch die Leerzeichen")
  void rohTrimmtNicht()
  {
    // Wer einen Zweck mit fuehrendem Leerzeichen speichern will, soll das duerfen.
    assertEquals("  Rechnung  ", p("zweck", "  Rechnung  ").roh("zweck"));
    assertEquals("Rechnung", p("zweck", "  Rechnung  ").text("zweck"));
  }
}
