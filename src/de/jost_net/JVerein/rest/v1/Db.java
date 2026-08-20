package de.jost_net.JVerein.rest.v1;

import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.jost_net.JVerein.Einstellungen;
import de.jost_net.JVerein.rest.sql.Abfrage;
import de.jost_net.JVerein.rmi.JVereinDBService;
import de.willuhn.datasource.rmi.ResultSetExtractor;

/**
 * Fuehrt die Abfragen aus {@code rest.sql} aus und macht aus dem ResultSet
 * einfache Maps.
 * <p>
 * Die Umwandlung ist absichtlich stumpf: Spaltenname klein, Wert unveraendert,
 * Datum als ISO-Zeichenkette. Es gibt keine Reflexion ueber Getter und damit
 * auch nicht das N+1-Problem, an dem der alte {@code /jverein/buchung/list}
 * haengt.
 * <p>
 * Zur einen geteilten Connection: JVerein haelt pro JVM genau eine, mit
 * abgeschaltetem Auto-Commit, geteilt zwischen der Oberflaeche und den
 * Jetty-Threads. Lesend ist das unkritisch - deshalb macht diese Klasse nichts
 * anderes.
 */
final class Db
{

  private Db()
  {
  }

  static List<Map<String, Object>> liste(Abfrage a) throws Exception
  {
    JVereinDBService db = (JVereinDBService) Einstellungen.getDBService();
    ResultSetExtractor x = rs -> {
      List<Map<String, Object>> out = new ArrayList<>();
      ResultSetMetaData md = rs.getMetaData();
      while (rs.next())
      {
        Map<String, Object> zeile = new LinkedHashMap<>();
        for (int i = 1; i <= md.getColumnCount(); i++)
        {
          zeile.put(md.getColumnLabel(i).toLowerCase(Locale.ROOT), wert(rs.getObject(i)));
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

  /**
   * Erste Zelle der ersten Zeile als Zahl, sonst 0. Fuer Zaehlabfragen.
   */
  static long zahl(Abfrage a) throws Exception
  {
    List<Map<String, Object>> r = liste(a);
    if (r.isEmpty() || r.get(0).isEmpty())
    {
      return 0;
    }
    Object v = r.get(0).values().iterator().next();
    return v instanceof Number n ? n.longValue() : 0;
  }

  private static Object wert(Object v)
  {
    // Datum als ISO-Zeichenkette; Betraege bleiben Zahl, damit ein Aufrufer
    // nicht erst eine lokalisierte Darstellung zurueckrechnen muss.
    if (v instanceof java.sql.Date d)
    {
      return d.toLocalDate().toString();
    }
    if (v instanceof java.sql.Timestamp t)
    {
      return t.toLocalDateTime().toString();
    }
    return v;
  }
}
