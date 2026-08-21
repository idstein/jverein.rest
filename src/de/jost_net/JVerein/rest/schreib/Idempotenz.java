package de.jost_net.JVerein.rest.schreib;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Merkt sich zu einem {@code clientRef} das Ergebnis eines Schreibvorgangs, um
 * eine Wiederholung nicht ein zweites Mal auszufuehren.
 * <p>
 * Der Fall, um den es geht: die Buchung wird angelegt, die Antwort geht auf dem
 * Rueckweg verloren, der Aufrufer wiederholt. Ohne Merker entsteht die Buchung
 * ein zweites Mal. Fuer einen Automaten ist das kein Randfall, sondern der
 * Normalfall jeder Netzstoerung.
 * <p>
 * Der Schluessel kommt vom Aufrufer und wird nicht aus dem Inhalt gebildet.
 * Inhaltliches Hashing scheidet aus: in den Echtdaten teilen sich 222 Buchungen
 * dieselbe Kombination aus Konto, Datum, Betrag und Zweck. Zwei gleiche
 * Barzahlungen am selben Tag sind zwei Buchungen, keine Wiederholung.
 * <p>
 * Gemerkt werden nur <em>erfolgreiche</em> Vorgaenge. Ein fehlgeschlagener darf
 * wiederholt werden - genau dafuer traegt jeder Fehlercode die Angabe, ob das
 * Aussicht auf Erfolg hat.
 * <p>
 * Nur im Arbeitsspeicher und mit Verfallszeit. Nach einem Neustart ist der
 * Merker leer; eine Wiederholung wuerde dann erneut ausgefuehrt. Das ist
 * bewusst so: der Merker soll ein Netzproblem ueberbruecken, nicht eine
 * Vorgangsverwaltung ersetzen.
 */
public final class Idempotenz
{

  /** Wie lange eine Antwort gemerkt bleibt. */
  public static final long STANDARD_LEBENSDAUER_MS = 24L * 60 * 60 * 1000;

  /** Obergrenze, damit der Merker nicht unbegrenzt waechst. */
  public static final int STANDARD_HOECHSTZAHL = 1000;

  private static final Idempotenz EINE = new Idempotenz(STANDARD_LEBENSDAUER_MS,
      STANDARD_HOECHSTZAHL, System::currentTimeMillis);

  private final long lebensdauer;

  private final LongSupplier uhr;

  private final Map<String, Eintrag> merker;

  public Idempotenz(long lebensdauerMs, int hoechstzahl, LongSupplier uhr)
  {
    this.lebensdauer = lebensdauerMs;
    this.uhr = uhr;
    this.merker = new LinkedHashMap<>(16, 0.75f, true)
    {

      private static final long serialVersionUID = 1L;

      @Override
      protected boolean removeEldestEntry(Map.Entry<String, Eintrag> aeltester)
      {
        return size() > hoechstzahl;
      }
    };
  }

  public static Idempotenz die()
  {
    return EINE;
  }

  /**
   * Frueheres Ergebnis zu diesem Schluessel, oder {@code null}.
   *
   * @param ref
   *          {@code null} oder leer heisst "kein Schluessel angegeben" - dann
   *          wird nichts gemerkt und nichts gefunden.
   */
  public synchronized Map<String, Object> frueheres(String ref)
  {
    if (ref == null || ref.isBlank())
    {
      return null;
    }
    aufraeumen();
    Eintrag e = merker.get(ref);
    return e == null ? null : e.ergebnis;
  }

  public synchronized void merke(String ref, Map<String, Object> ergebnis)
  {
    if (ref == null || ref.isBlank() || ergebnis == null)
    {
      return;
    }
    aufraeumen();
    merker.put(ref, new Eintrag(uhr.getAsLong(), Map.copyOf(ergebnis)));
  }

  public synchronized int groesse()
  {
    aufraeumen();
    return merker.size();
  }

  private void aufraeumen()
  {
    long grenze = uhr.getAsLong() - lebensdauer;
    Iterator<Map.Entry<String, Eintrag>> it = merker.entrySet().iterator();
    while (it.hasNext())
    {
      if (it.next().getValue().zeitpunkt <= grenze)
      {
        it.remove();
      }
    }
  }

  private record Eintrag(long zeitpunkt, Map<String, Object> ergebnis)
  {
  }
}
