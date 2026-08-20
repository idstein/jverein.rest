package de.jost_net.JVerein.rest.regeln;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

/**
 * Ist ein Buchungsdatum durch einen Jahresabschluss gesperrt?
 * <p>
 * Die Regel bildet {@code BuchungImpl.getJahresabschluss()} nach: gesucht wird
 * der Abschluss, dessen Zeitraum das Buchungsdatum <em>enthaelt</em>
 * ({@code von <= datum AND bis >= datum}), beide Grenzen einschliesslich.
 * <p>
 * Sie ist bewusst nicht identisch mit der frueheren Implementierung in
 * {@code BuchungBean.checkBuchungNotAbgeschlossen()}. Die nahm per
 * {@code ORDER BY bis DESC} nur den <em>juengsten</em> Abschluss und sperrte
 * alles mit {@code datum <= bis}. Das weicht in zwei Faellen ab:
 * <ul>
 *   <li>Zeitraeume vor dem aeltesten Abschluss wurden gesperrt, obwohl kein
 *       Abschluss sie abdeckt.</li>
 *   <li>Luecken zwischen zwei Abschluessen wurden gesperrt.</li>
 * </ul>
 * Beides ist strenger als JVerein selbst - die API haette Buchungen
 * abgelehnt, die die Oberflaeche erlaubt.
 */
public final class Abschlusssperre
{

  /**
   * Ein Jahresabschluss, reduziert auf seinen Zeitraum.
   */
  public record Abschluss(long id, LocalDate von, LocalDate bis)
  {
  }

  private Abschlusssperre()
  {
  }

  /**
   * Liefert den Abschluss, der das Datum sperrt - falls es einen gibt.
   */
  public static Optional<Abschluss> sperrenderAbschluss(LocalDate datum,
      Collection<Abschluss> abschluesse)
  {
    if (datum == null || abschluesse == null)
    {
      return Optional.empty();
    }
    return abschluesse.stream()
        .filter(a -> a.von() != null && a.bis() != null)
        .filter(a -> !datum.isBefore(a.von()) && !datum.isAfter(a.bis()))
        .findFirst();
  }

  public static boolean istGesperrt(LocalDate datum, Collection<Abschluss> abschluesse)
  {
    return sperrenderAbschluss(datum, abschluesse).isPresent();
  }

  /**
   * Meldung fuer die API-Antwort, oder null wenn nicht gesperrt.
   */
  public static String meldung(LocalDate datum, Collection<Abschluss> abschluesse)
  {
    return sperrenderAbschluss(datum, abschluesse)
        .map(a -> "Buchungsdatum " + datum + " liegt im Jahresabschluss " + a.id()
            + " (" + a.von() + " bis " + a.bis() + ") und ist gesperrt.")
        .orElse(null);
  }
}
