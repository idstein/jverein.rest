package de.jost_net.JVerein.rest.schreib;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.jost_net.JVerein.rest.regeln.Cent;
import de.jost_net.JVerein.rest.regeln.SplitRegel;

/**
 * Bildet die Differenz zwischen dem Ist-Zustand einer Splitgruppe und dem
 * Soll-Zustand, den der Aufrufer schickt.
 * <p>
 * Warum das Aggregat als Ganzes und nicht zeilenweise: Teil hinzufuegen, aendern
 * und entfernen sind damit <em>dieselbe</em> Operation. Es gibt keinen
 * Zwischenzustand, in dem die Summenbedingung verletzt ist, keine
 * Reihenfolgeabhaengigkeit und bei Abbruch keine halbfertige Gruppe. Zeilenweise
 * waere jeder Zwischenschritt fuer sich ungueltig - und genau solche Gruppen
 * liegen in den Echtdaten.
 * <p>
 * Die Gegenbuchung gibt der Aufrufer nicht an. Sie wird abgeleitet, wie es
 * {@code SplitbuchungsContainer.createSplitbuchung()} tut: gleiches Konto,
 * gleiche Buchungsart, Betrag mit umgekehrtem Vorzeichen. Damit entfaellt eine
 * ganze Klasse von Fehlern, die die Oberflaeche gar nicht erst zulaesst.
 * <p>
 * Zwei getrennte Befundlisten: {@code befundeSoll} verhindert das Schreiben,
 * {@code befundeIst} nicht. Eine bereits defekte Gruppe muss reparierbar
 * bleiben - waere ihr Zustand eine Vorbedingung, sperrte die API genau die
 * Datensaetze aus, die Reparatur noetig haben.
 */
public final class SplitPlan
{

  public enum Art
  {
    ANLEGEN, AENDERN, LOESCHEN
  }

  /**
   * Eine Zeile der Gruppe, wie sie in der Datenbank steht.
   */
  public record IstZeile(long id, Long splitId, Integer splitTyp, BigDecimal betrag)
  {
  }

  /**
   * Ein Splitteil im Soll-Zustand. {@code id} gesetzt heisst "dieser
   * vorhandene Teil", {@code id} leer heisst "neuer Teil".
   */
  public record SollTeil(Long id, BuchungEingabe felder)
  {
  }

  /**
   * Ein auszufuehrender Schritt. Bei {@link Art#LOESCHEN} zaehlt nur die id.
   */
  public record Schritt(Art art, Long id, Integer splitTyp, BuchungEingabe felder)
  {
  }

  /**
   * @param schritte
   *          leer, wenn nichts zu tun ist oder der Soll-Zustand abgelehnt wird.
   * @param befundeSoll
   *          verhindern das Schreiben.
   * @param befundeIst
   *          Zustand der vorhandenen Gruppe, nur zur Auskunft.
   */
  public record Plan(List<Schritt> schritte, List<String> befundeSoll,
      List<String> befundeIst)
  {

    public Plan
    {
      schritte = List.copyOf(schritte);
      befundeSoll = List.copyOf(befundeSoll);
      befundeIst = List.copyOf(befundeIst);
    }

    public boolean istAusfuehrbar()
    {
      return befundeSoll.isEmpty();
    }
  }

  private SplitPlan()
  {
  }

