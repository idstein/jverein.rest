package de.jost_net.JVerein.rest.v1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import de.jost_net.JVerein.keys.ArtBuchungsart;
import de.jost_net.JVerein.keys.Kontoart;
import de.jost_net.JVerein.keys.SplitbuchungTyp;
import de.jost_net.JVerein.keys.StatusBuchungsart;
import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.api.Parameter;
import de.jost_net.JVerein.rest.api.UngueltigerParameter;
import de.jost_net.JVerein.rest.sql.StammdatenAbfrage;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.annotation.Request;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;
import de.willuhn.logging.Logger;

/**
 * Stammdaten der v1-API: Konten, Buchungsarten, Buchungsklassen, Projekte und
 * die Schluesselverzeichnisse.
 * <p>
 * Wozu: eine Buchung verweist auf Konto, Buchungsart, Buchungsklasse und
 * Projekt ueber IDs. Ohne diese Endpunkte bleibt einem automatisierten Aufrufer
 * nur, IDs zu raten oder fest zu verdrahten. Beides geht still schief - eine
 * verdrahtete Buchungsart-ID zeigt nach einer Stammdatenaenderung auf etwas
 * anderes, ohne dass irgendein Aufruf fehlschlaegt.
 * <p>
 * Die Schluesseltexte stammen ausnahmslos aus den Klassen von JVerein
 * ({@code Kontoart}, {@code ArtBuchungsart}, {@code StatusBuchungsart},
 * {@code SplitbuchungTyp}) und werden hier nicht nachgebaut. Kommt dort ein
 * Schluessel hinzu, taucht er hier automatisch auf. Eine eigene Kopie waere
 * genau die Art stiller Abweichung, die diese API vermeiden soll - und
 * {@code Kontoart.ANLAGE} als "2" zu verdrahten waere ihr haeufigster Fall.
 * <p>
 * Kein Limit und keine Seitenblaetterung: die Mengen sind klein (34 Konten, 69
 * Buchungsarten in den Echtdaten) und nur vollstaendig sinnvoll.
 */
@Doc("Jverein v1: Stammdaten - Konten, Buchungsarten, Buchungsklassen, Projekte")
public class StammdatenV1Bean implements AutoRestBean
{

  @Request
  private HttpServletRequest request = null;

