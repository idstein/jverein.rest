package de.jost_net.JVerein.rest.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MethodeTest
{

  @Test
  @DisplayName("Auf unschaedlichen Methoden wird nicht geschrieben")
  void unschaedlicheAbgelehnt()
  {
    // Ein Dienst, der Links abklappert, benutzt GET oder HEAD. Ohne diese
    // Sperre bucht er.
    assertFalse(Methode.darfSchreiben("GET"));
    assertFalse(Methode.darfSchreiben("HEAD"));
    assertFalse(Methode.darfSchreiben("OPTIONS"));
    assertFalse(Methode.darfSchreiben("TRACE"));
  }

  @Test
  @DisplayName("Alle veraendernden Methoden sind gleichermassen brauchbar")
  void veraenderndeErlaubt()
  {
    // Geprueft wird gegen die unschaedlichen, nicht fuer eine Liste erlaubter -
    // sonst muesste jemand diese Liste pflegen.
    assertTrue(Methode.darfSchreiben("POST"));
    assertTrue(Methode.darfSchreiben("PUT"));
    assertTrue(Methode.darfSchreiben("PATCH"));
    assertTrue(Methode.darfSchreiben("DELETE"));
  }

  @Test
  @DisplayName("Schreibweise und Leerzeichen sind egal")
  void schreibweise()
  {
    assertFalse(Methode.darfSchreiben("get"));
    assertFalse(Methode.darfSchreiben(" Get "));
    assertTrue(Methode.darfSchreiben("post"));
  }

  @Test
  @DisplayName("Nicht feststellbare Methode blockiert nicht")
  void unbekannteErlaubt()
  {
    // Ohne Servlet-Umgebung soll die Pruefung nicht alles sperren.
    assertTrue(Methode.darfSchreiben(null));
    assertTrue(Methode.darfSchreiben(""));
    assertTrue(Methode.darfSchreiben("   "));
  }

  @Test
  @DisplayName("Die Ablehnung nennt den Ausweg, nicht nur das Verbot")
  void ablehnungNenntAusweg()
  {
    // Ein Automat, der nur "abgelehnt" liest, wiederholt denselben Aufruf.
    Map<String, Object> m = Methode.abgelehnt("GET", "/jverein/v1/buchung/anlegen")
        .alsMap();
    assertEquals(false, m.get("ok"));
    assertEquals("METHODE_NICHT_ERLAUBT", m.get("code"));
    assertEquals(false, m.get("wiederholbar"));
    assertTrue(String.valueOf(m.get("meldung")).contains("POST"), m.toString());
    assertTrue(String.valueOf(m.get("hinweis")).contains("dryRun"), m.toString());
    assertEquals("/jverein/v1/buchung/anlegen", m.get("pfad"));
  }
}
