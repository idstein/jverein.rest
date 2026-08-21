package de.jost_net.JVerein.rest.v1;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.api.Methode;
import de.jost_net.JVerein.rest.api.UngueltigerParameter;
import de.jost_net.JVerein.rest.regeln.SplitRegel;
import de.jost_net.JVerein.rest.schreib.BuchungEingabe;
import de.jost_net.JVerein.rest.schreib.SplitPlan;
import de.jost_net.JVerein.rest.schreib.SplitPlan.IstZeile;
import de.jost_net.JVerein.rest.schreib.SplitPlan.Plan;
import de.jost_net.JVerein.rest.schreib.SplitPlan.Schritt;
import de.jost_net.JVerein.rest.schreib.SplitPlan.SollTeil;
import de.jost_net.JVerein.rest.schreib.TransferPlan;
import de.jost_net.JVerein.rest.schreib.TransferPlan.Angabe;
import de.jost_net.JVerein.rest.sql.BuchungAbfrage;
import de.jost_net.JVerein.rmi.Buchung;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.annotation.Request;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;

/**
 * Schreibende Endpunkte der v1-API.
 * <p>
 * Drei Dinge gelten fuer alle:
 * <ul>
 *   <li><b>Geschrieben wird ueber die Fachobjekte</b>, nie per SQL. Nur so
 *       laufen {@code plausi()}, die Abschlusssperre und JVereins eigene
 *       Aufraeumarbeiten mit.</li>
 *   <li><b>{@code dryRun=true}</b> prueft alles und schreibt nichts. Der Plan
 *       kommt trotzdem zurueck - fuer einen Automaten ist das die Gelegenheit,
 *       vor dem Schreiben zu sehen, was passieren wuerde.</li>
 *   <li><b>{@code clientRef}</b> schuetzt vor Doppelausfuehrung. Ohne ihn wird
 *       eine Wiederholung zu einer zweiten Buchung.</li>
 * </ul>
 * <p>
 * Aggregate werden als Ganzes geschrieben. Eine Buchung, die zu einer
 * Splitgruppe gehoert, ist ueber {@code aendern} <b>nicht</b> aenderbar - sonst
 * liesse sich die Summenbedingung von aussen brechen, ohne dass etwas
 * fehlschlaegt.
 *
 * @see Schreibvorgang zur Sperre und zur Transaktionsklammer
 */
@Doc("Jverein v1: Buchungen anlegen, aendern, loeschen, splitten und umbuchen")
public class BuchungSchreibV1Bean implements AutoRestBean
{

  @Request
  private HttpServletRequest request = null;

  @Doc(value = "Legt eine Buchung an. Felder: konto, datum, betrag, zweck, name, "
      + "buchungsart, buchungsklasse, projekt, kommentar, art, auszugsnummer, "
      + "blattnummer, geprueft, iban. Dazu clientRef und dryRun. Als Query-Parameter "
      + "oder als JSON-Koerper.",
      example = "POST jverein/v1/buchung/anlegen?konto=4&datum=2026-08-21&betrag=73,00&zweck=Test&clientRef=abc-1")
  @Path("/jverein/v1/buchung/anlegen$")
  public Object anlegen()
  {
    Eingang ein;
    BuchungEingabe felder;
    boolean trocken;
    try
    {
      ein = new Eingang(request);
      felder = ein.buchung();
      trocken = ein.dryRun();
    }
    catch (UngueltigerParameter e)
    {
      return fehlerhafteEingabe(e);
    }

    Object verweigert = waechter(ein, trocken);
    if (verweigert != null)
    {
      return verweigert;
    }

    List<String> befunde = felder.pruefe(LocalDate.now());
    if (!befunde.isEmpty())
    {
      return Json.zu(Antwort.ausBefunden(Fehlercode.PFLICHTFELD_FEHLT,
          "Die Buchung kann so nicht angelegt werden.", befunde));
    }
    if (trocken)
    {
      return Json.zu(Antwort.erfolg().mit("dryRun", true)
          .mit("meldung", "Die Angaben sind vollstaendig. Es wurde nichts geschrieben; "
              + "die endgueltige Pruefung macht JVerein beim Speichern."));
    }

    return Schreibvorgang.fuehreAus("buchung/anlegen", ein.clientRef(), () -> {
      Buchung b = Buchungsschreiber.neu();
      Buchungsschreiber.uebernimm(b, felder, true);
      b.store();
      return Antwort.erfolg().mit("buchung", Buchungsschreiber.kurz(b));
    });
  }

