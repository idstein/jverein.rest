package de.jost_net.JVerein.rest.sql;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Prueft, ob das vorgefundene Datenbankschema noch das ist, gegen das die
 * Abfragen dieses Pakets geschrieben wurden.
 * <p>
 * Der Grund: die Abfragen bestehen aus Zeichenketten. Benennt JVerein eine
 * Spalte um, faellt das nicht beim Uebersetzen auf, sondern erst im Betrieb -
 * und je nach Stelle nicht als Fehler, sondern als stillschweigend falsches
 * Ergebnis. Genau das ist schon passiert: {@code Update0499} hat
 * {@code mitgliedskonto} zu {@code sollbuchung} umbenannt.
 * <p>
 * Der Vertrag ist deshalb die <em>Spaltenliste</em>, nicht die Versionsnummer.
 * Eine Untergrenze fuer {@code VERSION} waere geraten - welche Nummer zu welcher
 * JVerein-Version gehoert, steht nirgends zugesichert. Die Spalten dagegen sind
 * genau das, was die Abfragen wirklich brauchen. Die Version kommt als Hinweis
 * mit: liegt sie ueber {@link #VERSION_GEPRUEFT}, ist das kein Fehler, aber ein
 * Anlass nachzusehen.
 * <p>
 * Reine Klasse: sie fragt nichts ab, sondern bewertet, was ihr gereicht wird.
 */
public final class Schemapruefung
{

  /**
   * Schemaversion, gegen die die Abfragen entwickelt und geprueft wurden
   * (JVerein 4.2.1, Tabelle {@code VERSION}).
   */
  public static final int VERSION_GEPRUEFT = 507;

  /**
   * Index fuer die Buchungssuche. JVerein legt auf {@code BUCHUNG.DATUM} keinen
   * an, obwohl die Suche danach filtert und sortiert. Eigener Namensraum
   * {@code IX_JVREST_}, damit er nie mit einem Index von JVerein kollidiert.
   */
  public static final String INDEX_NAME = "IX_JVREST_BUCHUNG_DATUM_KONTO";

  public static final String INDEX_SQL = "CREATE INDEX IF NOT EXISTS " + INDEX_NAME
      + " ON BUCHUNG(DATUM, KONTO)";

  /**
   * Tabelle zu benoetigten Spalten - abgeleitet aus dem, was
   * {@link BuchungAbfrage} und {@link StammdatenAbfrage} tatsaechlich anfassen.
   * Wer dort eine Spalte ergaenzt, gehoert hier ergaenzt; der Test
   * {@code SchemapruefungTest} haelt beides zusammen.
   */
  public static final Map<String, Set<String>> BENOETIGT = benoetigt();

  private Schemapruefung()
  {
  }

  /** Schemaversion aus der Tabelle, die JVerein selbst dafuer fuehrt. */
  public static Abfrage versionAbfrage()
  {
    return Abfrage.ohneParameter("SELECT VERSION FROM VERSION");
  }

  /**
   * Vorhandene Spalten der benoetigten Tabellen.
   * <p>
   * Ueber {@code INFORMATION_SCHEMA} statt ueber {@code DatabaseMetaData}, weil
   * der Ausfuehrungsweg von JVerein nur ein {@code ResultSet} durchreicht.
   * {@code UPPER(TABLE_NAME)}, weil H2 die Namen gross fuehrt und MySQL klein -
   * JVerein unterstuetzt beide.
   */
  public static Abfrage spaltenAbfrage()
  {
    List<Object> p = new ArrayList<>(BENOETIGT.keySet());
    String platzhalter = String.join(", ", java.util.Collections.nCopies(p.size(), "?"));
    return new Abfrage("SELECT UPPER(TABLE_NAME) AS tabelle, UPPER(COLUMN_NAME) AS spalte"
        + " FROM INFORMATION_SCHEMA.COLUMNS WHERE UPPER(TABLE_NAME) IN (" + platzhalter
        + ")", p);
  }

  private static Map<String, Set<String>> benoetigt()
  {
    Map<String, Set<String>> m = new LinkedHashMap<>();
    m.put("BUCHUNG", spalten("ID", "DATUM", "BETRAG", "ZWECK", "NAME", "KOMMENTAR",
        "ART", "AUSZUGSNUMMER", "BLATTNUMMER", "GEPRUEFT", "SPLITID", "SPLITTYP",
        "KONTO", "BUCHUNGSART", "BUCHUNGSKLASSE", "SOLLBUCHUNG", "ABRECHNUNGSLAUF",
        "PROJEKT", "STEUER"));
    m.put("BUCHUNGDOKUMENT", spalten("REFERENZ"));
    m.put("JAHRESABSCHLUSS", spalten("ID", "VON", "BIS", "DATUM", "NAME",
        "VERWENDUNGSRUECKSTAND", "ZWANGHAFTEWEITERGABE"));
    m.put("ABRECHNUNGSLAUF",
        spalten("ID", "DATUM", "FAELLIGKEIT", "ZAHLUNGSGRUND", "ABGESCHLOSSEN"));
    m.put("WIRTSCHAFTSPLAN",
        spalten("ID", "BEZEICHNUNG", "DATUM_VON", "DATUM_BIS", "PROJEKT"));
    m.put("WIRTSCHAFTSPLANITEM", spalten("ID", "WIRTSCHAFTSPLAN", "BUCHUNGSART",
        "BUCHUNGSKLASSE", "POSTEN", "SOLL", "ART"));
    m.put("KONTO", spalten("ID", "NUMMER", "BEZEICHNUNG", "KONTOART", "EROEFFNUNG",
        "AUFLOESUNG", "KOMMENTAR", "HIBISCUSID", "BUCHUNGSART",
        // Afa-Felder: eine Anlage ist ein Konto, keine eigene Tabelle
        "ANLAGENART", "ANLAGENKLASSE", "AFAART", "NUTZUNGSDAUER", "BETRAG",
        "ANSCHAFFUNG", "AFASTART", "AFADAUER", "AFARESTWERT", "AFAMODE", "ZWECK"));
    m.put("BUCHUNGSART", spalten("ID", "NUMMER", "BEZEICHNUNG", "ART", "STATUS",
        "SPENDE", "ABSCHREIBUNG", "STEUERSATZ", "SUCHBEGRIFF", "BUCHUNGSKLASSE"));
    m.put("BUCHUNGSKLASSE", spalten("ID", "NUMMER", "BEZEICHNUNG"));
    m.put("PROJEKT", spalten("ID", "BEZEICHNUNG", "STARTDATUM", "ENDEDATUM"));
    m.put("VERSION", spalten("VERSION"));
    return Map.copyOf(m);
  }

  private static Set<String> spalten(String... namen)
  {
    return Set.copyOf(new LinkedHashSet<>(List.of(namen)));
  }

  /**
   * Bewertet ein vorgefundenes Schema.
   *
   * @param version
   *          Inhalt von {@code VERSION.VERSION}, oder {@code null}, wenn die
   *          Tabelle nicht gelesen werden konnte.
   * @param vorhanden
   *          Tabelle zu vorhandenen Spalten, Namen in Grossschreibung.
   * @return Befunde in lesbarer Form, leer wenn alles passt. Befunde, keine
   *         Ausnahmen: ein unerwartetes Schema soll die API nicht abschalten,
   *         sondern benennen, was nicht mehr stimmt.
   */
  public static List<String> pruefe(Integer version, Map<String, Set<String>> vorhanden)
  {
    List<String> befunde = new ArrayList<>();

    if (version == null)
    {
      befunde.add("Schemaversion nicht lesbar - Tabelle VERSION fehlt oder ist leer.");
    }
    else if (version > VERSION_GEPRUEFT)
    {
      befunde.add("Schemaversion " + version + " ist neuer als die gepruefte "
          + VERSION_GEPRUEFT + ". Die Abfragen laufen weiter, sind gegen diese "
          + "Version aber nicht abgeglichen.");
    }

    Map<String, Set<String>> gross = grossgeschrieben(vorhanden);
    for (Map.Entry<String, Set<String>> e : BENOETIGT.entrySet())
    {
      Set<String> da = gross.get(e.getKey());
      if (da == null)
      {
        befunde.add("Tabelle " + e.getKey() + " fehlt.");
        continue;
      }
      List<String> fehlend = new ArrayList<>();
      for (String s : e.getValue())
      {
        if (!da.contains(s))
        {
          fehlend.add(s);
        }
      }
      if (!fehlend.isEmpty())
      {
        fehlend.sort(null);
        befunde.add("Tabelle " + e.getKey() + ": Spalte(n) " + String.join(", ", fehlend)
            + " fehlen. Umbenannt oder entfernt - die betroffenen Abfragen liefern "
            + "einen Fehler oder ein falsches Ergebnis.");
      }
    }
    return List.copyOf(befunde);
  }

  private static Map<String, Set<String>> grossgeschrieben(Map<String, Set<String>> in)
  {
    Map<String, Set<String>> out = new LinkedHashMap<>();
    if (in == null)
    {
      return out;
    }
    for (Map.Entry<String, Set<String>> e : in.entrySet())
    {
      Set<String> s = new LinkedHashSet<>();
      for (String c : e.getValue())
      {
        s.add(c.toUpperCase(Locale.ROOT));
      }
      out.put(e.getKey().toUpperCase(Locale.ROOT), s);
    }
    return out;
  }
}
