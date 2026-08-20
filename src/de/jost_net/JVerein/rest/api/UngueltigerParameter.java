package de.jost_net.JVerein.rest.api;

/**
 * Ein Aufrufer hat einen Parameter falsch angegeben.
 * <p>
 * Diese Ausnahme trennt den Fehler des Aufrufers vom Fehler des Servers. Sie
 * verlaesst die Bean nie: dort wird sie zu
 * {@link Fehlercode#UNGUELTIGE_EINGABE} und damit zu einer Antwort, die
 * ausdruecklich <em>nicht</em> zur Wiederholung einlaedt. Ein Serverfehler
 * dagegen ist wiederholbar. Fuer einen automatisierten Aufrufer ist das der
 * entscheidende Unterschied - ohne ihn wiederholt er auch das, was nie
 * funktionieren wird.
 */
public class UngueltigerParameter extends Exception
{

  private static final long serialVersionUID = 1L;

  public UngueltigerParameter(String meldung)
  {
    super(meldung);
  }
}
