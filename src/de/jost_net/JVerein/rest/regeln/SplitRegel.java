package de.jost_net.JVerein.rest.regeln;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Strukturregeln einer Splitbuchungsgruppe.
 * <p>
 * Die Regeln stammen nicht aus einer Spezifikation, sondern aus zwei Quellen:
 * aus {@code de.jost_net.JVerein.io.SplitbuchungsContainer.store()} und aus der
 * Messung an den Echtdaten, wo alle 56 vorhandenen Gruppen sie erfuellen.
 * <p>
 * Aufbau einer Gruppe:
 * <pre>
 *   Typ 1  Hauptbuchung   splitId == eigene id
 *   Typ 2  Gegenbuchung   betrag == -betrag(Typ 1),  genau eine
 *   Typ 3  Splitteile     Summe  ==  betrag(Typ 1),  mindestens eine
 * </pre>
 * <p>
 * Bewusst kein JVerein-Import: die Regel muss ohne laufende Jameica-Instanz
 * testbar sein. Und bewusst Befunde statt Exception - eine Gruppe, die in der
 * Datenbank bereits kaputt ist, muss lesbar und reparierbar bleiben, statt von
 * der API ausgesperrt zu werden.
 */
public final class SplitRegel
{

  public static final int TYP_HAUPT = 1;

  public static final int TYP_GEGEN = 2;

  public static final int TYP_SPLIT = 3;

  /**
   * Eine Zeile einer Splitgruppe, reduziert auf das fuer die Regel Noetige.
   */
  public record Zeile(long id, Long splitId, Integer splitTyp, BigDecimal betrag)
  {
  }

  private SplitRegel()
  {
  }

  /**
   * Prueft eine vollstaendige Splitgruppe.
   *
   * @param gruppe alle Zeilen mit derselben splitId
   * @return Liste der Verstoesse, leer wenn die Gruppe in Ordnung ist
   */
  public static List<String> pruefe(Collection<Zeile> gruppe)
  {
    List<String> f = new ArrayList<>();
    if (gruppe == null || gruppe.isEmpty())
    {
      f.add("Splitgruppe ist leer.");
      return f;
    }

    List<Zeile> haupt = filter(gruppe, TYP_HAUPT);
    List<Zeile> gegen = filter(gruppe, TYP_GEGEN);
    List<Zeile> teile = filter(gruppe, TYP_SPLIT);

    for (Zeile z : gruppe)
    {
      if (z.splitTyp() == null || z.splitTyp() < TYP_HAUPT || z.splitTyp() > TYP_SPLIT)
      {
        f.add("Buchung " + z.id() + ": splitTyp " + z.splitTyp()
            + " ist unbekannt, erlaubt sind 1, 2, 3.");
      }
      if (z.splitId() == null)
      {
        f.add("Buchung " + z.id() + ": splitId fehlt.");
      }
    }

    // alle Zeilen muessen zur selben Gruppe gehoeren
    gruppe.stream().map(Zeile::splitId).filter(java.util.Objects::nonNull).distinct()
        .skip(1).findAny().ifPresent(x -> f
            .add("Gruppe enthaelt Zeilen mit unterschiedlicher splitId."));

    if (haupt.size() != 1)
    {
      f.add("Genau eine Hauptbuchung (Typ 1) erwartet, gefunden: " + haupt.size() + ".");
    }
    if (gegen.size() != 1)
    {
      f.add("Genau eine Gegenbuchung (Typ 2) erwartet, gefunden: " + gegen.size() + ".");
    }
    if (teile.isEmpty())
    {
      f.add("Mindestens ein Splitteil (Typ 3) erwartet, gefunden: 0.");
    }

    if (haupt.size() != 1)
    {
      // ohne eindeutige Hauptbuchung sind die Betragsregeln nicht auswertbar
      return f;
    }

    Zeile h = haupt.get(0);
    if (h.splitId() != null && h.splitId() != h.id())
    {
      f.add("Hauptbuchung " + h.id() + ": splitId " + h.splitId()
          + " muss der eigenen id entsprechen.");
    }

    if (gegen.size() == 1)
    {
      BigDecimal erwartet = Cent.of(h.betrag()).negate();
      if (!Cent.gleich(gegen.get(0).betrag(), erwartet))
      {
        f.add("Gegenbuchung muss " + Cent.text(erwartet) + " lauten, ist aber "
            + Cent.text(gegen.get(0).betrag()) + ".");
      }
    }

    if (!teile.isEmpty())
    {
      BigDecimal summe = Cent.summe(teile.stream().map(Zeile::betrag).toList());
      if (!Cent.gleich(summe, h.betrag()))
      {
        f.add("Summe der Splitteile ist " + Cent.text(summe) + ", Hauptbuchung lautet auf "
            + Cent.text(h.betrag()) + " (Differenz "
            + Cent.text(Cent.of(h.betrag()).subtract(summe)) + ").");
      }
    }

    return f;
  }

  /**
   * Bequemlichkeit fuer Aufrufer, die nur ja/nein brauchen.
   */
  public static boolean istGueltig(Collection<Zeile> gruppe)
  {
    return pruefe(gruppe).isEmpty();
  }

  private static List<Zeile> filter(Collection<Zeile> gruppe, int typ)
  {
    List<Zeile> r = new ArrayList<>();
    for (Zeile z : gruppe)
    {
      if (z.splitTyp() != null && z.splitTyp() == typ)
      {
        r.add(z);
      }
    }
    return r;
  }
}
