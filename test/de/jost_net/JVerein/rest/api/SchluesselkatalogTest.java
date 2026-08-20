package de.jost_net.JVerein.rest.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SchluesselkatalogTest
{

  /** Nachbau von {@code ArtBuchungsart} in der Form von JVerein 4.2.2. */
  static class WieArtBuchungsart
  {
    public static final int EINNAHME = 0;

    public static final int AUSGABE = 1;

    public static final int UMBUCHUNG = 2;

    private int art;

    public WieArtBuchungsart(int key)
    {
      this.art = key;
    }

    public int getKey()
    {
      return art;
    }

    public static String get(int key)
    {
      switch (key)
      {
        case EINNAHME:
          return "Einnahme";
        case AUSGABE:
          return "Ausgabe";
        case UMBUCHUNG:
          return "Umbuchung";
        default:
          return null;
      }
    }

    /**
     * Genau die Methode, deren Rueckgabetyp sich zwischen 4.2.2 und der
     * aktuellen Quelle geaendert hat. Sie darf nicht benutzt werden.
     */
    public static java.util.ArrayList<WieArtBuchungsart> getArray()
    {
      throw new AssertionError("getArray() darf nicht benutzt werden - der "
          + "Rueckgabetyp aendert sich zwischen JVerein-Versionen");
    }
  }

  /** Dieselbe Klasse, nachdem JVerein einen Schluessel ergaenzt hat. */
  static class MitNeuemSchluessel
  {
    public static final int EINNAHME = 0;

    public static final int AUSGABE = 1;

    public static final int UMBUCHUNG = 2;

    public static final int VERRECHNUNG = 3;

    public static String get(int key)
    {
      return key == 3 ? "Verrechnung" : "alt";
    }
  }

  /** Form, die es so nicht mehr gibt: kein get(int). */
  static class OhneTextmethode
  {
    public static final int EINS = 1;

    public static final int ZWEI = 2;
  }

  /** Nichts Brauchbares - etwa nach einem Umbau auf ein echtes Enum. */
  static class VoelligAnders
  {
    public static final String NAME = "x";

    public int nichtStatisch = 1;
  }

  @Test
  @DisplayName("Verzeichnis wird aus den int-Konstanten gelesen, nicht aus getArray()")
  void ausKonstanten()
  {
    List<Map<String, Object>> e = Schluesselkatalog.lies(WieArtBuchungsart.class)
        .eintraege();
    assertEquals(3, e.size());
    assertEquals(List.of("EINNAHME", "AUSGABE", "UMBUCHUNG"),
        e.stream().map(m -> m.get("name")).toList());
    assertEquals(List.of("Einnahme", "Ausgabe", "Umbuchung"),
        e.stream().map(m -> m.get("text")).toList());
    assertEquals(List.of(0, 1, 2), e.stream().map(m -> m.get("schluessel")).toList());
    assertEquals(List.of(), Schluesselkatalog.lies(WieArtBuchungsart.class).hinweise());
  }

  @Test
  @DisplayName("Ein in JVerein ergaenzter Schluessel erscheint von selbst")
  void neuerSchluesselKommtMit()
  {
    // Der eigentliche Zweck: keine Kopie der Tabelle, die veraltet.
    List<Map<String, Object>> e = Schluesselkatalog.lies(MitNeuemSchluessel.class)
        .eintraege();
    assertEquals(4, e.size());
    assertEquals("VERRECHNUNG", e.get(3).get("name"));
    assertEquals("Verrechnung", e.get(3).get("text"));
  }

  @Test
  @DisplayName("Fehlt get(int), kommen die Schluessel ohne Text statt gar nicht")
  void ohneTextmethode()
  {
    Schluesselkatalog.Ergebnis r = Schluesselkatalog.lies(OhneTextmethode.class);
    assertEquals(2, r.eintraege().size());
    assertNull(r.eintraege().get(0).get("text"));
    assertEquals(1, r.hinweise().size(), r.hinweise().toString());
    assertTrue(r.hinweise().get(0).contains("get(int)"), r.hinweise().get(0));
  }

  @Test
  @DisplayName("Unbekannte Form ergibt ein leeres Verzeichnis mit Hinweis, keinen Absturz")
  void unbekannteForm()
  {
    Schluesselkatalog.Ergebnis r = Schluesselkatalog.lies(VoelligAnders.class);
    assertEquals(List.of(), r.eintraege());
    assertTrue(r.hinweise().stream().anyMatch(h -> h.contains("int-Konstanten")),
        r.hinweise().toString());
  }

  @Test
  @DisplayName("Schluessel kommen aufsteigend, unabhaengig von der Feldreihenfolge")
  void sortiert()
  {
    List<Map<String, Object>> e = Schluesselkatalog.lies(MitNeuemSchluessel.class)
        .eintraege();
    int vorher = Integer.MIN_VALUE;
    for (Map<String, Object> m : e)
    {
      int s = (Integer) m.get("schluessel");
      assertTrue(s > vorher, "unsortiert bei " + m.get("name"));
      vorher = s;
    }
  }

  @Test
  @DisplayName("Einzelne Konstante wird gelesen, nicht einkopiert")
  void einzelnerWert()
  {
    assertEquals(1, Schluesselkatalog.wert(WieArtBuchungsart.class, "AUSGABE", -99));
    // fehlendes Feld: Ersatzwert statt Ausnahme
    assertEquals(-99, Schluesselkatalog.wert(WieArtBuchungsart.class, "GIBTESNICHT", -99));
    assertEquals(-99, Schluesselkatalog.wert(VoelligAnders.class, "NAME", -99));
  }

  @Test
  @DisplayName("Null-Klasse ist ein Hinweis, keine Ausnahme")
  void keineKlasse()
  {
    Schluesselkatalog.Ergebnis r = Schluesselkatalog.lies(null);
    assertEquals(List.of(), r.eintraege());
    assertEquals(1, r.hinweise().size());
  }
}
