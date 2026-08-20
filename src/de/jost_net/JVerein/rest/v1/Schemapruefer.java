package de.jost_net.JVerein.rest.v1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.jost_net.JVerein.rest.sql.Schemapruefung;
import de.willuhn.logging.Logger;

/**
 * Fuehrt die Schema-Probe aus und merkt sich das Ergebnis.
 * <p>
 * Die Probe laeuft einmal - beim Systemstart, wenn Jameica im Serverbetrieb
 * laeuft und die entsprechende Nachricht schickt, sonst spaetestens beim ersten
 * Zugriff auf die v1-API. Sie kostet zwei Abfragen und ist der einzige billige
 * Melder fuer einen stillen Schemabruch. Ohne sie faellt eine umbenannte Spalte
 * erst auf, wenn ein Aufrufer mit einem falschen Ergebnis weiterarbeitet.
 * <p>
 * Die Probe schlaegt nie fehl im Sinne von "API aus". Sie sammelt Befunde. Ein
 * unerwartetes Schema ist ein Grund nachzusehen, kein Grund, dem Verein die
 * Schnittstelle abzuschalten.
 */
final class Schemapruefer
{

  private static volatile Map<String, Object> bericht = null;

  private Schemapruefer()
  {
  }

  /**
   * Bericht der Probe. Beim ersten Aufruf wird sie ausgefuehrt, danach kommt das
   * gemerkte Ergebnis - ein Schema aendert sich im laufenden Betrieb nicht.
   */
  static Map<String, Object> bericht()
  {
    Map<String, Object> b = bericht;
    if (b == null)
    {
      synchronized (Schemapruefer.class)
      {
        if (bericht == null)
        {
          bericht = erhebe();
        }
        b = bericht;
      }
    }
    return b;
  }

  /** Verwirft das gemerkte Ergebnis; die naechste Abfrage prueft neu. */
  static Map<String, Object> neuPruefen()
  {
    synchronized (Schemapruefer.class)
    {
      bericht = null;
    }
    return bericht();
  }

  /**
   * Beim Systemstart aufgerufen. Protokolliert die Befunde, damit sie im Log
   * stehen, bevor der erste Aufrufer auf ein falsches Ergebnis stoesst.
   */
  static void beimStart()
  {
    try
    {
      Map<String, Object> b = bericht();
      @SuppressWarnings("unchecked")
      List<String> befunde = (List<String>) b.get("befunde");
      if (befunde == null || befunde.isEmpty())
      {
        Logger.info("jverein.rest: Schema geprueft, Version " + b.get("version")
            + " - keine Befunde");
        return;
      }
      Logger.warn("jverein.rest: Schema weicht ab, die v1-API kann falsche "
          + "Ergebnisse liefern:");
      befunde.forEach(f -> Logger.warn("jverein.rest:   " + f));
    }
    catch (Exception e)
    {
      // Ein Fehler in der Probe darf den Start nicht stoeren.
      Logger.error("jverein.rest: Schema-Probe fehlgeschlagen", e);
    }
  }

  private static Map<String, Object> erhebe()
  {
    Map<String, Object> b = new LinkedHashMap<>();
    Integer version = null;
    Map<String, Set<String>> spalten = new LinkedHashMap<>();
    List<String> befunde = new ArrayList<>();

    try
    {
      version = (int) Db.zahl(Schemapruefung.versionAbfrage());
    }
    catch (Exception e)
    {
      Logger.error("Schemaversion nicht lesbar", e);
    }

    try
    {
      for (Map<String, Object> zeile : Db.liste(Schemapruefung.spaltenAbfrage()))
      {
        Object t = zeile.get("tabelle");
        Object s = zeile.get("spalte");
        if (t != null && s != null)
        {
          spalten.computeIfAbsent(String.valueOf(t), x -> new LinkedHashSet<>())
              .add(String.valueOf(s));
        }
      }
    }
    catch (Exception e)
    {
      Logger.error("Spalten nicht lesbar", e);
      befunde.add("Das Spaltenverzeichnis (INFORMATION_SCHEMA.COLUMNS) ist nicht "
          + "lesbar - die Schema-Probe konnte nicht durchgefuehrt werden: "
          + e.getMessage());
    }

    if (!spalten.isEmpty())
    {
      befunde.addAll(Schemapruefung.pruefe(version, spalten));
    }

    b.put("version", version);
    b.put("version_geprueft", Schemapruefung.VERSION_GEPRUEFT);
    b.put("index", indexZustand());
    b.put("befunde", List.copyOf(befunde));
    b.put("ok", befunde.isEmpty());
    return Map.copyOf(b);
  }

  /**
   * Zustand des Suchindex. {@code null} heisst "nicht feststellbar" - die
   * Abfrage auf {@code INFORMATION_SCHEMA.INDEXES} ist H2-eigen, und JVerein
   * laeuft auch auf MySQL. Nicht feststellbar ist kein Befund.
   */
  private static Map<String, Object> indexZustand()
  {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("name", Schemapruefung.INDEX_NAME);
    Boolean vorhanden = null;
    try
    {
      vorhanden = Db.zahl(new de.jost_net.JVerein.rest.sql.Abfrage(
          "SELECT COUNT(*) FROM INFORMATION_SCHEMA.INDEXES WHERE UPPER(INDEX_NAME) = ?",
          List.of(Schemapruefung.INDEX_NAME))) > 0;
    }
    catch (Exception e)
    {
      Logger.info("Indexzustand nicht feststellbar: " + e.getMessage());
    }
    m.put("vorhanden", vorhanden);
    m.put("hinweis", "JVerein legt auf BUCHUNG.DATUM keinen Index an, obwohl die "
        + "Buchungssuche danach filtert und sortiert. Anlegen ueber "
        + "/jverein/v1/system/index/anlegen - bewusst kein Automatismus, weil es "
        + "eine Schemaaenderung an der Datenbank des Vereins ist.");
    return m;
  }
}