  @Doc(value = "Aendert eine Buchung. Nur angegebene Felder werden geaendert; eine "
      + "leere Zeichenkette leert ein Textfeld. Buchungen einer Splitgruppe sind hier "
      + "nicht aenderbar - dafuer gibt es .../split.",
      example = "POST jverein/v1/buchung/9042/aendern?zweck=Korrigiert")
  @Path("/jverein/v1/buchung/([0-9]{1,8})/aendern$")
  public Object aendern(String id)
  {
    Eingang ein;
    BuchungEingabe felder;
    boolean trocken;
    try
    {
      ein = new Eingang(request);
      felder = ein.buchung();
      trocken = ein.dryRun();
    }
    catch (UngueltigerParameter e)
    {
      return fehlerhafteEingabe(e);
    }

    Object verweigert = waechter(ein, trocken);
    if (verweigert != null)
    {
      return verweigert;
    }

    List<String> befunde = felder.pruefeAenderung(LocalDate.now());
    if (!befunde.isEmpty())
    {
      return Json.zu(Antwort.ausBefunden(Fehlercode.UNGUELTIGE_EINGABE,
          "Die Aenderung wurde nicht ausgefuehrt.", befunde));
    }

    return Schreibvorgang.fuehreAus("buchung/aendern", ein.clientRef(), () -> {
      Buchung b = Buchungsschreiber.lade(id);
      if (b.getSplitId() != null)
      {
        return Antwort.fehler(Fehlercode.FACHLICH_ABGELEHNT,
            "Buchung " + id + " gehoert zur Splitgruppe " + b.getSplitId()
                + ". Einzeln geaendert bricht die Summenbedingung. Die ganze Gruppe "
                + "ueber /jverein/v1/buchung/" + b.getSplitId() + "/split schicken.");
      }
      if (trocken)
      {
        return Antwort.erfolg().mit("dryRun", true).mit("buchung",
            Buchungsschreiber.kurz(b));
      }
      Buchungsschreiber.uebernimm(b, felder, false);
      b.store();
      return Antwort.erfolg().mit("buchung", Buchungsschreiber.kurz(b));
    });
  }

  @Doc(value = "Loescht eine Buchung. Achtung: JVerein entfernt dabei auch die "
      + "angehaengten Belege aus dem Archiv.",
      example = "POST jverein/v1/buchung/9042/loeschen?clientRef=abc-2")
  @Path("/jverein/v1/buchung/([0-9]{1,8})/loeschen$")
  public Object loeschen(String id)
  {
    Eingang ein = new Eingang(request);
    boolean trocken;
    try
    {
      trocken = ein.dryRun();
    }
    catch (UngueltigerParameter e)
    {
      return fehlerhafteEingabe(e);
    }

    Object verweigert = waechter(ein, trocken);
    if (verweigert != null)
    {
      return verweigert;
    }

    return Schreibvorgang.fuehreAus("buchung/loeschen", ein.clientRef(), () -> {
      Buchung b = Buchungsschreiber.lade(id);
      Map<String, Object> vorher = Buchungsschreiber.kurz(b);
      if (b.getSplitId() != null)
      {
        return Antwort.fehler(Fehlercode.FACHLICH_ABGELEHNT,
            "Buchung " + id + " gehoert zur Splitgruppe " + b.getSplitId()
                + ". Einzeln geloescht bliebe eine unvollstaendige Gruppe zurueck. "
                + "Die ganze Gruppe ueber /jverein/v1/buchung/" + b.getSplitId()
                + "/split schicken.");
      }
      if (trocken)
      {
        return Antwort.erfolg().mit("dryRun", true).mit("wuerdeGeloescht", vorher);
      }
      b.delete();
      return Antwort.erfolg().mit("geloescht", vorher);
    });
  }

