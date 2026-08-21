package de.jost_net.JVerein.rest.v1;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.servlet.http.HttpServletRequest;

import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.api.Parameter;
import de.jost_net.JVerein.rest.api.UngueltigerParameter;
import de.jost_net.JVerein.rest.regeln.AbrechnungslaufRegel;
import de.jost_net.JVerein.rest.regeln.Cent;
import de.jost_net.JVerein.rest.regeln.SplitRegel;
import de.jost_net.JVerein.rest.sql.PruefAbfrage;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.annotation.Request;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;
import de.willuhn.logging.Logger;

/**
 * Prueft die Aggregate, die das Schema nicht schuetzen kann.
 * <p>
 * Drei Invarianten haben in der Datenbank keine Entsprechung: ein Geldtransit
 * verbindet seine beiden Seiten durch nichts, eine Splitgruppe haelt nur ueber
 * {@code splitid} zusammen, und ein Abrechnungslauf hat keine Summenspalte.
 * Verletzungen bleiben deshalb unsichtbar - in der Oberflaeche wie in der
 * Datenbank. Alle drei Abfragen haben in den Echtdaten reale Fehler gefunden.
 * <p>
 * <b>Rein lesend, und ausdruecklich keine Waechter.</b> Sie berichten,
 * reparieren nichts und verhindern nichts. Das ist dieselbe Entscheidung wie
 * ueberall in dieser API: Invarianten, die die Oberflaeche verletzen kann,
 * duerfen keine Vorbedingung sein - sonst waeren genau die Datensaetze
 * gesperrt, die Reparatur noetig haben.
 * <p>
 * {@code ok} bezieht sich auf den Aufruf, nicht auf den Zustand der Daten. Eine
 * Pruefung, die Fehler findet, ist ein gelungener Aufruf. Der Zustand steht in
 * {@code sauber}.
 */
@Doc("Jverein v1: Prueft Geldtransit, Splitgruppen und Abrechnungslaeufe")
public class PruefungV1Bean implements AutoRestBean
{

  @Request
  private HttpServletRequest request = null;