  /**
   * @param hauptId
   *          ID der Hauptbuchung. Sie ist zugleich die {@code splitid} der
   *          ganzen Gruppe.
   * @param hauptBetrag
   *          Betrag der Hauptbuchung nach der gewuenschten Aenderung.
   * @param hauptBuchungsartId
   *          Buchungsart der Hauptbuchung nach der gewuenschten Aenderung.
   *          JVerein verlangt sie bei Haupt- und Gegenbuchung.
   * @param ist
   *          alle Zeilen der Gruppe einschliesslich der Hauptbuchung.
   * @param soll
   *          die gewuenschten Splitteile. Leer heisst: Gruppe aufloesen.
   */
  public static Plan erstelle(long hauptId, BigDecimal hauptBetrag,
      Long hauptBuchungsartId, Collection<IstZeile> ist, List<SollTeil> soll)
  {
    List<String> befundeSoll = new ArrayList<>();
    List<Schritt> schritte = new ArrayList<>();

    Map<Long, IstZeile> teileIst = new LinkedHashMap<>();
    IstZeile gegenIst = null;
    boolean hauptGefunden = false;
    for (IstZeile z : ist == null ? List.<IstZeile> of() : ist)
    {
      if (z.id() == hauptId)
      {
        hauptGefunden = true;
      }
      else if (istTyp(z, SplitRegel.TYP_GEGEN))
      {
        gegenIst = z;
      }
      else
      {
        teileIst.put(z.id(), z);
      }
    }

    if (!hauptGefunden)
    {
      befundeSoll.add("Die Hauptbuchung " + hauptId
          + " ist in der uebergebenen Gruppe nicht enthalten.");
    }
    if (hauptBetrag == null)
    {
      befundeSoll.add("Der Betrag der Hauptbuchung fehlt.");
    }

    List<SollTeil> teile = soll == null ? List.of() : soll;

    if (teile.isEmpty())
    {
      // Auflösen: Gegenbuchung und alle Teile weg, die Hauptbuchung wird
      // wieder eine gewoehnliche Buchung.
      if (gegenIst != null)
      {
        schritte.add(loeschen(gegenIst.id()));
      }
      teileIst.keySet().forEach(id -> schritte.add(loeschen(id)));
      schritte.add(new Schritt(Art.AENDERN, hauptId, null, BuchungEingabe.leer()));
      return new Plan(befundeSoll.isEmpty() ? schritte : List.of(), befundeSoll,
          befundeIst(ist));
    }

    if (hauptBuchungsartId == null)
    {
      // wortgleich zur Bedingung in SplitbuchungsContainer.store()
      befundeSoll.add("Buchungsart bei der Hauptbuchung fehlt.");
    }

    Set<Long> gesehen = new LinkedHashSet<>();
    List<BigDecimal> betraege = new ArrayList<>();
    for (int i = 0; i < teile.size(); i++)
    {
      SollTeil t = teile.get(i);
      BuchungEingabe f = t.felder() == null ? BuchungEingabe.leer() : t.felder();
      if (f.betrag() == null)
      {
        befundeSoll.add("Splitteil " + (i + 1) + ": betrag fehlt.");
      }
      else
      {
        betraege.add(f.betrag());
      }
      if (t.id() == null)
      {
        schritte.add(new Schritt(Art.ANLEGEN, null, SplitRegel.TYP_SPLIT, f));
        continue;
      }
      if (!teileIst.containsKey(t.id()))
      {
        befundeSoll.add("Splitteil " + (i + 1) + ": Buchung " + t.id()
            + " gehoert nicht zu dieser Gruppe.");
        continue;
      }
      if (!gesehen.add(t.id()))
      {
        befundeSoll.add("Splitteil " + (i + 1) + ": Buchung " + t.id()
            + " ist doppelt angegeben.");
        continue;
      }
      schritte.add(new Schritt(Art.AENDERN, t.id(), SplitRegel.TYP_SPLIT, f));
    }

    if (hauptBetrag != null && betraege.size() == teile.size()
        && !Cent.gleich(Cent.summe(betraege), hauptBetrag))
    {
      befundeSoll.add("Summe der Splitteile ist " + Cent.text(Cent.summe(betraege))
          + ", die Hauptbuchung lautet auf " + Cent.text(hauptBetrag) + ".");
    }

    for (Long id : teileIst.keySet())
    {
      if (!gesehen.contains(id))
      {
        schritte.add(loeschen(id));
      }
    }

    // Gegenbuchung zuletzt: sie haengt am Betrag der Hauptbuchung.
    BigDecimal gegenBetrag = hauptBetrag == null ? null : hauptBetrag.negate();
    BuchungEingabe gegenFelder = new BuchungEingabe(null, null, gegenBetrag, null, null,
        hauptBuchungsartId, null, null, null, null, null, null, null, null);
    schritte.add(gegenIst == null
        ? new Schritt(Art.ANLEGEN, null, SplitRegel.TYP_GEGEN, gegenFelder)
        : new Schritt(Art.AENDERN, gegenIst.id(), SplitRegel.TYP_GEGEN, gegenFelder));

    return new Plan(befundeSoll.isEmpty() ? schritte : List.of(), befundeSoll,
        befundeIst(ist));
  }

  /**
   * Zustand der vorhandenen Gruppe - aber nur, wenn ueberhaupt eine da ist.
   * <p>
   * Eine gewoehnliche Buchung, die gerade erst gesplittet werden soll, ist keine
   * defekte Gruppe, sondern noch gar keine. Sie als solche zu melden, waere fuer
   * einen Aufrufer die schlechteste Art von Auskunft: fuenf Befunde, von denen
   * keiner ein Problem beschreibt.
   */
  private static List<String> befundeIst(Collection<IstZeile> ist)
  {
    if (ist == null || ist.isEmpty())
    {
      return List.of();
    }
    boolean schonGruppe = ist.size() > 1 || ist.stream()
        .anyMatch(z -> z.splitId() != null || z.splitTyp() != null);
    return schonGruppe ? SplitRegel.pruefe(alsRegelzeilen(ist)) : List.of();
  }

  private static Schritt loeschen(long id)
  {
    return new Schritt(Art.LOESCHEN, id, null, null);
  }

  private static boolean istTyp(IstZeile z, int typ)
  {
    return z.splitTyp() != null && z.splitTyp() == typ;
  }

  private static List<SplitRegel.Zeile> alsRegelzeilen(Collection<IstZeile> ist)
  {
    List<SplitRegel.Zeile> out = new ArrayList<>();
    if (ist != null)
    {
      for (IstZeile z : ist)
      {
        out.add(new SplitRegel.Zeile(z.id(), z.splitId(), z.splitTyp(), z.betrag()));
      }
    }
    return out;
  }
}
