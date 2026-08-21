package de.jost_net.JVerein.rest.sql;

import java.util.List;

/**
 * Abfragen fuer Jahresabschluss, Wirtschaftsplan und Anlagen.
 * <p>
 * <b>Anlagen sind keine eigene Tabelle.</b> Eine Anlage ist ein Konto mit
 * gesetzten Afa-Feldern; unterschieden wird ueber {@code KONTO.KONTOART}. Der
 * Schluessel dafuer wird hereingereicht und nicht hier verdrahtet: er stammt aus
 * {@code Kontoart.ANLAGE.getKey()}, und die Schluessel des Enums sind nicht an
 * die Reihenfolge gebunden. Eine hart kodierte 2 liefert bei einer Umnummerierung
 * still das falsche Konto.
 */
public final class StrukturAbfrage
{

  private StrukturAbfrage()
  {
  }

  /**
   * Jahresabschluesse mit der Zahl der Buchungen in ihrem Zeitraum.
   * <p>
   * Ueber den Zeitraum gezaehlt, nicht ueber {@code BUCHUNG.ABSCHLUSS}: dieser
   * Fremdschluessel ist in den Echtdaten in 8 von 3.930 Zeilen gesetzt und damit
   * unbrauchbar. Massgeblich ist, was {@code BuchungImpl.getJahresabschluss()}
   * tut - und das ist der Zeitraumvergleich.
   */
  public static Abfrage jahresabschluesse()
  {
    return Abfrage.ohneParameter("""
        SELECT ja.id, ja.von, ja.bis, ja.datum, ja.name,
               ja.verwendungsrueckstand, ja.zwanghafteweitergabe,
               (SELECT COUNT(*) FROM buchung b
                 WHERE b.datum >= ja.von AND b.datum <= ja.bis) AS anzahl_buchungen
          FROM jahresabschluss ja
         ORDER BY ja.von""");
  }

  public static Abfrage wirtschaftsplaene()
  {
    return Abfrage.ohneParameter("""
        SELECT w.id, w.bezeichnung, w.datum_von, w.datum_bis, w.projekt AS projekt_id,
               (SELECT COUNT(*) FROM wirtschaftsplanitem wi
                 WHERE wi.wirtschaftsplan = w.id) AS anzahl_posten
          FROM wirtschaftsplan w
         ORDER BY w.datum_von, w.id""");
  }

  /**
   * Posten eines Wirtschaftsplans, mit aufgeloester Buchungsart und -klasse.
   *
   * @param wirtschaftsplanId
   *          {@code null} fuer alle Plaene.
   */
  public static Abfrage wirtschaftsplanposten(Long wirtschaftsplanId)
  {
    String basis = """
        SELECT wi.id, wi.wirtschaftsplan AS wirtschaftsplan_id, wi.posten, wi.soll,
               wi.art, wi.buchungsart AS buchungsart_id,
               ba.nummer AS buchungsart_nummer, ba.bezeichnung AS buchungsart_bezeichnung,
               wi.buchungsklasse AS buchungsklasse_id,
               bk.bezeichnung AS buchungsklasse_bezeichnung
          FROM wirtschaftsplanitem wi
          LEFT JOIN buchungsart ba ON ba.id = wi.buchungsart
          LEFT JOIN buchungsklasse bk ON bk.id = wi.buchungsklasse""";
    if (wirtschaftsplanId == null)
    {
      return Abfrage.ohneParameter(basis + "\n ORDER BY wi.wirtschaftsplan, wi.id");
    }
    return new Abfrage(basis + "\n WHERE wi.wirtschaftsplan = ?\n ORDER BY wi.id",
        List.of(wirtschaftsplanId));
  }

  /**
   * Anlagenverzeichnis.
   *
   * @param kontoartAnlage
   *          Schluessel aus {@code Kontoart.ANLAGE}, hereingereicht statt
   *          verdrahtet - siehe Klassenkommentar.
   */
  public static Abfrage anlagen(int kontoartAnlage)
  {
    return new Abfrage("""
        SELECT k.id, k.nummer, k.bezeichnung, k.kontoart, k.eroeffnung, k.aufloesung,
               k.kommentar, k.anlagenart, k.anlagenklasse, k.afaart, k.nutzungsdauer,
               k.betrag, k.anschaffung, k.afastart, k.afadauer, k.afarestwert,
               k.afamode, k.zweck,
               (SELECT COUNT(*) FROM buchung b WHERE b.konto = k.id) AS anzahl_buchungen,
               (SELECT SUM(b.betrag) FROM buchung b WHERE b.konto = k.id) AS summe_buchungen
          FROM konto k
         WHERE k.kontoart = ?
         ORDER BY k.nummer, k.id""", List.of(kontoartAnlage));
  }
}
