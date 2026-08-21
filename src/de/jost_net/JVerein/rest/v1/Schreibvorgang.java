package de.jost_net.JVerein.rest.v1;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

import de.jost_net.JVerein.DBTools.DBTransaction;
import de.jost_net.JVerein.rest.api.Antwort;
import de.jost_net.JVerein.rest.api.Fehlercode;
import de.jost_net.JVerein.rest.api.Json;
import de.jost_net.JVerein.rest.schreib.Idempotenz;
import de.jost_net.JVerein.rest.schreib.Schreibsperre;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Klammer um jeden schreibenden Aufruf: Sperre, Transaktion, Wiederholschutz.
 * <p>
 * Die Reihenfolge ist nicht beliebig:
 * <ol>
 *   <li>Wiederholung? Dann die gemerkte Antwort, ohne irgendetwas zu tun.</li>
 *   <li>Schreibsperre holen, sonst {@code SCHREIBZUGRIFF_BELEGT}.</li>
 *   <li>Prueft, ob schon eine fremde Transaktion laeuft.</li>
 *   <li>Transaktion, Arbeit, Commit - oder Rollback.</li>
 *   <li>Erst nach dem Commit merken.</li>
 * </ol>
 * Schritt 5 ist wichtig: wird vor dem Commit gemerkt und der Commit scheitert,
 * bekaeme die Wiederholung eine Erfolgsmeldung fuer etwas, das nie geschrieben
 * wurde.
 * <p>
 * Gemerkt werden nur Erfolge. Ein Fehlschlag darf wiederholt werden - dafuer
 * traegt jeder Fehlercode die Angabe, ob das Aussicht auf Erfolg hat.
 */
final class Schreibvorgang
{

  interface Arbeit
  {
    /** Liefert die Antwort. Wirft, wenn zurueckgerollt werden soll. */
    Antwort tue() throws Exception;
  }

  private Schreibvorgang()
  {
  }

  static Object fuehreAus(String zweck, String clientRef, Arbeit arbeit)
  {
    Map<String, Object> frueher = Idempotenz.die().frueheres(clientRef);
    if (frueher != null)
    {
      Map<String, Object> m = new LinkedHashMap<>(frueher);
      m.put("wiederholung", true);
      m.put("hinweis", "Dieser clientRef wurde bereits ausgefuehrt. Es wurde nichts "
          + "zusaetzlich geschrieben.");
      return Json.zu(m);
    }

    Schreibsperre.Griff griff = null;
    try
    {
      griff = Schreibsperre.die().versuche(zweck, Schreibsperre.STANDARD_WARTEZEIT_MS);
      if (griff == null)
      {
        return Json.zu(Antwort.fehler(Fehlercode.SCHREIBZUGRIFF_BELEGT,
            "Ein anderer Schreibvorgang laeuft gerade (" + Schreibsperre.die().inhaber()
                + "). Spaeter erneut versuchen."));
      }

      if (Boolean.TRUE.equals(fremdeTransaktionLaeuft()))
      {
        return Json.zu(Antwort.fehler(Fehlercode.SCHREIBZUGRIFF_BELEGT,
            "In dieser JVerein-Instanz laeuft bereits eine Datenbanktransaktion, "
                + "vermutlich aus der Oberflaeche. Ein Schreibvorgang jetzt wuerde in "
                + "diese fremde Transaktion geraten. Dialog schliessen und erneut "
                + "versuchen."));
      }

      Antwort antwort;
      try
      {
        DBTransaction.starten();
        antwort = arbeit.tue();
        DBTransaction.commit();
      }
      catch (Exception e)
      {
        DBTransaction.rollback();
        throw e;
      }

      Map<String, Object> ergebnis = antwort.alsMap();
      if (antwort.istOk())
      {
        Idempotenz.die().merke(clientRef, ergebnis);
      }
      return Json.zu(ergebnis);
    }
    catch (ApplicationException e)
    {
      // Die fachliche Ablehnung von JVerein selbst - store() oder delete().
      // Kein Serverfehler und keine Wiederholung.
      return Json.zu(Antwort.fehler(Fehlercode.FACHLICH_ABGELEHNT, e.getMessage()));
    }
    catch (InterruptedException e)
    {
      Thread.currentThread().interrupt();
      return Json.zu(Antwort.fehler(Fehlercode.SCHREIBZUGRIFF_BELEGT,
          "Warten auf den Schreibzugriff wurde unterbrochen."));
    }
    catch (Exception e)
    {
      Logger.error("Schreibvorgang " + zweck + " fehlgeschlagen", e);
      return Json.zu(Antwort.fehler(Fehlercode.INTERNER_FEHLER, e.getMessage()));
    }
    finally
    {
      if (griff != null)
      {
        griff.close();
      }
    }
  }

  /**
   * Laeuft bereits eine Transaktion, die nicht von uns stammt?
   * <p>
   * {@code DBTransaction} haelt ihren Zustand in einem privaten statischen Feld
   * und bietet keine Auskunft darueber. Der Zustand ist hier aber wesentlich:
   * {@code starten()} meldet bei laufender Transaktion nur "laeuft bereits" und
   * kehrt zurueck - der eigene {@code commit()} wuerde dann die fremde,
   * womoeglich halbfertige Transaktion dauerhaft machen. Das ist kein
   * Schoenheitsfehler, sondern in einer Buchhaltung der schlimmste Fall.
   * <p>
   * Deshalb dieser Blick auf das Feld. Er ist lesend, abgesichert und schaedigt
   * nichts, wenn er scheitert.
   *
   * @return {@code null}, wenn es sich nicht feststellen laesst. Nicht
   *         feststellbar ist kein Grund abzulehnen - dann gilt wieder nur die
   *         eigene Sperre, also der Stand ohne diese Pruefung.
   */
  static Boolean fremdeTransaktionLaeuft()
  {
    try
    {
      Field f = DBTransaction.class.getDeclaredField("transactionObjekt");
      f.setAccessible(true);
      return f.get(null) != null;
    }
    catch (Exception | NoClassDefFoundError e)
    {
      Logger.info("jverein.rest: laufende Fremdtransaktion nicht feststellbar: "
          + e.getMessage());
      return null;
    }
  }
}
