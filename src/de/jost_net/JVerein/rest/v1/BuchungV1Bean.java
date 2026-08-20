package de.jost_net.JVerein.rest.v1;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.json.JSONObject;

import de.jost_net.JVerein.Einstellungen;
import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.sql.BuchungAbfrage;
import de.jost_net.JVerein.rest.sql.BuchungAbfrage.Abfrage;
import de.jost_net.JVerein.rest.sql.BuchungAbfrage.Kriterien;
import de.jost_net.JVerein.rmi.JVereinDBService;
import de.willuhn.datasource.rmi.ResultSetExtractor;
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
 */
@Doc("Jverein v1: Buchungssuche mit Filtern und Seitenblaetterung")
public class BuchungV1Bean implements AutoRestBean
{

  @Request
  private HttpServletRequest request = null;

  @Doc(value = "Sucht Buchungen. Parameter: von, bis (yyyy-MM-dd), konto, buchungsart, "
      + "buchungsklasse, betrag, zweck, ohneBeleg (true/false), limit (max 500), offset.",
      example = "jverein/v1/buchung/suche?von=2026-01-01&bis=2026-12-31&ohneBeleg=true")
  @Path("/jverein/v1/buchung/suche$")
  public Object suche()
  {
    try
    {
      Kriterien k = kriterien();
      Abfrage suche = BuchungAbfrage.suche(k);
      Abfrage anzahl = BuchungAbfrage.anzahl(k);

      JVereinDBService db = (JVereinDBService) Einstellungen.getDBService();
      List<Map<String, Object>> zeilen = frage(db, suche);
      List<Map<String, Object>> summe = frage(db, anzahl);

      long gesamt = summe.isEmpty() ? 0
          : ((Number) summe.get(0).values().iterator().next()).longValue();

      return Json.zu(Antwort.erfolg()
          .mit("gesamt", gesamt)
          .mit("limit", suche.parameter().get(suche.parameter().size() - 2))
          .mit("offset", suche.parameter().get(suche.parameter().size() - 1))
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
    return new Kriterien(datum("von"), datum("bis"), zahl("konto"),
        zahl("buchungsart"), zahl("buchungsklasse"), betrag("betrag"),
        text("zweck"), jaNein("ohneBeleg"), ganzzahl("limit"), ganzzahl("offset"));
  }

  private static List<Map<String, Object>> frage(JVereinDBService db, Abfrage a)
      throws Exception
  {
    ResultSetExtractor x = rs -> {
      List<Map<String, Object>> out = new ArrayList<>();
      ResultSetMetaData md = rs.getMetaData();
      while (rs.next())
      {
        Map<String, Object> zeile = new LinkedHashMap<>();
        for (int i = 1; i <= md.getColumnCount(); i++)
        {
          Object v = rs.getObject(i);
          // Datum als ISO-String, Betraege bleiben Zahl
          if (v instanceof java.sql.Date d)
          {
            v = d.toLocalDate().toString();
          }
          zeile.put(md.getColumnLabel(i).toLowerCase(), v);
        }
        out.add(zeile);
      }
      return out;
    };
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> r = (List<Map<String, Object>>) db.execute(a.sql(),
        a.parameter().toArray(), x);
    return r == null ? List.of() : r;
  }

  private String text(String name)
  {
    String v = request == null ? null : request.getParameter(name);
    return v == null || v.isBlank() ? null : v.trim();
  }

  private LocalDate datum(String name) throws UngueltigerParameter
  {
    String v = text(name);
    if (v == null)
    {
      return null;
    }
    try
    {
      return LocalDate.parse(v);
    }
    catch (DateTimeParseException e)
    {
      throw new UngueltigerParameter(name + " muss im Format yyyy-MM-dd angegeben "
          + "werden, war: " + v);
    }
  }

  private Long zahl(String name) throws UngueltigerParameter
  {
    String v = text(name);
    if (v == null)
    {
      return null;
    }
    try
    {
      return Long.valueOf(v);
    }
    catch (NumberFormatException e)
    {
      throw new UngueltigerParameter(name + " muss eine Zahl sein, war: " + v);
    }
  }

  private Integer ganzzahl(String name) throws UngueltigerParameter
  {
    Long l = zahl(name);
    return l == null ? null : Integer.valueOf(l.intValue());
  }

  private BigDecimal betrag(String name) throws UngueltigerParameter
  {
    String v = text(name);
    if (v == null)
    {
      return null;
    }
    try
    {
      // beide Schreibweisen zulassen, 73,00 und 73.00
      return new BigDecimal(v.replace(',', '.'));
    }
    catch (NumberFormatException e)
    {
      throw new UngueltigerParameter(name + " muss ein Betrag sein, war: " + v);
    }
  }

  private Boolean jaNein(String name)
  {
    String v = text(name);
    if (v == null)
    {
      return null;
    }
    return Boolean.valueOf("true".equalsIgnoreCase(v) || "1".equals(v));
  }

  /** Nur intern, um Parameterfehler von Serverfehlern zu trennen. */
  private static class UngueltigerParameter extends Exception
  {
    private static final long serialVersionUID = 1L;

    UngueltigerParameter(String meldung)
    {
      super(meldung);
    }
  }
}