  /**
   * Der vollstaendige Soll-Zustand einer Splitgruppe.
   * <p>
   * Erwartet einen JSON-Koerper mit {@code teile}. Ein Teil hat {@code betrag}
   * und optional {@code id} (vorhandener Teil) sowie die uebrigen Felder einer
   * Buchung. Eine leere Liste loest die Gruppe auf.
   */
  @Doc(value = "Setzt eine Splitgruppe auf den uebergebenen Soll-Zustand. JSON-Koerper: "
      + "{\"teile\":[{\"id\":502,\"betrag\":60.00},{\"betrag\":40.00,\"buchungsart\":12}]}. "
      + "Die Gegenbuchung wird abgeleitet, nicht angegeben. Leere Liste loest die Gruppe auf.",
      example = "POST jverein/v1/buchung/8516/split")
  @Path("/jverein/v1/buchung/([0-9]{1,8})/split$")
  public Object split(String id)
  {
    Eingang ein;
    List<SollTeil> teile;
    BuchungEingabe hauptAenderung;
    boolean trocken;
    try
    {
      ein = new Eingang(request);
      teile = ein.splitteile();
      hauptAenderung = ein.buchung();
      trocken = ein.dryRun();
    }
    catch (UngueltigerParameter e)
    {
      return fehlerhafteEingabe(e);
    }

    Object verweigert = waechter(ein, trocken);
    if (verweigert != null)
    {
      return verweigert;
    }

    if (teile == null)
    {
      return Json.zu(Antwort.fehler(Fehlercode.PFLICHTFELD_FEHLT,
          "teile fehlt. Erwartet wird der vollstaendige Soll-Zustand der Gruppe als "
              + "JSON-Koerper, zum Beispiel {\"teile\":[{\"betrag\":60.00},"
              + "{\"betrag\":40.00}]}. Eine leere Liste loest die Gruppe auf."));
    }

    return Schreibvorgang.fuehreAus("buchung/split", ein.clientRef(), () -> {
      long hauptId = Long.parseLong(id);
      Buchung haupt = Buchungsschreiber.lade(id);

      BigDecimal hauptBetrag = hauptAenderung.betrag() != null ? hauptAenderung.betrag()
          : (haupt.getBetrag() == null ? null : BigDecimal.valueOf(haupt.getBetrag()));
      Long hauptBuchungsart = hauptAenderung.buchungsartId() != null
          ? hauptAenderung.buchungsartId()
          : haupt.getBuchungsartId();

      List<IstZeile> ist = leseGruppe(hauptId);
      Plan plan = SplitPlan.erstelle(hauptId, hauptBetrag, hauptBuchungsart, ist, teile);

      if (!plan.istAusfuehrbar())
      {
        return Antwort
            .ausBefunden(Fehlercode.INVARIANTE_VERLETZT,
                "Der uebergebene Soll-Zustand ergibt keine gueltige Splitgruppe.",
                plan.befundeSoll())
            .mit("befundeVorhandeneGruppe", plan.befundeIst());
      }
      if (trocken)
      {
        return Antwort.erfolg().mit("dryRun", true)
            .mit("schritte", alsListe(plan.schritte()))
            .mit("befundeVorhandeneGruppe", plan.befundeIst());
      }

      fuehreSchritteAus(plan.schritte(), haupt, hauptAenderung, teile.isEmpty());

      return Antwort.erfolg().mit("gruppe", hauptId)
          .mit("schritte", alsListe(plan.schritte()))
          .mit("befundeVorhandeneGruppe", plan.befundeIst())
          .mit("zustand", alsGruppenliste(leseGruppe(hauptId)));
    });
  }

