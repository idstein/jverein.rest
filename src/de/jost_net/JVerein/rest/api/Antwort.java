package de.jost_net.JVerein.rest.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Einheitlicher Antwort-Envelope der v1-API.
 * <p>
 * Bewusst ohne Abhaengigkeit auf org.json: diese Klasse soll ohne Jameica und
 * ohne die Plugin-Jars testbar sein. Die Umwandlung nach JSON macht die Bean.
 * <p>
 * Der Bestand kennt heute vier verschiedene Antwortformen in fuenf Beans
 * ({@code {"error":…}}, {@code {"ok":true,…}}, {@code {"status":"success"}},
 * {@code {"status":"skipped"}}). Fuer einen automatisierten Aufrufer sind das
 * vier Fallunterscheidungen, die er raten muss. v1 hat genau eine.
 */
public final class Antwort
{

  private final boolean ok;

  private final Fehlercode code;

  private final String meldung;

  private final Map<String, Object> daten = new LinkedHashMap<>();

  private final List<String> befunde = new ArrayList<>();

  private Antwort(boolean ok, Fehlercode code, String meldung)
  {
    this.ok = ok;
    this.code = code;
    this.meldung = meldung;
  }

  public static Antwort erfolg()
  {
    return new Antwort(true, null, null);
  }

  public static Antwort fehler(Fehlercode code, String meldung)
  {
    if (code == null)
    {
      throw new IllegalArgumentException("Fehlercode darf nicht null sein.");
    }
    return new Antwort(false, code, meldung);
  }

  /**
   * Fehler aus einer Liste von Regelbefunden, wie sie SplitRegel und
   * TransitRegel liefern. Die Einzelbefunde bleiben erhalten, damit der
   * Aufrufer weiss, welche Bedingung verletzt ist - nicht nur dass eine.
   */
  public static Antwort ausBefunden(Fehlercode code, String meldung,
      Collection<String> befunde)
  {
    Antwort a = fehler(code, meldung);
    if (befunde != null)
    {
      a.befunde.addAll(befunde);
    }
    return a;
  }

  public Antwort mit(String schluessel, Object wert)
  {
    daten.put(schluessel, wert);
    return this;
  }

  public boolean istOk()
  {
    return ok;
  }

  public Fehlercode code()
  {
    return code;
  }

  public String meldung()
  {
    return meldung;
  }

  public List<String> befunde()
  {
    return List.copyOf(befunde);
  }

  public Map<String, Object> daten()
  {
    return Map.copyOf(daten);
  }

  /**
   * Flache Abbildung des Envelopes. Die Bean macht daraus ein JSONObject.
   * <p>
   * Die Reihenfolge hier ist stabil (LinkedHashMap). <em>Auf der Leitung ist sie
   * es nicht:</em> {@code org.json.JSONObject} haelt seine Eintraege in einer
   * HashMap und gibt sie in beliebiger Folge aus. Ein Aufrufer muss die Felder
   * also am Namen erkennen, nicht an der Position - und ein Golden-File-Test auf
   * die JSON-Zeichenkette waere unzuverlaessig.
   */
  public Map<String, Object> alsMap()
  {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("ok", ok);
    if (!ok)
    {
      m.put("code", code.name());
      m.put("wiederholbar", code.istWiederholbar());
      if (meldung != null)
      {
        m.put("meldung", meldung);
      }
      if (!befunde.isEmpty())
      {
        m.put("befunde", List.copyOf(befunde));
      }
    }
    m.putAll(daten);
    return m;
  }
}