  @Doc(value = "Alle Stammdaten in einem Aufruf: Konten, Buchungsarten, "
      + "Buchungsklassen, Projekte und Schluesselverzeichnisse.",
      example = "jverein/v1/stammdaten")
  @Path("/jverein/v1/stammdaten$")
  public Object alles()
  {
    try
    {
      Parameter p = parameter();
      Boolean nurOffene = p.jaNein("nurOffene");
      Boolean nurAktive = p.jaNein("nurAktive");

      return Json.zu(Antwort.erfolg()
          .mit("konten", kontenListe(nurOffene))
          .mit("buchungsarten", buchungsartenListe(nurAktive))
          .mit("buchungsklassen", Db.liste(StammdatenAbfrage.buchungsklassen()))
          .mit("projekte", Db.liste(StammdatenAbfrage.projekte()))
          .mit("schluessel", schluesselverzeichnis()));
    }
    catch (UngueltigerParameter e)
    {
      return Json.zu(Antwort.fehler(Fehlercode.UNGUELTIGE_EINGABE, e.getMessage()));
    }
    catch (Exception e)
    {
      Logger.error("Stammdaten konnten nicht gelesen werden", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  @Doc(value = "Konten. Parameter: nurOffene (true blendet aufgeloeste Konten aus).",
      example = "jverein/v1/stammdaten/konten?nurOffene=true")
  @Path("/jverein/v1/stammdaten/konten$")
  public Object konten()
  {
    return einzeln("konten", () -> kontenListe(parameter().jaNein("nurOffene")));
  }

  @Doc(value = "Buchungsarten. Parameter: nurAktive (true blendet die auf inaktiv "
      + "gesetzten aus).", example = "jverein/v1/stammdaten/buchungsarten?nurAktive=true")
  @Path("/jverein/v1/stammdaten/buchungsarten$")
  public Object buchungsarten()
  {
    return einzeln("buchungsarten",
        () -> buchungsartenListe(parameter().jaNein("nurAktive")));
  }

  @Doc(value = "Buchungsklassen", example = "jverein/v1/stammdaten/buchungsklassen")
  @Path("/jverein/v1/stammdaten/buchungsklassen$")
  public Object buchungsklassen()
  {
    return einzeln("buchungsklassen",
        () -> Db.liste(StammdatenAbfrage.buchungsklassen()));
  }

  @Doc(value = "Projekte", example = "jverein/v1/stammdaten/projekte")
  @Path("/jverein/v1/stammdaten/projekte$")
  public Object projekte()
  {
    return einzeln("projekte", () -> Db.liste(StammdatenAbfrage.projekte()));
  }

  @Doc(value = "Schluesselverzeichnisse: Bedeutung der numerischen Schluessel fuer "
      + "Kontoart, Art und Status der Buchungsart sowie Splitbuchungstyp.",
      example = "jverein/v1/stammdaten/schluessel")
  @Path("/jverein/v1/stammdaten/schluessel$")
  public Object schluessel()
  {
    return Json.zu(Antwort.erfolg().mit("schluessel", schluesselverzeichnis()));
  }

  // ------------------------------------------------------------------

  private Parameter parameter()
  {
    return new Parameter(request == null ? null : request::getParameter);
  }

  /** Ein Endpunkt, der genau eine Liste liefert - immer im selben Envelope. */
  private Object einzeln(String feld, Lieferant lieferant)
  {
    try
    {
      return Json.zu(Antwort.erfolg().mit(feld, lieferant.hole()));
    }
    catch (UngueltigerParameter e)
    {
      return Json.zu(Antwort.fehler(Fehlercode.UNGUELTIGE_EINGABE, e.getMessage()));
    }
    catch (Exception e)
    {
      Logger.error(feld + " konnten nicht gelesen werden", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  private interface Lieferant
  {
    List<Map<String, Object>> hole() throws Exception;
  }

  private List<Map<String, Object>> kontenListe(Boolean nurOffene) throws Exception
  {
    List<Map<String, Object>> konten = Db.liste(StammdatenAbfrage.konten(nurOffene));
    for (Map<String, Object> k : konten)
    {
      k.put("kontoart_text", text(Kontoart.getByKey(alsInt(k.get("kontoart")))));
    }
    return konten;
  }

  private List<Map<String, Object>> buchungsartenListe(Boolean nurAktive)
      throws Exception
  {
    int inaktiv = Schluessel.wert(StatusBuchungsart.class, "INACTIVE",
        StatusBuchungsart.INACTIVE);
    List<Map<String, Object>> arten = Db
        .liste(StammdatenAbfrage.buchungsarten(nurAktive, inaktiv));
    for (Map<String, Object> a : arten)
    {
      a.put("art_text", ArtBuchungsart.get(alsInt(a.get("art"))));
      a.put("status_text", StatusBuchungsart.get(alsInt(a.get("status"))));
    }
    return arten;
  }

  /**
   * Die Schluesselverzeichnisse, gelesen aus den Klassen von JVerein.
   *
   * @see Schluessel warum ueber Reflexion und nicht ueber deren getArray()
   */
  private Map<String, Object> schluesselverzeichnis()
  {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("kontoart", kontoarten());
    m.put("art_buchungsart", Schluessel.katalog(ArtBuchungsart.class));
    m.put("status_buchungsart", Schluessel.katalog(StatusBuchungsart.class));
    m.put("splitbuchung_typ", Schluessel.katalog(SplitbuchungTyp.class));
    return m;
  }

  private static List<Map<String, Object>> kontoarten()
  {
    List<Map<String, Object>> out = new ArrayList<>();
    try
    {
      for (Kontoart ka : Kontoart.values())
      {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("schluessel", ka.getKey());
        e.put("name", ka.name());
        e.put("text", ka.getText());
        // LIMIT und LIMIT_RUECKLAGE sind keine Kontoarten, sondern Grenzen:
        // darunter zaehlt ein Konto regulaer in die Salden, darueber nicht.
        // Wer die Salden nachbilden will, braucht genau diese Grenzen.
        e.put("abgrenzung", ka == Kontoart.LIMIT || ka == Kontoart.LIMIT_RUECKLAGE);
        out.add(e);
      }
    }
    catch (Throwable t)
    {
      Logger.error("jverein.rest: Kontoarten nicht lesbar", t);
    }
    return out;
  }

  private static String text(Kontoart ka)
  {
    return ka == null ? null : ka.getText();
  }

  private static int alsInt(Object v)
  {
    return v instanceof Number n ? n.intValue() : -1;
  }
}
