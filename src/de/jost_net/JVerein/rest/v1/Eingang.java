package de.jost_net.JVerein.rest.v1;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import de.jost_net.JVerein.rest.api.Parameter;
import de.jost_net.JVerein.rest.api.UngueltigerParameter;
import de.jost_net.JVerein.rest.schreib.BuchungEingabe;
import de.jost_net.JVerein.rest.schreib.SplitPlan.SollTeil;
import de.jost_net.JVerein.rest.schreib.TransferPlan.Angabe;

/**
 * Liest die Eingabe eines schreibenden Aufrufs - aus dem JSON-Koerper, sonst aus
 * den Query-Parametern.
 * <p>
 * Beides, weil die Formen unterschiedlich gut passen: eine einzelne Buchung ist
 * als Parameterliste handlich, eine Splitgruppe braucht einen Koerper - eine
 * Liste laesst sich in Query-Parametern nicht vernuenftig ausdruecken. Beides
 * geht per POST; die Methode prueft {@link de.jost_net.JVerein.rest.api.Methode}.
 * <p>
 * Der Koerper hat Vorrang. Steht ein Feld in beidem, gilt der Koerper; das ist
 * die ausdruecklichere Angabe.
 * <p>
 * Leer und nicht angegeben sind hier verschieden - beim Schreiben heisst leer
 * "dieses Feld leeren". Bei Query-Parametern trennt das der Servlet-Container:
 * {@code ?zweck=} liefert eine leere Zeichenkette, ein fehlendes {@code zweck}
 * liefert {@code null}. Im Koerper trennt es {@code JSONObject.NULL}.
 */
final class Eingang
{

  private final HttpServletRequest request;

  private final JSONObject koerper;

  private final Parameter parameter;

  Eingang(HttpServletRequest request)
  {
    this.request = request;
    this.koerper = leseKoerper();
    Map<String, String> ausKoerper = flach(koerper);
    this.parameter = new Parameter(name -> {
      if (ausKoerper.containsKey(name))
      {
        return ausKoerper.get(name);
      }
      return request == null ? null : request.getParameter(name);
    });
  }

  Parameter parameter()
  {
    return parameter;
  }

  /** HTTP-Methode, oder {@code null} ohne Servlet-Umgebung. */
  String methode()
  {
    return request == null ? null : request.getMethod();
  }

  String pfad()
  {
    return request == null ? null : request.getRequestURI();
  }

  JSONObject koerper()
  {
    return koerper;
  }

  /** Die schreibbaren Felder einer Buchung aus dieser Eingabe. */
  BuchungEingabe buchung() throws UngueltigerParameter
  {
    return buchung(parameter);
  }

  static BuchungEingabe buchung(Parameter p) throws UngueltigerParameter
  {
    return new BuchungEingabe(p.zahl("konto"), p.datum("datum"), p.betrag("betrag"),
        p.roh("zweck"), p.roh("name"), p.zahl("buchungsart"), p.zahl("buchungsklasse"),
        p.zahl("projekt"), p.roh("kommentar"), p.roh("art"), p.ganzzahl("auszugsnummer"),
        p.ganzzahl("blattnummer"), p.jaNein("geprueft"), p.roh("iban"));
  }

  /**
   * Die Splitteile aus {@code teile}. Fehlt der Schluessel ganz, ist das etwas
   * anderes als eine leere Liste: fehlend heisst "nicht angegeben", leer heisst
   * "Gruppe aufloesen". Deshalb {@code null} bei fehlendem Schluessel.
   */
  List<SollTeil> splitteile() throws UngueltigerParameter
  {
    if (koerper == null || !koerper.has("teile"))
    {
      return null;
    }
    JSONArray arr = koerper.optJSONArray("teile");
    if (arr == null)
    {
      throw new UngueltigerParameter("teile muss eine Liste sein.");
    }
    List<SollTeil> teile = new ArrayList<>();
    for (int i = 0; i < arr.length(); i++)
    {
      JSONObject o = arr.optJSONObject(i);
      if (o == null)
      {
        throw new UngueltigerParameter(
            "teile[" + i + "] muss ein Objekt sein, mit betrag und optional id.");
      }
      Parameter p = new Parameter(flach(o)::get);
      Long id = p.zahl("id");
      teile.add(new SollTeil(id, buchung(p)));
    }
    return teile;
  }

  Angabe transfer() throws UngueltigerParameter
  {
    return new Angabe(parameter.zahl("vonKonto"), parameter.zahl("nachKonto"),
        parameter.betrag("betrag"), parameter.datum("datum"), parameter.roh("zweck"),
        parameter.zahl("buchungsart"), parameter.zahl("buchungsklasse"),
        parameter.zahl("projekt"), parameter.roh("kommentar"));
  }

  String clientRef()
  {
    return parameter.text("clientRef");
  }

  boolean dryRun() throws UngueltigerParameter
  {
    return Boolean.TRUE.equals(parameter.jaNein("dryRun"));
  }

  /**
   * Flache Felder eines JSON-Objekts als Zeichenketten. Verschachteltes wird
   * ausgelassen - dafuer gibt es {@link #koerper()}.
   * <p>
   * {@code JSONObject.NULL} wird zu einem fehlenden Eintrag, nicht zu einer
   * leeren Zeichenkette: {@code "zweck": null} heisst "nicht angegeben",
   * {@code "zweck": ""} heisst "leeren".
   */
  private static Map<String, String> flach(JSONObject o)
  {
    Map<String, String> m = new LinkedHashMap<>();
    if (o == null)
    {
      return m;
    }
    for (String k : o.keySet())
    {
      Object v = o.get(k);
      if (v == null || JSONObject.NULL.equals(v) || v instanceof JSONObject
          || v instanceof JSONArray)
      {
        continue;
      }
      m.put(k, String.valueOf(v));
    }
    return m;
  }

  private JSONObject leseKoerper()
  {
    if (request == null)
    {
      return null;
    }
    try
    {
      Object da = request.getAttribute("jverein_rest_koerper");
      if (da instanceof JSONObject j)
      {
        return j;
      }
      try (InputStream is = request.getInputStream())
      {
        byte[] bytes = is.readAllBytes();
        if (bytes.length == 0)
        {
          return null;
        }
        JSONObject j = new JSONObject(new String(bytes, "UTF-8"));
        request.setAttribute("jverein_rest_koerper", j);
        return j;
      }
    }
    catch (Exception e)
    {
      // Kein oder kaputter Koerper - dann gelten die Query-Parameter. Ein
      // Aufrufer, der einen Koerper schicken wollte, merkt es an den fehlenden
      // Pflichtfeldern.
      return null;
    }
  }
}
