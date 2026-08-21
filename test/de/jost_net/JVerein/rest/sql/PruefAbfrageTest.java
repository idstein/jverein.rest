package de.jost_net.JVerein.rest.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PruefAbfrageTest
{

  @Test
  @DisplayName("Geldtransit wird ueber den Namen gesucht, nicht ueber eine ID")
  void ueberNamenNichtId()
  {
    // Die ID ist je Verein anders - hier 14. Eine verdrahtete ID zeigt anderswo
    // auf eine beliebige andere Buchungsart, ohne dass etwas fehlschlaegt.
    Abfrage a = PruefAbfrage.geldtransitSalden(null, null);
    assertTrue(a.sql().contains("LOWER(ba.bezeichnung) LIKE ?"));
    assertEquals(List.of(PruefAbfrage.GELDTRANSIT_MUSTER), a.parameter());
    assertFalse(a.sql().contains("= 14"));
  }

  @Test
  @DisplayName("Eigenes Muster ersetzt das Standardmuster")
  void eigenesMuster()
  {
    Abfrage a = PruefAbfrage.geldtransitSalden(2025, "%umbuchung%");
    assertEquals(List.of("%umbuchung%", 2025), a.parameter());
  }

  @Test
  @DisplayName("Salden werden je Jahr und Buchungsklasse gebildet")
  void jeJahrUndKlasse()
  {
    // Der Verein trennt seine Sphaeren ueber die Buchungsklassen; ein
    // Gesamtsaldo von null kann eine Verschiebung zwischen ihnen verdecken.
    String sql = PruefAbfrage.geldtransitSalden(null, null).sql();
    assertTrue(sql.contains("GROUP BY YEAR(b.datum), b.buchungsklasse"), sql);
    assertTrue(sql.contains("SUM(b.betrag) AS saldo"));
  }

  @Test
  @DisplayName("Ohne Jahr wird nicht nach Jahr gefiltert")
  void ohneJahr()
  {
    assertEquals(1, PruefAbfrage.geldtransitSalden(null, null).parameter().size());
    assertEquals(2, PruefAbfrage.geldtransitSalden(2025, null).parameter().size());
  }

  @Test
  @DisplayName("Splitzeilen: auch die Zeile mit splittyp aber ohne splitid")
  void splitzeilenFindenDefekte()
  {
    // Genau dieser Fall ist der Defekt, den die Pruefung finden soll. Wer nur
    // nach splitid sucht, uebersieht ihn.
    String sql = PruefAbfrage.splitzeilen().sql();
    assertTrue(sql.contains("b.splitid IS NOT NULL OR b.splittyp IS NOT NULL"), sql);
  }

  @Test
  @DisplayName("Pruefabfragen sind rein lesend")
  void nurLesend()
  {
    for (Abfrage a : List.of(PruefAbfrage.geldtransitSalden(2025, null),
        PruefAbfrage.geldtransitBuchungsarten(null),
        PruefAbfrage.geldtransitBuchungen(2025, null, 10), PruefAbfrage.splitzeilen(),
        PruefAbfrage.abrechnungslaufzeilen(), PruefAbfrage.abrechnungslaeufe()))
    {
      String s = a.sql().toUpperCase();
      assertTrue(s.startsWith("SELECT"), a.sql());
      for (String verboten : List.of("UPDATE ", "DELETE ", "INSERT ", "DROP ", "ALTER "))
      {
        assertFalse(s.contains(verboten), verboten + " in: " + a.sql());
      }
    }
  }

  @Test
  @DisplayName("Nur die Einzelbuchungsliste ist begrenzt, die Salden nicht")
  void grenzen()
  {
    // Ein gedeckelter Saldo waere ein falscher Saldo.
    assertFalse(PruefAbfrage.geldtransitSalden(null, null).sql().contains("LIMIT"));
    assertFalse(PruefAbfrage.splitzeilen().sql().contains("LIMIT"));
    assertFalse(PruefAbfrage.abrechnungslaufzeilen().sql().contains("LIMIT"));
    assertTrue(PruefAbfrage.geldtransitBuchungen(2025, null, 10).sql().contains("LIMIT"));
  }
}
