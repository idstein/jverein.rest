package de.jost_net.JVerein.rest.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.DateTimeException;
import java.util.Map;
import java.util.function.Function;

/**
 * Typisierter Zugriff auf die Query-Parameter einer Anfrage.
 * <p>
 * Die Klasse kennt {@code HttpServletRequest} bewusst nicht, sondern nur eine
 * Nachschlagefunktion. Die Beans reichen {@code request::getParameter} herein,
 * Tests eine Map. Dadurch ist die gesamte Eingabepruefung ohne Servlet-Umgebung
 * pruefbar - und sie ist die Stelle, an der die meisten Aufruferfehler
 * entstehen.
 * <p>
 * Nicht angegeben und leer sind gleichbedeutend: beides ergibt {@code null},
 * also "kein Filter". Ein <em>angegebener, aber unverstaendlicher</em> Wert
 * dagegen ist ein Fehler und wird nie stillschweigend ersetzt. Genau daran
 * scheitern Automaten sonst lautlos: {@code ohneBeleg=vielleicht} als "false"
 * zu lesen liefert eine plausible, aber falsche Antwort.
 */
public final class Parameter
{

  private final Function<String, String> quelle;

  public Parameter(Function<String, String> quelle)
  {
    this.quelle = quelle;
  }

  /** Fuer Tests und Aufrufe ohne Servlet-Umgebung. */
  public static Parameter aus(Map<String, String> werte)
  {
    return new Parameter(werte::get);
  }

  /**
   * Roher Wert, getrimmt. Leer und nicht angegeben ergeben beide {@code null}.
   */
  public String text(String name)
  {
    String v = quelle == null ? null : quelle.apply(name);
    return v == null || v.isBlank() ? null : v.trim();
  }

  /**
   * Wert ohne die Gleichsetzung von leer und nicht angegeben.
   * <p>
   * Beim Suchen ist ein leerer Filter dasselbe wie kein Filter. Beim Schreiben
   * nicht: dort heisst eine leere Zeichenkette "dieses Textfeld leeren", und nur
   * ein fehlender Parameter heisst "unveraendert lassen". Ohne diese
   * Unterscheidung liesse sich ein einmal gesetzter Zweck nie wieder entfernen.
   */
  public String roh(String name)
  {
    return quelle == null ? null : quelle.apply(name);
  }

  public String pflichtText(String name) throws UngueltigerParameter
  {
    String v = text(name);
    if (v == null)
    {
      throw new UngueltigerParameter(name + " ist erforderlich");
    }
    return v;
  }

  /**
   * Datum als {@code yyyy-MM-dd} oder {@code dd.MM.yyyy}. Die zweite Form, weil
   * jede Anzeige in JVerein sie benutzt und ein Aufrufer sie von dort abschreibt.
   */
  public LocalDate datum(String name) throws UngueltigerParameter
  {
    String v = text(name);
    if (v == null)
    {
      return null;
    }
    try
    {
      if (v.length() == 10 && v.charAt(2) == '.' && v.charAt(5) == '.')
      {
        return LocalDate.of(Integer.parseInt(v.substring(6)),
            Integer.parseInt(v.substring(3, 5)), Integer.parseInt(v.substring(0, 2)));
      }
      return LocalDate.parse(v);
    }
    // DateTimeException, nicht nur DateTimeParseException: LocalDate.of wirft
    // bei 32.01.2026 die Oberklasse, und die waere sonst durchgeschlagen.
    catch (DateTimeException | NumberFormatException e)
    {
      throw new UngueltigerParameter(
          name + " muss ein Datum sein (yyyy-MM-dd oder dd.MM.yyyy), war: " + v);
    }
  }

  public Long zahl(String name) throws UngueltigerParameter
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
      throw new UngueltigerParameter(name + " muss eine ganze Zahl sein, war: " + v);
    }
  }

  public Integer ganzzahl(String name) throws UngueltigerParameter
  {
    Long l = zahl(name);
    return l == null ? null : Integer.valueOf(l.intValue());
  }

  /**
   * Betrag in deutscher oder englischer Schreibweise. Beide, weil die
   * Oberflaeche {@code 1.234,56} anzeigt und JSON {@code 1234.56} erwartet.
   * <p>
   * Unterschieden wird am Komma: kommt eines vor, ist es das Dezimaltrennzeichen
   * und der Punkt trennt Tausender. Sonst ist der Punkt das Dezimaltrennzeichen.
   * Damit bleibt genau ein Fall mehrdeutig - {@code 1.234} ohne Komma wird als
   * 1,234 gelesen, nicht als 1234.
   */
  public BigDecimal betrag(String name) throws UngueltigerParameter
  {
    String v = text(name);
    if (v == null)
    {
      return null;
    }
    String roh = v.indexOf(',') >= 0 ? v.replace(".", "").replace(',', '.') : v;
    try
    {
      return new BigDecimal(roh);
    }
    catch (NumberFormatException e)
    {
      throw new UngueltigerParameter(name + " muss ein Betrag sein, war: " + v);
    }
  }

  /**
   * Wahrheitswert. Alles ausser den bekannten Schreibweisen ist ein Fehler -
   * siehe Klassenkommentar.
   */
  public Boolean jaNein(String name) throws UngueltigerParameter
  {
    String v = text(name);
    if (v == null)
    {
      return null;
    }
    switch (v.toLowerCase())
    {
      case "true":
      case "1":
      case "ja":
      case "yes":
        return Boolean.TRUE;
      case "false":
      case "0":
      case "nein":
      case "no":
        return Boolean.FALSE;
      default:
        throw new UngueltigerParameter(
            name + " muss true oder false sein, war: " + v);
    }
  }
}
