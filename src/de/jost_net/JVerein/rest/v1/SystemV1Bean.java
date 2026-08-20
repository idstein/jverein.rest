package de.jost_net.JVerein.rest.v1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.jost_net.JVerein.Einstellungen;
import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.sql.Schemapruefung;
import de.jost_net.JVerein.rmi.JVereinDBService;
import de.willuhn.jameica.plugin.Manifest;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;
import de.willuhn.logging.Logger;

/**
 * Auskunft ueber die Umgebung, gegen die ein Aufrufer gerade arbeitet.
 * <p>
 * Fuer einen automatisierten Aufrufer ist das die erste Frage: Welche
 * JVerein-Version, welches Schema, und stimmt das noch mit dem ueberein, wogegen
 * diese API entwickelt wurde? Ohne diese Auskunft bleibt ihm nur, aus einem
 * unerwarteten Ergebnis auf die Ursache zu schliessen.
 */
@Doc("Jverein v1: Auskunft ueber Versionen und Schemazustand")
public class SystemV1Bean implements AutoRestBean
{

  @Doc(value = "Versionen der beteiligten Komponenten und Ergebnis der Schema-Probe",
      example = "jverein/v1/system/info")
  @Path("/jverein/v1/system/info$")
  public Object info()
  {
    try
    {
      Map<String, Object> versionen = new LinkedHashMap<>();
      // ueber den Plugin-Namen aus plugin.xml, nicht ueber den Klassennamen -
      // der Name ist der stabilere Bezug.
      versionen.put("jverein", version("jverein"));
      versionen.put("jverein_rest", version("jverein.rest"));
      versionen.put("jameica", Application.getManifest().getVersion().toString());

      Map<String, Object> db = new LinkedHashMap<>();
      try
      {
        JVereinDBService s = (JVereinDBService) Einstellungen.getDBService();
        db.put("treiber", s.getClass().getSimpleName());
      }
      catch (Exception e)
      {
        db.put("treiber", null);
      }

      return Json.zu(Antwort.erfolg().mit("versionen", versionen).mit("datenbank", db)
          .mit("schema", Schemapruefer.bericht()));
    }
    catch (Exception e)
    {
      Logger.error("Systeminfo fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  @Doc(value = "Prueft das Datenbankschema gegen die Erwartung der v1-Abfragen und "
      + "meldet Abweichungen. Parameter: neu=true erzwingt eine erneute Probe.",
      example = "jverein/v1/system/schema")
  @Path("/jverein/v1/system/schema$")
  public Object schema()
  {
    try
    {
      Map<String, Object> b = Schemapruefer.bericht();
      return Json.zu(Antwort.erfolg().mit("schema", b).mit("erwartet",
          erwartungAlsListe()));
    }
    catch (Exception e)
    {
      Logger.error("Schema-Probe fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  @Doc(value = "Wiederholt die Schema-Probe, statt das gemerkte Ergebnis zu liefern",
      example = "jverein/v1/system/schema/neu")
  @Path("/jverein/v1/system/schema/neu$")
  public Object schemaNeu()
  {
    try
    {
      return Json.zu(Antwort.erfolg().mit("schema", Schemapruefer.neuPruefen()));
    }
    catch (Exception e)
    {
      Logger.error("Schema-Probe fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  /**
   * Legt den Suchindex an.
   * <p>
   * Bewusst ein eigener Aufruf und kein Automatismus beim Start: das ist eine
   * Schemaaenderung an der Datenbank des Vereins. Sie ist harmlos und
   * umkehrbar - der Index liegt im eigenen Namensraum {@code IX_JVREST_} und
   * laesst sich jederzeit loeschen - aber sie ungefragt beim Hochfahren
   * durchzufuehren waere etwas anderes, als sie anzubieten.
   */
  @Doc(value = "Legt den Index fuer die Buchungssuche an (BUCHUNG(DATUM, KONTO)). "
      + "Idempotent, aendert keine Daten.", example = "jverein/v1/system/index/anlegen")
  @Path("/jverein/v1/system/index/anlegen$")
  public Object indexAnlegen()
  {
    try
    {
      JVereinDBService db = (JVereinDBService) Einstellungen.getDBService();
      db.executeUpdate(Schemapruefung.INDEX_SQL, new Object[0]);
      Schemapruefer.neuPruefen();
      return Json.zu(Antwort.erfolg().mit("index", Schemapruefung.INDEX_NAME)
          .mit("sql", Schemapruefung.INDEX_SQL)
          .mit("meldung", "Index vorhanden. Der Aufruf ist wiederholbar, "
              + "IF NOT EXISTS verhindert einen zweiten."));
    }
    catch (Exception e)
    {
      Logger.error("Index konnte nicht angelegt werden", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
  }

  private static String version(String pluginName)
  {
    try
    {
      Manifest m = Application.getPluginLoader().getManifestByName(pluginName);
      return m == null ? null : m.getVersion().toString();
    }
    catch (Exception e)
    {
      return null;
    }
  }

  /** Was die Abfragen an Tabellen und Spalten voraussetzen - der Vertrag. */
  private static List<Map<String, Object>> erwartungAlsListe()
  {
    List<Map<String, Object>> out = new ArrayList<>();
    Schemapruefung.BENOETIGT.forEach((tabelle, spalten) -> {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("tabelle", tabelle);
      List<String> sortiert = new ArrayList<>(spalten);
      sortiert.sort(null);
      m.put("spalten", sortiert);
      out.add(m);
    });
    return out;
  }
}
