package de.jost_net.JVerein.rest.sql;

import java.util.ArrayList;
import java.util.List;

/**
 * Abfragen fuer die Pruef-Endpunkte.
 * <p>
 * Sie holen die Rohdaten; bewertet wird in den Regeln unter {@code rest.regeln}.
 * Diese Trennung ist der Grund, warum die Bewertung ohne Datenbank pruefbar ist.
 * <p>
 * Alle drei Abfragen haben in den Echtdaten Fehler gefunden, die ueber die
 * Oberflaeche nicht sichtbar waren: einen Geldtransit ohne Gegenstueck, eine
 * Splitgruppe ohne Gegenbuchung und mehrere Abrechnungslaeufe, deren
 * Gegenbuchung nicht zur Summe der Einzelbuchungen passt.
 * <p>
 * Rein lesend. Die Endpunkte sind ausdruecklich keine Waechter: sie berichten,
 * sie reparieren nicht und sie verhindern nichts.
 */
public final class PruefAbfrage
{

  /**
   * Standardmuster fuer die Buchungsart des Geldtransits.
   * <p>
   * Ueber den Namen und nicht ueber eine ID, weil die ID je Verein anders ist -
   * hier 14, anderswo nicht. Das Muster ist ueberschreibbar; welche Buchungsart
   * getroffen wurde, steht in der Antwort, damit niemand raten muss.
   */
  public static final String GELDTRANSIT_MUSTER = "%geldtransit%";

  private PruefAbfrage()
  {
  }

  /**
   * Geldtransit-Salden je Jahr und Buchungsklasse.
   * <p>
   * Ein Geldtransit verschiebt Geld zwischen zwei Konten desselben Vereins. Ueber
   * alle Buchungen hinweg muss er sich zu null aufheben - je Jahr und, wenn die
   * Buchungsklassen die Sphaeren trennen, auch je Klasse.
   *
   * @param jahr
   *          {@code null} fuer alle Jahre.
   * @param muster
   *          LIKE-Muster auf die Bezeichnung der Buchungsart, kleingeschrieben.
   */
  public static Abfrage geldtransitSalden(Integer jahr, String muster)
  {
    List<Object> p = new ArrayList<>();
    p.add(muster == null || muster.isBlank() ? GELDTRANSIT_MUSTER : muster);
    StringBuilder sql = new StringBuilder("""
        SELECT YEAR(b.datum) AS jahr,
               b.buchungsklasse AS buchungsklasse_id,
               bk.bezeichnung AS buchungsklasse_bezeichnung,
               COUNT(*) AS anzahl,
               SUM(b.betrag) AS saldo
          FROM buchung b
          JOIN buchungsart ba ON ba.id = b.buchungsart
          LEFT JOIN buchungsklasse bk ON bk.id = b.buchungsklasse
         WHERE LOWER(ba.bezeichnung) LIKE ?""");
    if (jahr != null)
    {
      sql.append("\n   AND YEAR(b.datum) = ?");
      p.add(jahr);
    }
    sql.append("""

         GROUP BY YEAR(b.datum), b.buchungsklasse, bk.bezeichnung
         ORDER BY 1, 2""");
    return new Abfrage(sql.toString(), p);
  }

  /** Welche Buchungsarten das Muster trifft - damit der Befund nachpruefbar ist. */
  public static Abfrage geldtransitBuchungsarten(String muster)
  {
    return new Abfrage("""
        SELECT ba.id, ba.nummer, ba.bezeichnung, ba.art
          FROM buchungsart ba
         WHERE LOWER(ba.bezeichnung) LIKE ?
         ORDER BY ba.nummer""",
        List.of(muster == null || muster.isBlank() ? GELDTRANSIT_MUSTER : muster));
  }

  /**
   * Die einzelnen Geldtransit-Buchungen eines Jahres - zum Nachsehen, sobald ein
   * Saldo nicht null ist.
   */
  public static Abfrage geldtransitBuchungen(Integer jahr, String muster, Integer limit)
  {
    List<Object> p = new ArrayList<>();
    p.add(muster == null || muster.isBlank() ? GELDTRANSIT_MUSTER : muster);
    StringBuilder sql = new StringBuilder("""
        SELECT b.id, b.datum, b.betrag, b.zweck, b.konto AS konto_id,
               k.nummer AS konto_nummer, k.bezeichnung AS konto_bezeichnung,
               b.buchungsklasse AS buchungsklasse_id
          FROM buchung b
          JOIN buchungsart ba ON ba.id = b.buchungsart
          LEFT JOIN konto k ON k.id = b.konto
         WHERE LOWER(ba.bezeichnung) LIKE ?""");
    if (jahr != null)
    {
      sql.append("\n   AND YEAR(b.datum) = ?");
      p.add(jahr);
    }
    sql.append("\n ORDER BY b.datum, b.id\n LIMIT ?");
    p.add(BuchungAbfrage.begrenze(limit));
    return new Abfrage(sql.toString(), p);
  }

  /**
   * Alle Zeilen, die zu irgendeiner Splitgruppe gehoeren.
   * <p>
   * {@code splitid IS NOT NULL OR splittyp IS NOT NULL}: eine Zeile mit
   * {@code splittyp}, aber ohne {@code splitid} ist selbst schon der Defekt, den
   * die Pruefung finden soll. Wer nur nach {@code splitid} sucht, uebersieht ihn.
   */
  public static Abfrage splitzeilen()
  {
    return Abfrage.ohneParameter("""
        SELECT b.id, b.splitid, b.splittyp, b.betrag, b.datum, b.zweck,
               b.konto AS konto_id, b.buchungsart AS buchungsart_id
          FROM buchung b
         WHERE b.splitid IS NOT NULL OR b.splittyp IS NOT NULL
         ORDER BY b.splitid, b.splittyp, b.id""");
  }

  /** Alle Buchungen, die zu einem Abrechnungslauf gehoeren. */
  public static Abfrage abrechnungslaufzeilen()
  {
    return Abfrage.ohneParameter("""
        SELECT b.id, b.abrechnungslauf AS abrechnungslauf_id, b.betrag,
               b.sollbuchung AS sollbuchung_id, b.datum
          FROM buchung b
         WHERE b.abrechnungslauf IS NOT NULL
         ORDER BY b.abrechnungslauf, b.id""");
  }

  /** Kopfdaten der Abrechnungslaeufe, fuer lesbare Befunde. */
  public static Abfrage abrechnungslaeufe()
  {
    return Abfrage.ohneParameter("""
        SELECT a.id, a.datum, a.faelligkeit, a.zahlungsgrund, a.abgeschlossen
          FROM abrechnungslauf a
         ORDER BY a.id""");
  }
}
