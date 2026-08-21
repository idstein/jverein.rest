package de.jost_net.JVerein.rest.schreib;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Erzeugt die beiden Buchungen eines Geldtransits aus einer Angabe.
 * <p>
 * Warum der Aufrufer nicht zwei Buchungen schickt: die beiden Seiten sind im
 * Schema durch <em>nichts</em> verbunden. Es gibt keinen Schluessel, kein
 * Kennzeichen, keine Referenz - nur zwei Zeilen, die sich betragsmaessig
 * aufheben. Wer sie einzeln anlegt und beim zweiten Aufruf abbricht,
 * hinterlaesst eine halbe Umbuchung, die niemand mehr als solche erkennt. Genau
 * das liegt in den Echtdaten: Buchung 6373, eine Seite ohne Gegenstueck, und der
 * Geldtransit-Saldo 2025 steht seither auf -73,00.
 * <p>
 * Deshalb: eine Angabe, zwei Buchungen, ein Schreibvorgang. Die zweite Seite
 * wird abgeleitet, nicht angegeben.
 * <p>
 * Ob die verwendete Buchungsart fachlich ein Geldtransit ist, entscheidet diese
 * Klasse nicht - das haengt an den Stammdaten des Vereins. Sie stellt nur
 * sicher, dass beide Seiten dieselbe benutzen und sich aufheben.
 */
public final class TransferPlan
{

  /**
   * @param betrag
   *          immer positiv gemeint: er verlaesst {@code vonKontoId} und trifft
   *          auf {@code nachKontoId} ein. Ein negativer Betrag waere nur eine
   *          zweite Schreibweise fuer dieselbe Umbuchung und damit eine
   *          Fehlerquelle.
   */
  public record Angabe(Long vonKontoId, Long nachKontoId, BigDecimal betrag,
      LocalDate datum, String zweck, Long buchungsartId, Long buchungsklasseId,
      Long projektId, String kommentar)
  {
  }

  /** Die beiden Seiten in fester Reihenfolge: erst Abgang, dann Zugang. */
  public record Paar(BuchungEingabe abgang, BuchungEingabe zugang)
  {

    public List<BuchungEingabe> beide()
    {
      return List.of(abgang, zugang);
    }
  }

  private TransferPlan()
  {
  }

  public static List<String> pruefe(Angabe a, LocalDate heute)
  {
    List<String> befunde = new ArrayList<>();
    if (a == null)
    {
      return List.of("Keine Angabe uebergeben.");
    }
    if (a.vonKontoId() == null)
    {
      befunde.add("vonKonto fehlt.");
    }
    if (a.nachKontoId() == null)
    {
      befunde.add("nachKonto fehlt.");
    }
    if (a.vonKontoId() != null && a.vonKontoId().equals(a.nachKontoId()))
    {
      befunde.add("vonKonto und nachKonto sind dasselbe Konto ("
          + a.vonKontoId() + ") - das waere keine Umbuchung.");
    }
    if (a.betrag() == null)
    {
      befunde.add("betrag fehlt.");
    }
    else if (a.betrag().signum() <= 0)
    {
      befunde.add("betrag muss groesser als null sein, war: " + a.betrag()
          + ". Die Richtung ergibt sich aus vonKonto und nachKonto, nicht aus dem"
          + " Vorzeichen.");
    }
    if (a.datum() == null)
    {
      befunde.add("datum fehlt.");
    }
    if (a.buchungsartId() == null)
    {
      befunde.add("buchungsart fehlt - beide Seiten brauchen dieselbe.");
    }
    if (befunde.isEmpty())
    {
      befunde.addAll(paar(a).abgang().pruefe(heute));
    }
    return List.copyOf(befunde);
  }

  /**
   * Die beiden Buchungen. Nur aufrufen, wenn {@link #pruefe} nichts gefunden
   * hat - sonst stehen null-Werte darin.
   */
  public static Paar paar(Angabe a)
  {
    BigDecimal ab = a.betrag() == null ? null : a.betrag().negate();
    return new Paar(seite(a, a.vonKontoId(), ab), seite(a, a.nachKontoId(), a.betrag()));
  }

  private static BuchungEingabe seite(Angabe a, Long kontoId, BigDecimal betrag)
  {
    return new BuchungEingabe(kontoId, a.datum(), betrag, a.zweck(), null,
        a.buchungsartId(), a.buchungsklasseId(), a.projektId(), a.kommentar(), null,
        null, null, null, null);
  }
}