  @Doc(value = "Alle drei Pruefungen auf einmal", example = "jverein/v1/pruefung")
  @Path("/jverein/v1/pruefung$")
  public Object alles()
  {
    try
    {
      Parameter p = parameter();
      return Json.zu(Antwort.erfolg()
          .mit("geldtransit", geldtransitBericht(p.ganzzahl("jahr"), p.text("muster")))
          .mit("splits", splitBericht())
          .mit("abrechnungslauf", abrechnungslaufBericht())
          .mit("hinweis", "Rein lesend. Die Befunde beschreiben den Zustand der Daten; "
              + "ok bezieht sich auf den Aufruf."));
    }
    catch (UngueltigerParameter e)
    {
      return Json.zu(Antwort.fehler(Fehlercode.UNGUELTIGE_EINGABE, e.getMessage()));
    }
    catch (Exception e)
    {
      Logger.error("Pruefung fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  @Doc(value = "Geldtransit-Salden je Jahr und Buchungsklasse. Parameter: jahr, "
      + "muster (LIKE auf die Bezeichnung der Buchungsart, Standard %geldtransit%).",
      example = "jverein/v1/pruefung/geldtransit?jahr=2025")
  @Path("/jverein/v1/pruefung/geldtransit$")
  public Object geldtransit()
  {
    try
    {
      Parameter p = parameter();
      return Json.zu(Antwort.erfolg().mit("geldtransit",
          geldtransitBericht(p.ganzzahl("jahr"), p.text("muster"))));
    }
    catch (UngueltigerParameter e)
    {
      return Json.zu(Antwort.fehler(Fehlercode.UNGUELTIGE_EINGABE, e.getMessage()));
    }
    catch (Exception e)
    {
      Logger.error("Geldtransit-Pruefung fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  @Doc(value = "Strukturell defekte Splitgruppen", example = "jverein/v1/pruefung/splits")
  @Path("/jverein/v1/pruefung/splits$")
  public Object splits()
  {
    try
    {
      return Json.zu(Antwort.erfolg().mit("splits", splitBericht()));
    }
    catch (Exception e)
    {
      Logger.error("Split-Pruefung fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  @Doc(value = "Abrechnungslaeufe: Gegenbuchung gegen die Summe der Einzelbuchungen",
      example = "jverein/v1/pruefung/abrechnungslauf")
  @Path("/jverein/v1/pruefung/abrechnungslauf$")
  public Object abrechnungslauf()
  {
    try
    {
      return Json.zu(Antwort.erfolg().mit("abrechnungslauf", abrechnungslaufBericht()));
    }
    catch (Exception e)
    {
      Logger.error("Abrechnungslauf-Pruefung fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  // ------------------------------------------------------------------

  private Parameter parameter()
  {
    return new Parameter(request == null ? null : request::getParameter);
  }

  private Map<String, Object> geldtransitBericht(Integer jahr, String muster)
      throws Exception
  {
    List<Map<String, Object>> arten = Db
        .liste(PruefAbfrage.geldtransitBuchungsarten(muster));
    Map<String, Object> bericht = new LinkedHashMap<>();
    bericht.put("muster",
        muster == null || muster.isBlank() ? PruefAbfrage.GELDTRANSIT_MUSTER : muster);
    bericht.put("buchungsarten", arten);

    if (arten.isEmpty())
    {
      bericht.put("sauber", null);
      bericht.put("befunde", List.of("Keine Buchungsart trifft das Muster. Ohne "
          + "Buchungsart laesst sich der Geldtransit nicht pruefen - Muster ueber den "
          + "Parameter 'muster' anpassen."));
      return bericht;
    }

    List<Map<String, Object>> zeilen = Db
        .liste(PruefAbfrage.geldtransitSalden(jahr, muster));
    Map<Integer, List<BigDecimal>> jeJahr = new TreeMap<>();
    List<Map<String, Object>> klassen = new ArrayList<>();
    List<String> befunde = new ArrayList<>();

    for (Map<String, Object> z : zeilen)
    {
      Integer j = z.get("jahr") == null ? null : ((Number) z.get("jahr")).intValue();
      BigDecimal saldo = betrag(z.get("saldo"));
      Map<String, Object> k = new LinkedHashMap<>(z);
      k.put("saldo", saldo);
      k.put("ausgeglichen", saldo.signum() == 0);
      klassen.add(k);
      jeJahr.computeIfAbsent(j, x -> new ArrayList<>()).add(saldo);

      if (saldo.signum() != 0)
      {
        befunde.add("Geldtransit " + j + ", Buchungsklasse "
            + bezeichnung(z, "buchungsklasse_bezeichnung", "buchungsklasse_id")
            + ": Saldo " + Cent.text(saldo) + " statt 0,00 bei " + z.get("anzahl")
            + " Buchungen.");
      }
    }

    List<Map<String, Object>> jahre = new ArrayList<>();
    for (Map.Entry<Integer, List<BigDecimal>> e : jeJahr.entrySet())
    {
      BigDecimal summe = Cent.summe(e.getValue());
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("jahr", e.getKey());
      m.put("saldo", summe);
      m.put("ausgeglichen", summe.signum() == 0);
      jahre.add(m);
      if (summe.signum() != 0)
      {
        befunde.add("Geldtransit " + e.getKey() + ": Saldo ueber alle Buchungsklassen "
            + Cent.text(summe) + " statt 0,00. Eine Seite einer Umbuchung fehlt.");
      }
    }

    bericht.put("jeJahr", jahre);
    bericht.put("jeJahrUndBuchungsklasse", klassen);
    bericht.put("sauber", befunde.isEmpty());
    bericht.put("befunde", befunde);
    return bericht;
  }

  private Map<String, Object> splitBericht() throws Exception
  {
    Map<Long, List<SplitRegel.Zeile>> gruppen = new LinkedHashMap<>();
    Map<Long, List<Long>> ids = new LinkedHashMap<>();

    for (Map<String, Object> z : Db.liste(PruefAbfrage.splitzeilen()))
    {
      long id = zahl(z.get("id"));
      Long splitId = z.get("splitid") == null ? null : zahl(z.get("splitid"));
      Integer typ = z.get("splittyp") == null ? null
          : Integer.valueOf((int) zahl(z.get("splittyp")));
      // Eine Zeile ohne splitid kann keiner Gruppe zugeordnet werden - sie
      // bildet ihre eigene. Genau das ist der Defekt, den die Regel benennt.
      long schluessel = splitId == null ? id : splitId;
      gruppen.computeIfAbsent(schluessel, x -> new ArrayList<>())
          .add(new SplitRegel.Zeile(id, splitId, typ, betrag(z.get("betrag"))));
      ids.computeIfAbsent(schluessel, x -> new ArrayList<>()).add(id);
    }

    List<Map<String, Object>> defekte = new ArrayList<>();
    for (Map.Entry<Long, List<SplitRegel.Zeile>> e : gruppen.entrySet())
    {
      List<String> befunde = SplitRegel.pruefe(e.getValue());
      if (befunde.isEmpty())
      {
        continue;
      }
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("gruppe", e.getKey());
      m.put("buchungen", ids.get(e.getKey()));
      m.put("befunde", befunde);
      m.put("reparatur", "Vollstaendigen Soll-Zustand an /jverein/v1/buchung/"
          + e.getKey() + "/split schicken.");
      defekte.add(m);
    }

    Map<String, Object> bericht = new LinkedHashMap<>();
    bericht.put("gruppen", gruppen.size());
    bericht.put("defekt", defekte.size());
    bericht.put("sauber", defekte.isEmpty());
    bericht.put("befunde", defekte);
    return bericht;
  }

  private Map<String, Object> abrechnungslaufBericht() throws Exception
  {
    Map<Long, Map<String, Object>> koepfe = new LinkedHashMap<>();
    for (Map<String, Object> k : Db.liste(PruefAbfrage.abrechnungslaeufe()))
    {
      koepfe.put(zahl(k.get("id")), k);
    }

    Map<Long, List<AbrechnungslaufRegel.Zeile>> laeufe = new LinkedHashMap<>();
    for (Map<String, Object> z : Db.liste(PruefAbfrage.abrechnungslaufzeilen()))
    {
      long al = zahl(z.get("abrechnungslauf_id"));
      laeufe.computeIfAbsent(al, x -> new ArrayList<>())
          .add(new AbrechnungslaufRegel.Zeile(zahl(z.get("id")),
              betrag(z.get("betrag")),
              z.get("sollbuchung_id") == null ? null : zahl(z.get("sollbuchung_id"))));
    }

    List<Map<String, Object>> auffaellig = new ArrayList<>();
    int unausgeglichen = 0;
    for (Map.Entry<Long, List<AbrechnungslaufRegel.Zeile>> e : laeufe.entrySet())
    {
      List<String> befunde = AbrechnungslaufRegel.pruefe(e.getKey(), e.getValue());
      String beobachtung = AbrechnungslaufRegel.beobachtung(e.getKey(), e.getValue());
      if (befunde.isEmpty() && beobachtung == null)
      {
        continue;
      }
      if (!befunde.isEmpty())
      {
        unausgeglichen++;
      }
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("abrechnungslauf", e.getKey());
      Map<String, Object> kopf = koepfe.get(e.getKey());
      m.put("datum", kopf == null ? null : kopf.get("datum"));
      m.put("zahlungsgrund", kopf == null ? null : kopf.get("zahlungsgrund"));
      m.put("buchungen", e.getValue().size());
      m.put("ohne_sollbuchung",
          AbrechnungslaufRegel.anzahlOhneSollbuchung(e.getValue()));
      m.put("saldo", AbrechnungslaufRegel.saldo(e.getValue()));
      m.put("befunde", befunde);
      m.put("beobachtung", beobachtung);
      auffaellig.add(m);
    }

    Map<String, Object> bericht = new LinkedHashMap<>();
    bericht.put("laeufe_mit_buchungen", laeufe.size());
    bericht.put("laeufe_gesamt", koepfe.size());
    bericht.put("unausgeglichen", unausgeglichen);
    bericht.put("sauber", unausgeglichen == 0);
    bericht.put("befunde", auffaellig);
    return bericht;
  }

  private static String bezeichnung(Map<String, Object> z, String text, String id)
  {
    Object t = z.get(text);
    return t != null ? String.valueOf(t)
        : (z.get(id) == null ? "ohne" : String.valueOf(z.get(id)));
  }

  private static BigDecimal betrag(Object o)
  {
    return o instanceof Number n ? Cent.of(n.doubleValue()) : BigDecimal.ZERO;
  }

  private static long zahl(Object o)
  {
    return o instanceof Number n ? n.longValue() : 0;
  }
}
