package de.jost_net.JVerein.rest.sql;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Baut die SQL-Abfrage fuer die Buchungssuche.
 * <p>
 * Warum SQL und nicht das ORM: {@code createList(Buchung.class)} liefert heute
 * alle 3.930 Buchungen ohne Filter, und {@code JsonUtil} reflektiert
 * anschliessend ueber saemtliche Getter. {@code getJahresabschluss()},
 * {@code getKonto()} und {@code getSteuer()} machen dabei jeweils eine eigene
 * Abfrage <em>pro Zeile</em> - in Summe rund 16.000 Einzelqueries auf der einen
 * geteilten Connection. Hier ist es ein Roundtrip.
 * <p>
 * Die Klasse ist bewusst rein: sie baut SQL und Parameter, fuehrt aber nichts
 * aus. Dadurch ist das erzeugte Statement ohne Jameica pruefbar.
 * <p>
 * Alle Werte gehen als Bind-Parameter, nichts wird in die SQL interpoliert.
 */
public final class BuchungAbfrage
{

  /** Obergrenze, damit ein fehlendes limit nicht die ganze Tabelle zieht. */
  public static final int MAX_LIMIT = 500;

  public static final int STANDARD_LIMIT = 100;

  /**
   * Suchkriterien. Alle Felder optional ausser limit/offset.
   */
  public record Kriterien(LocalDate von, LocalDate bis, Long kontoId,
      Long buchungsartId, Long buchungsklasseId, BigDecimal betrag,
      String zweckEnthaelt, Boolean ohneBeleg, Integer limit, Integer offset)
  {

    public static Kriterien leer()
    {
      return new Kriterien(null, null, null, null, null, null, null, null, null, null);
    }
  }

  private static final String BASIS = """
      SELECT b.id, b.datum, b.betrag, b.zweck, b.name, b.kommentar, b.art,
             b.auszugsnummer, b.blattnummer, b.geprueft, b.splitid, b.splittyp,
             b.konto AS konto_id, k.nummer AS konto_nummer, k.bezeichnung AS konto_bezeichnung,
             b.buchungsart AS buchungsart_id, ba.nummer AS buchungsart_nummer,
             ba.bezeichnung AS buchungsart_bezeichnung, ba.art AS buchungsart_art,
             b.buchungsklasse AS buchungsklasse_id, bk.bezeichnung AS buchungsklasse_bezeichnung,
             b.sollbuchung, b.abrechnungslauf, b.projekt, b.steuer,
             (SELECT ja.id FROM jahresabschluss ja
               WHERE ja.von <= b.datum AND ja.bis >= b.datum
               ORDER BY ja.von DESC LIMIT 1) AS gesperrt_durch,
             (SELECT COUNT(*) FROM buchungdokument d WHERE d.referenz = b.id) AS anzahl_belege
        FROM buchung b
        LEFT JOIN konto k ON k.id = b.konto
        LEFT JOIN buchungsart ba ON ba.id = b.buchungsart
        LEFT JOIN buchungsklasse bk ON bk.id = b.buchungsklasse""";

  private BuchungAbfrage()
  {
  }

