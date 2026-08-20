package de.jost_net.JVerein.rest.sql;

import java.util.ArrayList;
import java.util.List;

/**
 * Abfragen fuer die Stammdaten, die ein Aufrufer kennen muss, bevor er eine
 * Buchung filtern oder anlegen kann: Konten, Buchungsarten, Buchungsklassen,
 * Projekte.
 * <p>
 * Ohne diese Endpunkte bleibt einem automatisierten Aufrufer nur, IDs zu raten
 * oder fest zu verdrahten. Beides geht still schief, sobald der Verein seine
 * Stammdaten aendert - eine hart kodierte Buchungsart-ID zeigt danach auf eine
 * andere Buchungsart, ohne dass irgendetwas fehlschlaegt.
 * <p>
 * Die numerischen Schluessel (Kontoart, Art und Status der Buchungsart) kommen
 * hier absichtlich <em>roh</em> mit. Ihre Bedeutung stammt aus den Enums von
 * JVerein und wird erst in der Bean ergaenzt - eine Kopie der Tabelle an dieser
 * Stelle wuerde beim naechsten neuen Schluessel veralten, ohne es zu merken.
 *
 * @see Abfrage
 */
public final class StammdatenAbfrage
{

  private StammdatenAbfrage()
  {
  }

  /**
   * Konten. {@code nurOffene} blendet aufgeloeste Konten aus - das sind die, bei
   * denen ein Buchen fachlich nicht mehr vorgesehen ist.
   */
  public static Abfrage konten(Boolean nurOffene)
  {
    StringBuilder sql = new StringBuilder("""
        SELECT k.id, k.nummer, k.bezeichnung, k.kontoart, k.eroeffnung, k.aufloesung,
               k.kommentar, k.hibiscusid,
               k.buchungsart AS standard_buchungsart_id,
               ba.bezeichnung AS standard_buchungsart_bezeichnung,
               (SELECT COUNT(*) FROM buchung b WHERE b.konto = k.id) AS anzahl_buchungen
          FROM konto k
          LEFT JOIN buchungsart ba ON ba.id = k.buchungsart""");
    if (Boolean.TRUE.equals(nurOffene))
    {
      sql.append("\n WHERE k.aufloesung IS NULL");
    }
    sql.append("\n ORDER BY k.nummer, k.id");
    return Abfrage.ohneParameter(sql.toString());
  }

  /**
   * Buchungsarten. {@code nurAktive} laesst die auf inaktiv gesetzten weg; deren
   * Schluessel liefert {@code StatusBuchungsart}, nicht diese Klasse.
   *
   * @param inaktivStatus
   *          Schluessel fuer "inaktiv", von der Bean aus dem JVerein-Enum
   *          gereicht statt hier fest verdrahtet.
   */
  public static Abfrage buchungsarten(Boolean nurAktive, int inaktivStatus)
  {
    List<Object> p = new ArrayList<>();
    StringBuilder sql = new StringBuilder("""
        SELECT ba.id, ba.nummer, ba.bezeichnung, ba.art, ba.status, ba.spende,
               ba.abschreibung, ba.steuersatz, ba.suchbegriff,
               ba.buchungsklasse AS buchungsklasse_id,
               bk.nummer AS buchungsklasse_nummer,
               bk.bezeichnung AS buchungsklasse_bezeichnung,
               (SELECT COUNT(*) FROM buchung b WHERE b.buchungsart = ba.id) AS anzahl_buchungen
          FROM buchungsart ba
          LEFT JOIN buchungsklasse bk ON bk.id = ba.buchungsklasse""");
    if (Boolean.TRUE.equals(nurAktive))
    {
      sql.append("\n WHERE ba.status <> ?");
      p.add(inaktivStatus);
    }
    sql.append("\n ORDER BY ba.nummer, ba.id");
    return new Abfrage(sql.toString(), p);
  }

  public static Abfrage buchungsklassen()
  {
    return Abfrage.ohneParameter("""
        SELECT bk.id, bk.nummer, bk.bezeichnung,
               (SELECT COUNT(*) FROM buchungsart ba WHERE ba.buchungsklasse = bk.id) AS anzahl_buchungsarten
          FROM buchungsklasse bk
         ORDER BY bk.nummer, bk.id""");
  }

  public static Abfrage projekte()
  {
    return Abfrage.ohneParameter("""
        SELECT p.id, p.bezeichnung, p.startdatum, p.endedatum,
               (SELECT COUNT(*) FROM buchung b WHERE b.projekt = p.id) AS anzahl_buchungen
          FROM projekt p
         ORDER BY p.startdatum DESC, p.id""");
  }
}
