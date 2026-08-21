package de.jost_net.JVerein.rest.schreib;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Die schreibbaren Felder einer Buchung, so wie ein Aufrufer sie angibt.
 * <p>
 * Bewusst nicht alle Spalten der Tabelle: {@code abschluss},
 * {@code abrechnungslauf}, {@code sollbuchung}, {@code spendenbescheinigung},
 * {@code splitid} und {@code splittyp} gehoeren Vorgaengen, die JVerein selbst
 * fuehrt. Wer sie ueber die API setzen koennte, koennte einen Abrechnungslauf
 * oder eine Splitgruppe von aussen zerlegen, ohne dass irgendetwas fehlschlaegt.
 * Split und Transfer haben deshalb eigene Endpunkte, die das Aggregat als Ganzes
 * behandeln.
 * <p>
 * {@link #pruefe()} bildet die Vorbedingungen aus {@code BuchungImpl.plausi()}
 * nach, um dem Aufrufer einen strukturierten Fehler zu geben statt einer
 * deutschen Ausnahmemeldung. Die Entscheidung faellt trotzdem {@code store()} -
 * diese Pruefung ist eine Vorabauskunft, keine zweite Wahrheit. Was sie hier
 * durchlaesst und {@code store()} ablehnt, kommt als
 * {@code FACHLICH_ABGELEHNT} zurueck.
 */
public record BuchungEingabe(Long kontoId, LocalDate datum, BigDecimal betrag,
    String zweck, String name, Long buchungsartId, Long buchungsklasseId,
    Long projektId, String kommentar, String art, Integer auszugsnummer,
    Integer blattnummer, Boolean geprueft, String iban)
{

  /** Grenzen aus {@code BuchungImpl.plausi()}. */
  public static final int JAHRE_ZUKUNFT = 10;

  public static final int JAHRE_VERGANGENHEIT = 50;

  /**
   * Leere Eingabe - fuer Aenderungen, bei denen der Aufrufer nur einzelne Felder
   * angibt.
   */
  public static BuchungEingabe leer()
  {
    return new BuchungEingabe(null, null, null, null, null, null, null, null, null,
        null, null, null, null, null);
  }

  /**
   * Prueft eine <em>neue</em> Buchung. Befunde, keine Ausnahmen.
   *
   * @param heute
   *          Bezugstag fuer die Datumsgrenzen, hereingereicht statt
   *          {@code LocalDate.now()}, damit die Grenzen pruefbar sind.
   */
  public List<String> pruefe(LocalDate heute)
  {
    List<String> befunde = new ArrayList<>();
    if (kontoId == null)
    {
      befunde.add("konto fehlt.");
    }
    if (datum == null)
    {
      befunde.add("datum fehlt.");
    }
    if (betrag == null)
    {
      befunde.add("betrag fehlt.");
    }
    befunde.addAll(pruefeDatum(heute));
    return List.copyOf(befunde);
  }

  /**
   * Prueft nur die Felder, die angegeben sind - fuer Aenderungen an einer
   * bestehenden Buchung. Ein nicht angegebenes Feld bleibt, wie es ist.
   */
  public List<String> pruefeAenderung(LocalDate heute)
  {
    List<String> befunde = new ArrayList<>(pruefeDatum(heute));
    if (istLeer())
    {
      befunde.add("Kein Feld angegeben - die Aenderung haette keine Wirkung.");
    }
    return List.copyOf(befunde);
  }

  private List<String> pruefeDatum(LocalDate heute)
  {
    if (datum == null || heute == null)
    {
      return List.of();
    }
    if (datum.isAfter(heute.plusYears(JAHRE_ZUKUNFT)))
    {
      return List.of("datum liegt mehr als " + JAHRE_ZUKUNFT
          + " Jahre in der Zukunft: " + datum);
    }
    if (datum.isBefore(heute.minusYears(JAHRE_VERGANGENHEIT)))
    {
      return List.of("datum liegt mehr als " + JAHRE_VERGANGENHEIT
          + " Jahre zurueck: " + datum);
    }
    return List.of();
  }

  public boolean istLeer()
  {
    return kontoId == null && datum == null && betrag == null && zweck == null
        && name == null && buchungsartId == null && buchungsklasseId == null
        && projektId == null && kommentar == null && art == null
        && auszugsnummer == null && blattnummer == null && geprueft == null
        && iban == null;
  }
}