  /**
   * Erzeugt die Suchabfrage.
   * <p>
   * Die Jahresabschluss-Spalte bildet {@code BuchungImpl.getJahresabschluss()}
   * nach: Zeitraum-Lookup ueber von/bis, nicht der FK {@code BUCHUNG.ABSCHLUSS}.
   * Der ist in den Echtdaten nur in 8 von 3.930 Zeilen gesetzt und damit
   * unbrauchbar.
   */
  public static Abfrage suche(Kriterien k)
  {
    List<Object> p = new ArrayList<>();
    StringBuilder sql = new StringBuilder(BASIS);
    List<String> wo = new ArrayList<>();

    if (k.von() != null)
    {
      wo.add("b.datum >= ?");
      p.add(java.sql.Date.valueOf(k.von()));
    }
    if (k.bis() != null)
    {
      wo.add("b.datum <= ?");
      p.add(java.sql.Date.valueOf(k.bis()));
    }
    if (k.kontoId() != null)
    {
      wo.add("b.konto = ?");
      p.add(k.kontoId());
    }
    if (k.buchungsartId() != null)
    {
      wo.add("b.buchungsart = ?");
      p.add(k.buchungsartId());
    }
    if (k.buchungsklasseId() != null)
    {
      wo.add("b.buchungsklasse = ?");
      p.add(k.buchungsklasseId());
    }
    if (k.betrag() != null)
    {
      // BETRAG ist DOUBLE; exakter Vergleich waere unzuverlaessig, deshalb
      // Cent-Toleranz statt "= ?"
      wo.add("ABS(b.betrag - ?) < 0.005");
      p.add(k.betrag());
    }
    if (k.zweckEnthaelt() != null && !k.zweckEnthaelt().isBlank())
    {
      wo.add("LOWER(b.zweck) LIKE ?");
      p.add("%" + k.zweckEnthaelt().toLowerCase() + "%");
    }
    if (Boolean.TRUE.equals(k.ohneBeleg()))
    {
      wo.add("NOT EXISTS (SELECT 1 FROM buchungdokument d WHERE d.referenz = b.id)");
    }
    else if (Boolean.FALSE.equals(k.ohneBeleg()))
    {
      wo.add("EXISTS (SELECT 1 FROM buchungdokument d WHERE d.referenz = b.id)");
    }

    if (!wo.isEmpty())
    {
      sql.append("\n WHERE ").append(String.join("\n   AND ", wo));
    }
    sql.append("\n ORDER BY b.datum DESC, b.id DESC");
    sql.append("\n LIMIT ? OFFSET ?");
    p.add(begrenze(k.limit()));
    p.add(k.offset() == null || k.offset() < 0 ? 0 : k.offset());

    return new Abfrage(sql.toString(), List.copyOf(p));
  }

  /**
   * Zaehlabfrage mit denselben Kriterien, ohne LIMIT/OFFSET - fuer die
   * Gesamtzahl neben der Seite.
   */
  public static Abfrage anzahl(Kriterien k)
  {
    Abfrage voll = suche(k);
    String sql = voll.sql();
    int wo = sql.indexOf("\n WHERE ");
    int ord = sql.indexOf("\n ORDER BY ");
    String bedingung = wo >= 0 ? sql.substring(wo, ord) : "";
    List<Object> p = new ArrayList<>(voll.parameter());
    // die letzten beiden Parameter sind limit und offset
    p.remove(p.size() - 1);
    p.remove(p.size() - 1);
    return new Abfrage("SELECT COUNT(*) AS anzahl FROM buchung b" + bedingung,
        List.copyOf(p));
  }

  /**
   * Alle Zeilen einer Splitgruppe: die Hauptbuchung selbst und alles, was auf
   * sie zeigt.
   * <p>
   * {@code id = ? OR splitid = ?} statt nur {@code splitid = ?}, weil eine
   * defekte Hauptbuchung ihre eigene {@code splitid} nicht gesetzt haben kann -
   * genau so liegt der Fall 8516 in den Echtdaten. Wer nur ueber splitid sucht,
   * bekommt die Gruppe ohne ihren Kopf und haelt sie faelschlich fuer leer.
   */
  public static Abfrage splitgruppe(long hauptId)
  {
    return new Abfrage("""
        SELECT b.id, b.splitid, b.splittyp, b.betrag, b.buchungsart, b.konto, b.datum
          FROM buchung b
         WHERE b.id = ? OR b.splitid = ?
         ORDER BY b.splittyp, b.id""", List.of(hauptId, hauptId));
  }

  static int begrenze(Integer limit)
  {
    if (limit == null || limit <= 0)
    {
      return STANDARD_LIMIT;
    }
    return Math.min(limit, MAX_LIMIT);
  }
}