  @Doc(value = "Bucht Geld zwischen zwei Konten um und legt dabei beide Seiten an. "
      + "Felder: vonKonto, nachKonto, betrag (positiv), datum, buchungsart, zweck, "
      + "buchungsklasse, projekt, kommentar.",
      example = "POST jverein/v1/buchung/transfer?vonKonto=4&nachKonto=7&betrag=250,00&datum=2026-08-12&buchungsart=42")
  @Path("/jverein/v1/buchung/transfer$")
  public Object transfer()
  {
    Eingang ein;
    Angabe angabe;
    boolean trocken;
    try
    {
      ein = new Eingang(request);
      angabe = ein.transfer();
      trocken = ein.dryRun();
    }
    catch (UngueltigerParameter e)
    {
      return fehlerhafteEingabe(e);
    }

    Object verweigert = waechter(ein, trocken);
    if (verweigert != null)
    {
      return verweigert;
    }

    List<String> befunde = TransferPlan.pruefe(angabe, LocalDate.now());
    if (!befunde.isEmpty())
    {
      return Json.zu(Antwort.ausBefunden(Fehlercode.UNGUELTIGE_EINGABE,
          "Die Umbuchung wurde nicht ausgefuehrt.", befunde));
    }

    TransferPlan.Paar paar = TransferPlan.paar(angabe);
    if (trocken)
    {
      return Json.zu(Antwort.erfolg().mit("dryRun", true)
          .mit("abgang", felderAlsMap(paar.abgang()))
          .mit("zugang", felderAlsMap(paar.zugang())));
    }

    return Schreibvorgang.fuehreAus("buchung/transfer", ein.clientRef(), () -> {
      List<Map<String, Object>> angelegt = new ArrayList<>();
      for (BuchungEingabe seite : paar.beide())
      {
        Buchung b = Buchungsschreiber.neu();
        Buchungsschreiber.uebernimm(b, seite, true);
        b.store();
        angelegt.add(Buchungsschreiber.kurz(b));
      }
      return Antwort.erfolg().mit("buchungen", angelegt).mit("hinweis",
          "Beide Seiten sind angelegt. Im Schema verbindet sie nichts - sie gehoeren "
              + "nur ueber Betrag und Datum zusammen.");
    });
  }

  // ------------------------------------------------------------------

  private void fuehreSchritteAus(List<Schritt> schritte, Buchung haupt,
      BuchungEingabe hauptAenderung, boolean aufloesen) throws Exception
  {
    long hauptId = Long.parseLong(haupt.getID());

    // Die Hauptbuchung zuerst: die Teile brauchen ihre ID als splitid, und bei
    // einer Betragsaenderung haengt die abgeleitete Gegenbuchung daran.
    if (!hauptAenderung.istLeer())
    {
      Buchungsschreiber.uebernimm(haupt, hauptAenderung, false);
    }
    if (aufloesen)
    {
      haupt.setSplitId(null);
      haupt.setSplitTyp(null);
    }
    else
    {
      haupt.setSplitId(hauptId);
      haupt.setSplitTyp(SplitRegel.TYP_HAUPT);
      haupt.setSplitbuchung(true);
    }
    haupt.store();

    for (Schritt s : schritte)
    {
      switch (s.art())
      {
        case LOESCHEN:
          Buchungsschreiber.lade(String.valueOf(s.id())).delete();
          break;
        case AENDERN:
          if (s.id() != null && s.id() == hauptId)
          {
            break; // schon oben erledigt
          }
          Buchung vorhanden = Buchungsschreiber.lade(String.valueOf(s.id()));
          Buchungsschreiber.uebernimm(vorhanden, s.felder(), false);
          vorhanden.setSplitId(hauptId);
          vorhanden.setSplitTyp(s.splitTyp());
          vorhanden.setSplitbuchung(true);
          vorhanden.store();
          break;
        case ANLEGEN:
          Buchung neu = Buchungsschreiber.neu();
          // Ein neuer Teil erbt Konto und Datum der Hauptbuchung; alles andere
          // kommt aus der Angabe. So macht es auch die Oberflaeche.
          neu.setKonto(haupt.getKonto());
          neu.setDatum(haupt.getDatum());
          neu.setBuchungsartId(haupt.getBuchungsartId());
          Buchungsschreiber.uebernimm(neu, s.felder(), false);
          neu.setSplitId(hauptId);
          neu.setSplitTyp(s.splitTyp());
          neu.setSplitbuchung(true);
          neu.store();
          break;
      }
    }
  }

