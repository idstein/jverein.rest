package de.jost_net.JVerein.rest.api;

import java.util.Collection;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Uebersetzt die abhaengigkeitsfreien Antwort-Objekte nach org.json.
 * <p>
 * Diese Klasse ist die einzige Stelle der v1-Schicht, die org.json kennt.
 * {@link Antwort}, {@link Fehlercode} und die Regeln bleiben dadurch ohne
 * Bibliotheksabhaengigkeit und ohne Jameica testbar.
 * <p>
 * Was diese Klasse nicht leisten kann: eine stabile Feldreihenfolge.
 * {@code JSONObject} haelt seine Eintraege in einer HashMap, die Reihenfolge aus
 * {@link Antwort#alsMap()} geht dabei verloren. Fuer JSON ist das zulaessig -
 * ein Aufrufer muss die Felder am Namen erkennen.
 * <p>
 * Wichtig: {@code RestServiceImpl} setzt {@code application/json} nur fuer
 * {@code JSONObject} und {@code JSONArray}. Alles andere wird per
 * {@code toString()} serialisiert - eine zurueckgegebene Map kommt beim Client
 * als {@code {a=1, b=2}} an. Jede Bean-Methode muss deshalb einen dieser beiden
 * Typen liefern.
 */
public final class Json
{

  private Json()
  {
  }

  public static JSONObject zu(Antwort antwort)
  {
    return zu(antwort.alsMap());
  }

  @SuppressWarnings("unchecked")
  public static JSONObject zu(Map<String, Object> map)
  {
    JSONObject o = new JSONObject();
    for (Map.Entry<String, Object> e : map.entrySet())
    {
      Object v = e.getValue();
      if (v == null)
      {
        o.put(e.getKey(), JSONObject.NULL);
      }
      else if (v instanceof Map)
      {
        o.put(e.getKey(), zu((Map<String, Object>) v));
      }
      else if (v instanceof Collection)
      {
        o.put(e.getKey(), liste((Collection<Object>) v));
      }
      else
      {
        o.put(e.getKey(), v);
      }
    }
    return o;
  }

  @SuppressWarnings("unchecked")
  public static JSONArray liste(Collection<Object> werte)
  {
    JSONArray a = new JSONArray();
    for (Object v : werte)
    {
      if (v == null)
      {
        a.put(JSONObject.NULL);
      }
      else if (v instanceof Map)
      {
        a.put(zu((Map<String, Object>) v));
      }
      else
      {
        a.put(v);
      }
    }
    return a;
  }
}
