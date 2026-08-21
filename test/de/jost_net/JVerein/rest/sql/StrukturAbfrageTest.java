package de.jost_net.JVerein.rest.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StrukturAbfrageTest
{

  @Test
  @DisplayName("Anlagen ueber den hereingereichten Kontoart-Schluessel")
  void anlagenSchluesselVonAussen()
  {
    Abfrage a = StrukturAbfrage.anlagen(2);
    assertTrue(a.sql().contains("k.kontoart = ?"));
    assertEquals(List.of(2), a.parameter());
    // Die 2 stammt aus Kontoart.ANLAGE.getKey() und darf nicht im SQL stehen
    assertFalse(a.sql().contains("kontoart = 2"));
  }

  @Test
  @DisplayName("Jahresabschluss zaehlt Buchungen ueber den Zeitraum, nicht ueber den FK")
  void abschlussUeberZeitraum()
  {
    String sql = StrukturAbfrage.jahresabschluesse().sql();
    assertTrue(sql.contains("b.datum >= ja.von AND b.datum <= ja.bis"), sql);
    assertFalse(sql.contains("b.abschluss"));
  }

  @Test
  @DisplayName("Wirtschaftsplanposten wahlweise fuer einen Plan oder alle")
  void postenGefiltert()
  {
    assertTrue(StrukturAbfrage.wirtschaftsplanposten(1L).sql()
        .contains("wi.wirtschaftsplan = ?"));
    assertEquals(List.of(1L), StrukturAbfrage.wirtschaftsplanposten(1L).parameter());
    assertFalse(StrukturAbfrage.wirtschaftsplanposten(null).sql()
        .contains("wi.wirtschaftsplan = ?"));
  }
}
