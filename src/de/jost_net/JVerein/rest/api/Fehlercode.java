package de.jost_net.JVerein.rest.api;

/**
 * Stabile Fehlerkennungen fuer die v1-API.
 * <p>
 * Warum ueberhaupt eigene Codes: {@code RestServiceImpl} hat genau einen
 * Fehlerpfad, {@code sendError(500, msg)}. Damit sind "nicht gefunden",
 * "fachlich ungueltig" und "Serverfehler" fuer einen Aufrufer ununterscheidbar.
 * Ein Agent kann daraus nicht ableiten, ob ein Wiederholversuch sinnvoll ist.
 * <p>
 * Die v1-Endpunkte werfen deshalb nicht, sondern antworten mit HTTP 200 und
 * einem Envelope, der diesen Code traegt. Das ist keine Stilfrage, sondern die
 * einzige Moeglichkeit auf dieser Plattform.
 * <p>
 * Die Namen sind Teil des API-Vertrags und duerfen sich nicht aendern.
 */
public enum Fehlercode
{

  /** Angeforderte Ressource existiert nicht. Wiederholung sinnlos. */
  NICHT_GEFUNDEN(false),

  /** Eingabe ist syntaktisch oder fachlich unbrauchbar. Wiederholung sinnlos. */
  UNGUELTIGE_EINGABE(false),

  /** Pflichtfeld fehlt. Wiederholung sinnlos. */
  PFLICHTFELD_FEHLT(false),

  /** Buchungsdatum liegt in einem Jahresabschluss. Mit force ueberschreibbar. */
  ABSCHLUSS_GESPERRT(false),

  /** Aggregat-Invariante verletzt, z.B. Summe der Splitteile. Wiederholung sinnlos. */
  INVARIANTE_VERLETZT(false),

  /** JVerein hat die Operation abgelehnt (plausi/insertCheck). Wiederholung sinnlos. */
  FACHLICH_ABGELEHNT(false),

  /**
   * Schreibversuch mit einer Methode, die laut HTTP nichts veraendern darf.
   * Wiederholung sinnlos - erst die Methode aendern, siehe {@link Methode}.
   */
  METHODE_NICHT_ERLAUBT(false),

  /** Ein anderer Schreibvorgang laeuft. Wiederholung nach kurzer Wartezeit sinnvoll. */
  SCHREIBZUGRIFF_BELEGT(true),

  /** Unerwarteter Fehler. Wiederholung kann sinnvoll sein. */
  INTERNER_FEHLER(true);

  private final boolean wiederholbar;

  Fehlercode(boolean wiederholbar)
  {
    this.wiederholbar = wiederholbar;
  }

  /**
   * Ob ein erneuter Versuch Aussicht auf Erfolg hat.
   * <p>
   * Der Wert wird mit ausgeliefert, damit ein automatisierter Aufrufer nicht
   * raten muss. Ohne diese Angabe ist die Alternative, bei jedem Fehler zu
   * wiederholen - und genau das erzeugt Doppelbuchungen.
   */
  public boolean istWiederholbar()
  {
    return wiederholbar;
  }
}
