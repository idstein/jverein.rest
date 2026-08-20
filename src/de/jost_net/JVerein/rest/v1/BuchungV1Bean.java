package de.jost_net.JVerein.rest.v1;

import java.util.ArrayList;
import java.util.List;

import javax.servlet.http.HttpServletRequest;

import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.api.Parameter;
import de.jost_net.JVerein.rest.api.UngueltigerParameter;
import de.jost_net.JVerein.rest.sql.Abfrage;
import de.jost_net.JVerein.rest.sql.BuchungAbfrage;
import de.jost_net.JVerein.rest.sql.BuchungAbfrage.Kriterien;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.annotation.Request;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;
import de.willuhn.logging.Logger;

/**
 * Buchungssuche der v1-API.
 * <p>
 * Unterschiede zum bestehenden {@code /jverein/buchung/list}:
 * <ul>
 *   <li>Filterbar und seitenweise statt "alles oder nichts". Der Altpfad liefert
 *       ueber 4.000 Buchungen als rund 2 MB JSON.</li>
 *   <li>Ein SQL-Roundtrip statt N+1. {@code JsonUtil} reflektiert ueber alle
 *       Getter, wodurch {@code getJahresabschluss()}, {@code getKonto()} und
 *       {@code getSteuer()} je eine eigene Abfrage <em>pro Zeile</em> ausloesen.</li>
 *   <li>Eigene, explizite Feldnamen. Beim Sprung auf JVerein 4.x sind aus der
 *       Alt-Antwort still zwoelf Felder verschwunden, weil sich Getter umbenannt
 *       haben - ohne Compilerfehler, ohne Test.</li>
 *   <li>Betraege als Zahl statt als lokalisierter String.</li>
 *   <li>Einheitlicher Envelope statt vier verschiedener Antwortformen.</li>
 * </ul>
 * <p>
 * Die Methoden werfen bewusst nicht: {@code RestServiceImpl} kennt nur
 * {@code sendError(500)} mit HTML-Seite. Fehler kommen deshalb als HTTP 200 mit
 * {@code ok:false} und einem stabilen Code zurueck, damit ein automatisierter
 * Aufrufer entscheiden kann, ob eine Wiederholung sinnvoll ist.
 *
 * @see StammdatenV1Bean fuer die IDs, auf die hier gefiltert wird
 */
@Doc("Jverein v1: Buchungssuche mit Filtern und Seitenblaetterung")
public class BuchungV1Bean implements AutoRestBean
{

  @Request
  private HttpServletRequest request = null;

  @Doc(value = "Sucht Buchungen. Parameter: von, bis (yyyy-MM-dd oder dd.MM.yyyy), "
      + "konto, buchungsart, buchungsklasse, betrag, zweck, ohneBeleg (true/false), "
      + "limit (max 500), offset.",
      example = "jverein/v1/buchung/suche?von=2026-01-01&bis=2026-12-31&ohneBeleg=true")
  @Path("/jverein/v1/buchung/suche$")
  public Object suche()
  {
    try
    {
      Kriterien k = kriterien();
      Abfrage suche = BuchungAbfrage.suche(k);

      List<?> zeilen = Db.liste(suche);
      long gesamt = Db.zahl(BuchungAbfrage.anzahl(k));
      List<Object> p = suche.parameter();

      return Json.zu(Antwort.erfolg()
          .mit("gesamt", gesamt)
          .mit("limit", p.get(p.size() - 2))
          .mit("offset", p.get(p.size() - 1))
          .mit("buchungen", zeilen));
    }
    catch (UngueltigerParameter e)
    {
      return Json.zu(Antwort.fehler(Fehlercode.UNGUELTIGE_EINGABE, e.getMessage()));
    }
    catch (Exception e)
    {
      Logger.error("Buchungssuche fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  /**
   * Liefert das erzeugte SQL, ohne es auszufuehren. Zum Nachvollziehen, was ein
   * Filter tatsaechlich bewirkt - und damit ein Aufrufer eine Abfrage pruefen
   * kann, bevor er sie stellt.
   */
  @Doc(value = "Zeigt das SQL zur aktuellen Filterkombination, ohne es auszufuehren",
      example = "jverein/v1/buchung/suche/erklaerung?konto=4")
  @Path("/jverein/v1/buchung/suche/erklaerung$")
  public Object erklaerung()
  {
    try
    {
      Abfrage a = BuchungAbfrage.suche(kriterien());
      List<Object> p = new ArrayList<>(a.parameter());
      return Json.zu(Antwort.erfolg().mit("sql", a.sql())
          .mit("parameter", p.stream().map(String::valueOf).toList()));
    }
    catch (UngueltigerParameter e)
    {
      return Json.zu(Antwort.fehler(Fehlercode.UNGUELTIGE_EINGABE, e.getMessage()));
    }
  }

  private Kriterien kriterien() throws UngueltigerParameter
  {
    Parameter p = new Parameter(request == null ? null : request::getParameter);
    return new Kriterien(p.datum("von"), p.datum("bis"), p.zahl("konto"),
        p.zahl("buchungsart"), p.zahl("buchungsklasse"), p.betrag("betrag"),
        p.text("zweck"), p.jaNein("ohneBeleg"), p.ganzzahl("limit"),
        p.ganzzahl("offset"));
  }
}
