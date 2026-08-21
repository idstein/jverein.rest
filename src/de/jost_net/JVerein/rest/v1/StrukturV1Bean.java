package de.jost_net.JVerein.rest.v1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.jost_net.JVerein.keys.Kontoart;
import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.sql.StrukturAbfrage;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;
import de.willuhn.logging.Logger;

/**
 * Jahresabschluss, Wirtschaftsplan und Anlagenverzeichnis.
 * <p>
 * <b>Lesend.</b> Das ist eine Entscheidung, keine Luecke:
 * <ul>
 *   <li>Einen <b>Jahresabschluss</b> anzulegen sperrt einen Zeitraum fuer alle
 *       weiteren Buchungen und erzeugt in JVerein zugleich die
 *       Abschreibungsbuchungen. Die Afa-Rechnung nachzubauen ist ausdruecklich
 *       ausgeschlossen - ein halb nachgebauter Abschluss waere schlimmer als
 *       keiner.</li>
 *   <li>Eine <b>Anlage</b> ist kein eigener Datensatz, sondern ein Konto mit
 *       Afa-Feldern. Sie zu schreiben hiesse, die Abschreibung mitzurechnen.</li>
 * </ul>
 * Beides bleibt der Oberflaeche vorbehalten. Was hier fehlt, ist bewusst nicht
 * da; ein Aufrufer soll das aus der Dokumentation erfahren und nicht aus einem
 * Fehlschlag.
 * <p>
 * Die Kontoart wird aus {@code Kontoart.ANLAGE} gelesen, nicht als 2 verdrahtet:
 * die Schluessel des Enums sind nicht an die Reihenfolge gebunden, und eine
 * Umnummerierung liefert sonst still das falsche Konto.
 */
@Doc("Jverein v1: Jahresabschluss, Wirtschaftsplan und Anlagenverzeichnis (lesend)")
public class StrukturV1Bean implements AutoRestBean
{

  @Doc(value = "Jahresabschluesse mit der Zahl der Buchungen in ihrem Zeitraum",
      example = "jverein/v1/jahresabschluss")
  @Path("/jverein/v1/jahresabschluss$")
  public Object jahresabschluesse()
  {
    return liefere("jahresabschluesse", () -> {
      List<Map<String, Object>> l = Db.liste(StrukturAbfrage.jahresabschluesse());
      return Antwort.erfolg().mit("jahresabschluesse", l).mit("hinweis",
          "Lesend. Ein Abschluss sperrt seinen Zeitraum und erzeugt in JVerein die "
              + "Abschreibungsbuchungen; das bleibt der Oberflaeche vorbehalten.");
    });
  }

  @Doc(value = "Wirtschaftsplaene mit der Zahl ihrer Posten",
      example = "jverein/v1/wirtschaftsplan")
  @Path("/jverein/v1/wirtschaftsplan$")
  public Object wirtschaftsplaene()
  {
    return liefere("wirtschaftsplaene", () -> Antwort.erfolg()
        .mit("wirtschaftsplaene", Db.liste(StrukturAbfrage.wirtschaftsplaene())));
  }

  @Doc(value = "Ein Wirtschaftsplan mit allen Posten und der Summe je Art",
      example = "jverein/v1/wirtschaftsplan/1")
  @Path("/jverein/v1/wirtschaftsplan/([0-9]{1,8})$")
  public Object wirtschaftsplan(String id)
  {
    return liefere("wirtschaftsplan", () -> {
      long plan = Long.parseLong(id);
      List<Map<String, Object>> alle = Db.liste(StrukturAbfrage.wirtschaftsplaene());
      Map<String, Object> kopf = null;
      for (Map<String, Object> w : alle)
      {
        if (w.get("id") instanceof Number n && n.longValue() == plan)
        {
          kopf = w;
        }
      }
      if (kopf == null)
      {
        return Antwort.fehler(Fehlercode.NICHT_GEFUNDEN,
            "Wirtschaftsplan " + id + " gibt es nicht.");
      }
      List<Map<String, Object>> posten = Db
          .liste(StrukturAbfrage.wirtschaftsplanposten(plan));
      return Antwort.erfolg().mit("wirtschaftsplan", kopf).mit("posten", posten)
          .mit("summe_je_art", summeJeArt(posten));
    });
  }

  @Doc(value = "Anlagenverzeichnis - Konten der Kontoart Anlage, mit Afa-Feldern",
      example = "jverein/v1/anlage")
  @Path("/jverein/v1/anlage$")
  public Object anlagen()
  {
    return liefere("anlagen", () -> {
      // getKey() ist ein Methodenaufruf, keine einkopierte Konstante - anders
      // als bei den int-Konstanten der Schluesselklassen genuegt das hier.
      int schluessel = Kontoart.ANLAGE.getKey();
      List<Map<String, Object>> l = Db.liste(StrukturAbfrage.anlagen(schluessel));
      return Antwort.erfolg().mit("kontoart", schluessel).mit("anlagen", l).mit("hinweis",
          "Lesend. Eine Anlage ist ein Konto mit Afa-Feldern; sie zu schreiben hiesse, "
              + "die Abschreibung nachzurechnen.");
    });
  }

  // ------------------------------------------------------------------

  /**
   * Summe der Posten je Art. Die Bedeutung der Art liefert
   * {@code /jverein/v1/stammdaten/schluessel}; hier wird nur gruppiert, nicht
   * gedeutet.
   */
  private static List<Map<String, Object>> summeJeArt(List<Map<String, Object>> posten)
  {
    Map<Object, double[]> je = new LinkedHashMap<>();
    for (Map<String, Object> p : posten)
    {
      Object art = p.get("art");
      double soll = p.get("soll") instanceof Number n ? n.doubleValue() : 0;
      je.computeIfAbsent(art, x -> new double[2])[0] += soll;
      je.get(art)[1]++;
    }
    List<Map<String, Object>> out = new ArrayList<>();
    je.forEach((art, w) -> {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("art", art);
      m.put("anzahl", (long) w[1]);
      m.put("soll", de.jost_net.JVerein.rest.regeln.Cent.of(w[0]));
      out.add(m);
    });
    return out;
  }

  private interface Lieferant
  {
    Antwort hole() throws Exception;
  }

  private Object liefere(String was, Lieferant lieferant)
  {
    try
    {
      return Json.zu(lieferant.hole());
    }
    catch (Exception e)
    {
      Logger.error(was + " konnte nicht gelesen werden", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }
}
