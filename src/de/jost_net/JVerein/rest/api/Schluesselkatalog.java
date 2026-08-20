package de.jost_net.JVerein.rest.api;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Liest ein Schluesselverzeichnis aus einer Klasse, die Schluessel als
 * {@code public static final int} fuehrt und ihren Text ueber
 * {@code static String get(int)} liefert.
 * <p>
 * So sind die Schluesselklassen von JVerein gebaut ({@code ArtBuchungsart},
 * {@code StatusBuchungsart}, {@code SplitbuchungTyp}). Warum ueber Reflexion und
 * nicht ueber deren angebotene {@code getArray()}: die Form dieser Klassen
 * aendert sich zwischen JVerein-Versionen binaerinkompatibel, ohne dass es beim
 * Uebersetzen auffaellt. Belegt: in 4.2.2 liefert
 * {@code ArtBuchungsart.getArray()} eine {@code ArrayList}, in der aktuellen
 * Quelle ein Array. Gegen die eine uebersetzt und mit der anderen betrieben gibt
 * es einen {@code NoSuchMethodError} - zur Laufzeit, beim ersten Aufruf.
 * <p>
 * Stabil ueber alle betrachteten Versionen sind nur die int-Konstanten und
 * {@code get(int)}. Genau darauf stuetzt sich diese Klasse. Kommt ein Schluessel
 * hinzu, erscheint er von selbst.
 * <p>
 * Auch einzelne Konstanten werden gelesen statt benutzt: {@code static final
 * int} wird beim Uebersetzen in den Aufrufer kopiert. Aendert JVerein den Wert,
 * bliebe das hier sonst unbemerkt - der unangenehmste Fall, weil nichts
 * fehlschlaegt und trotzdem der falsche Schluessel benutzt wird.
 * <p>
 * Ohne Jameica-Abhaengigkeit, damit dieses Verhalten pruefbar ist. Meldungen
 * kommen als Rueckgabe, nicht ins Log - protokolliert wird eine Ebene hoeher.
 */
public final class Schluesselkatalog
{

  /**
   * @param eintraege
   *          je Schluessel eine Map mit {@code schluessel}, {@code name} und
   *          {@code text}, aufsteigend nach Schluessel.
   * @param hinweise
   *          was beim Lesen auffiel - leer, wenn die Klasse die erwartete Form
   *          hat.
   */
  public record Ergebnis(List<Map<String, Object>> eintraege, List<String> hinweise)
  {

    public Ergebnis
    {
      eintraege = List.copyOf(eintraege);
      hinweise = List.copyOf(hinweise);
    }
  }

  private Schluesselkatalog()
  {
  }

  public static Ergebnis lies(Class<?> klasse)
  {
    List<Map<String, Object>> eintraege = new ArrayList<>();
    List<String> hinweise = new ArrayList<>();
    if (klasse == null)
    {
      return new Ergebnis(eintraege, List.of("Keine Klasse angegeben."));
    }

    Method text = textMethode(klasse, hinweise);

    for (Field f : klasse.getFields())
    {
      int m = f.getModifiers();
      if (!Modifier.isStatic(m) || !Modifier.isFinal(m) || f.getType() != int.class)
      {
        continue;
      }
      try
      {
        int wert = f.getInt(null);
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("schluessel", wert);
        e.put("name", f.getName());
        e.put("text", text == null ? null : text.invoke(null, wert));
        eintraege.add(e);
      }
      catch (Exception ex)
      {
        hinweise.add(klasse.getSimpleName() + "." + f.getName() + " nicht lesbar: "
            + ex);
      }
    }
    if (eintraege.isEmpty())
    {
      hinweise.add(klasse.getSimpleName()
          + " hat keine oeffentlichen int-Konstanten - die Form hat sich geaendert.");
    }
    eintraege.sort(Comparator.comparingInt(e -> (Integer) e.get("schluessel")));
    return new Ergebnis(eintraege, hinweise);
  }

  private static Method textMethode(Class<?> klasse, List<String> hinweise)
  {
    try
    {
      Method m = klasse.getMethod("get", int.class);
      if (Modifier.isStatic(m.getModifiers()) && String.class.equals(m.getReturnType()))
      {
        return m;
      }
      hinweise.add(klasse.getSimpleName()
          + ".get(int) ist nicht mehr statisch oder liefert keinen Text - "
          + "Schluessel kommen ohne Bezeichnung.");
    }
    catch (NoSuchMethodException e)
    {
      hinweise.add(klasse.getSimpleName()
          + " hat kein static String get(int) mehr - Schluessel kommen ohne "
          + "Bezeichnung.");
    }
    return null;
  }

  /**
   * Wert einer benannten Konstante, gelesen statt einkopiert.
   *
   * @param ersatz
   *          greift nur, wenn das Feld fehlt. Dann ist ohnehin etwas
   *          grundlegend anders, und der alte Wert ist die bessere von zwei
   *          schlechten Moeglichkeiten.
   */
  public static int wert(Class<?> klasse, String feld, int ersatz)
  {
    try
    {
      Field f = klasse.getField(feld);
      if (Modifier.isStatic(f.getModifiers()) && f.getType() == int.class)
      {
        return f.getInt(null);
      }
    }
    catch (Exception e)
    {
      // absichtlich still: der Aufrufer bekommt den Ersatzwert und kommt
      // weiter. Auffallen soll es ueber lies(), das die Form der Klasse prueft.
    }
    return ersatz;
  }
}
