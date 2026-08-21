package de.jost_net.JVerein.rest.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AntwortTest
{

  @Test
  @DisplayName("Erfolg traegt kein Fehlerfeld")
  void erfolgIstSchlank()
  {
    Map<String, Object> m = Antwort.erfolg().mit("id", 4711L).alsMap();
    assertEquals(true, m.get("ok"));
    assertEquals(4711L, m.get("id"));
    assertFalse(m.containsKey("code"));
    assertFalse(m.containsKey("wiederholbar"));
  }

  @Test
  @DisplayName("Fehler nennt Code und ob Wiederholung sinnvoll ist")
  void fehlerNenntWiederholbarkeit()
  {
    Map<String, Object> m = Antwort
        .fehler(Fehlercode.ABSCHLUSS_GESPERRT, "2023 ist abgeschlossen").alsMap();
    assertEquals(false, m.get("ok"));
    assertEquals("ABSCHLUSS_GESPERRT", m.get("code"));
    assertEquals(false, m.get("wiederholbar"));
    assertEquals("2023 ist abgeschlossen", m.get("meldung"));
  }

  @Test
  @DisplayName("Belegter Schreibzugriff ist wiederholbar, fachliche Ablehnung nicht")
  void wiederholbarkeitProCode()
  {
    assertTrue(Fehlercode.SCHREIBZUGRIFF_BELEGT.istWiederholbar());
    assertTrue(Fehlercode.INTERNER_FEHLER.istWiederholbar());
    assertFalse(Fehlercode.NICHT_GEFUNDEN.istWiederholbar());
    assertFalse(Fehlercode.INVARIANTE_VERLETZT.istWiederholbar());
    assertFalse(Fehlercode.ABSCHLUSS_GESPERRT.istWiederholbar());
  }

  @Test
  @DisplayName("Regelbefunde bleiben einzeln erhalten")
  void befundeBleibenErhalten()
  {
    List<String> b = List.of("Summe der Splitteile ist 90.00, Hauptbuchung lautet auf 100.00",
        "Genau eine Gegenbuchung (Typ 2) erwartet, gefunden: 0.");
    Map<String, Object> m = Antwort
        .ausBefunden(Fehlercode.INVARIANTE_VERLETZT, "Splitgruppe ungueltig", b).alsMap();
    assertEquals(b, m.get("befunde"));
  }

  @Test
  @DisplayName("Feldreihenfolge der Map ist stabil - die des JSON nicht, siehe Json")
  void reihenfolgeStabil()
  {
    Map<String, Object> m = Antwort.fehler(Fehlercode.NICHT_GEFUNDEN, "weg")
        .mit("gesucht", 99L).alsMap();
    assertEquals(List.of("ok", "code", "wiederholbar", "meldung", "gesucht"),
        List.copyOf(m.keySet()));
  }

  @Test
  @DisplayName("Fehler ohne Code ist ein Programmierfehler")
  void codePflicht()
  {
    assertThrows(IllegalArgumentException.class,
        () -> Antwort.fehler(null, "irgendwas"));
  }

  @Test
  @DisplayName("Alle Codes sind eindeutig benannt und stabil")
  void codesStabil()
  {
    // Die Namen sind Teil des API-Vertrags. Aendert jemand einen, faellt es hier auf.
    List<String> erwartet = List.of("NICHT_GEFUNDEN", "UNGUELTIGE_EINGABE",
        "PFLICHTFELD_FEHLT", "ABSCHLUSS_GESPERRT", "INVARIANTE_VERLETZT",
        "FACHLICH_ABGELEHNT", "METHODE_NICHT_ERLAUBT", "SCHREIBZUGRIFF_BELEGT",
        "INTERNER_FEHLER");
    assertEquals(erwartet,
        java.util.Arrays.stream(Fehlercode.values()).map(Enum::name).toList());
  }
}