  private static List<IstZeile> leseGruppe(long hauptId) throws Exception
  {
    List<IstZeile> out = new ArrayList<>();
    for (Map<String, Object> z : Db.liste(BuchungAbfrage.splitgruppe(hauptId)))
    {
      out.add(new IstZeile(zahl(z.get("id")), z.get("splitid") == null ? null
          : Long.valueOf(zahl(z.get("splitid"))),
          z.get("splittyp") == null ? null : Integer.valueOf((int) zahl(z.get("splittyp"))),
          z.get("betrag") == null ? null
              : BigDecimal.valueOf(((Number) z.get("betrag")).doubleValue())));
    }
    return out;
  }

  private static long zahl(Object o)
  {
    return o instanceof Number n ? n.longValue() : 0;
  }

  private static List<Map<String, Object>> alsListe(List<Schritt> schritte)
  {
    List<Map<String, Object>> out = new ArrayList<>();
    for (Schritt s : schritte)
    {
      Map<String, Object> m = new java.util.LinkedHashMap<>();
      m.put("art", s.art().name());
      m.put("id", s.id());
      m.put("splittyp", s.splitTyp());
      if (s.felder() != null && s.felder().betrag() != null)
      {
        m.put("betrag", s.felder().betrag());
      }
      out.add(m);
    }
    return out;
  }

  private static List<Map<String, Object>> alsGruppenliste(List<IstZeile> zeilen)
  {
    List<Map<String, Object>> out = new ArrayList<>();
    for (IstZeile z : zeilen)
    {
      Map<String, Object> m = new java.util.LinkedHashMap<>();
      m.put("id", z.id());
      m.put("splitid", z.splitId());
      m.put("splittyp", z.splitTyp());
      m.put("betrag", z.betrag());
      out.add(m);
    }
    return out;
  }

  private static Map<String, Object> felderAlsMap(BuchungEingabe e)
  {
    Map<String, Object> m = new java.util.LinkedHashMap<>();
    m.put("konto_id", e.kontoId());
    m.put("datum", e.datum() == null ? null : e.datum().toString());
    m.put("betrag", e.betrag());
    m.put("zweck", e.zweck());
    m.put("buchungsart_id", e.buchungsartId());
    return m;
  }

  /**
   * Laesst einen Schreibversuch mit unschaedlicher Methode nicht durch.
   * <p>
   * Ein Probelauf darf per GET kommen - er schreibt nichts, und so bleibt das
   * Erkunden der Schnittstelle im Browser moeglich.
   *
   * @return {@code null}, wenn weitergemacht werden darf.
   */
  private static Object waechter(Eingang ein, boolean trocken)
  {
    if (trocken || Methode.darfSchreiben(ein.methode()))
    {
      return null;
    }
    return Json.zu(Methode.abgelehnt(ein.methode(), ein.pfad()));
  }

  private static Object fehlerhafteEingabe(UngueltigerParameter e)
  {
    return Json.zu(Antwort.fehler(Fehlercode.UNGUELTIGE_EINGABE, e.getMessage()));
  }
}
