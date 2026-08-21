package de.jost_net.JVerein.rest.api;

import java.util.Locale;
import java.util.Set;

/**
 * Entscheidet, ob mit einer HTTP-Methode geschrieben werden darf.
 * <p>
 * {@code RestServiceImpl} wertet die Methode nicht aus - ein {@code GET} auf
 * {@code .../anlegen} legt an. Das ist kein Schoenheitsfehler:
 * <ul>
 *   <li>Ein Vorschau- oder Sicherheitsdienst, der Links abklappert, bucht.</li>
 *   <li>Zwischenspeicher und Gegenstellen duerfen ein {@code GET} von sich aus
 *       wiederholen, weil es als unschaedlich gilt. Aus einer Wiederholung wird
 *       eine zweite Buchung.</li>
 *   <li>Die vollstaendige Angabe steht in der URL und damit in jedem
 *       Zugriffsprotokoll.</li>
 * </ul>
 * Die Plattform bringt den Waechter nicht mit, also bringt ihn die v1-Schicht
 * selbst mit.
 * <p>
 * Geprueft wird gegen die <em>unschaedlichen</em> Methoden, nicht fuer eine Liste
 * erlaubter: die Regel lautet "auf einer unschaedlichen Methode wird nicht
 * geschrieben". Damit bleiben {@code POST}, {@code PUT}, {@code PATCH} und
 * {@code DELETE} gleichermassen brauchbar, ohne dass jemand hier eine Liste
 * pflegen muss.
 * <p>
 * Ein Probelauf ({@code dryRun}) schreibt nichts und ist deshalb per
 * {@code GET} zulaessig - so bleibt das Erkunden der Schnittstelle im Browser
 * moeglich.
 */
public final class Methode
{

  /**
   * Methoden, die laut HTTP nichts veraendern duerfen. Wer eine davon benutzt,
   * darf sich darauf verlassen - und tut es auch, siehe Klassenkommentar.
   */
  public static final Set<String> UNSCHAEDLICH = Set.of("GET", "HEAD", "OPTIONS",
      "TRACE");

  private Methode()
  {
  }

  /**
   * @param methode
   *          {@code null} oder leer heisst "nicht feststellbar". Dann wird
   *          erlaubt: ohne Servlet-Umgebung - etwa in einem Test - soll die
   *          Pruefung nicht alles blockieren.
   */
  public static boolean darfSchreiben(String methode)
  {
    if (methode == null || methode.isBlank())
    {
      return true;
    }
    return !UNSCHAEDLICH.contains(methode.trim().toUpperCase(Locale.ROOT));
  }

  /**
   * Antwort auf einen Schreibversuch mit unschaedlicher Methode. Sie nennt den
   * Ausweg, weil ein Automat sonst nur "abgelehnt" liest und wiederholt.
   */
  public static Antwort abgelehnt(String methode, String pfad)
  {
    return Antwort
        .fehler(Fehlercode.METHODE_NICHT_ERLAUBT,
            methode + " veraendert nichts - das ist die Zusage von " + methode
                + ", und Zwischenspeicher wie Gegenstellen verlassen sich darauf. "
                + "Denselben Aufruf als POST schicken.")
        .mit("methode", methode).mit("pfad", pfad)
        .mit("hinweis", "Zum Ausprobieren ohne zu schreiben: derselbe Aufruf per GET "
            + "mit dryRun=true.");
  }
}
