package de.jost_net.JVerein.rest.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SchemapruefungTest
{

  /** Das echte Schema der Produktionskopie, JVerein 4.2.1 / VERSION 507. */
  private static Map<String, Set<String>> echtesSchema()
  {
    Map<String, Set<String>> m = new HashMap<>();
    for (Map.Entry<String, Set<String>> e : Schemapruefung.BENOETIGT.entrySet())
    {
      m.put(e.getKey(), new LinkedHashSet<>(e.getValue()));
    }
    return m;
  }

  @Test
  @DisplayName("Geprueftes Schema ergibt keinen Befund")
  void heileWelt()
  {
    assertEquals(List.of(),
        Schemapruefung.pruefe(Schemapruefung.VERSION_GEPRUEFT, echtesSchema()));
  }

  @Test
  @DisplayName("Umbenannte Spalte wird benannt - der Fall Update0499")
  void umbenannteSpalte()
  {
    // Update0499 hat mitgliedskonto zu sollbuchung umbenannt. Genau so sieht
    // ein stiller Schemabruch aus: das Uebersetzen faellt nicht auf.
    Map<String, Set<String>> s = echtesSchema();
    Set<String> buchung = new LinkedHashSet<>(s.get("BUCHUNG"));
    buchung.remove("SOLLBUCHUNG");
    buchung.add("MITGLIEDSKONTO");
    s.put("BUCHUNG", buchung);

    List<String> befunde = Schemapruefung.pruefe(Schemapruefung.VERSION_GEPRUEFT, s);
    assertEquals(1, befunde.size(), befunde.toString());
    assertTrue(befunde.get(0).contains("SOLLBUCHUNG"), befunde.get(0));
    assertTrue(befunde.get(0).contains("BUCHUNG"), befunde.get(0));
  }

  @Test
  @DisplayName("Mehrere fehlende Spalten einer Tabelle kommen in einem Befund")
  void mehrereSpalten()
  {
    Map<String, Set<String>> s = echtesSchema();
    Set<String> ba = new LinkedHashSet<>(s.get("BUCHUNGSART"));
    ba.remove("STEUERSATZ");
    ba.remove("SUCHBEGRIFF");
    s.put("BUCHUNGSART", ba);

    List<String> befunde = Schemapruefung.pruefe(Schemapruefung.VERSION_GEPRUEFT, s);
    assertEquals(1, befunde.size(), befunde.toString());
    assertTrue(befunde.get(0).contains("STEUERSATZ, SUCHBEGRIFF"), befunde.get(0));
  }

  @Test
  @DisplayName("Fehlende Tabelle wird nicht als 20 fehlende Spalten gemeldet")
  void fehlendeTabelle()
  {
    Map<String, Set<String>> s = echtesSchema();
    s.remove("JAHRESABSCHLUSS");
    List<String> befunde = Schemapruefung.pruefe(Schemapruefung.VERSION_GEPRUEFT, s);
    assertEquals(List.of("Tabelle JAHRESABSCHLUSS fehlt."), befunde);
  }

  @Test
  @DisplayName("Neuere Schemaversion ist ein Hinweis, kein Fehler")
  void neuereVersion()
  {
    List<String> befunde = Schemapruefung
        .pruefe(Schemapruefung.VERSION_GEPRUEFT + 1, echtesSchema());
    assertEquals(1, befunde.size(), befunde.toString());
    assertTrue(befunde.get(0).contains("neuer als die gepruefte"), befunde.get(0));
  }

  @Test
  @DisplayName("Aeltere Schemaversion allein ist kein Befund - die Spalten entscheiden")
  void aeltereVersion()
  {
    // Welche VERSION-Nummer zu welcher JVerein-Version gehoert, ist nirgends
    // zugesichert. Eine geratene Untergrenze wuerde funktionierende
    // Installationen aussperren.
    assertEquals(List.of(), Schemapruefung.pruefe(480, echtesSchema()));
  }

  @Test
  @DisplayName("Unlesbare Versionstabelle wird gemeldet")
  void versionUnlesbar()
  {
    List<String> befunde = Schemapruefung.pruefe(null, echtesSchema());
    assertEquals(1, befunde.size(), befunde.toString());
    assertTrue(befunde.get(0).contains("VERSION"), befunde.get(0));
  }

  @Test
  @DisplayName("Gross- und Kleinschreibung der Spaltennamen ist egal")
  void schreibweiseEgal()
  {
    Map<String, Set<String>> klein = new HashMap<>();
    for (Map.Entry<String, Set<String>> e : echtesSchema().entrySet())
    {
      Set<String> s = new LinkedHashSet<>();
      e.getValue().forEach(c -> s.add(c.toLowerCase()));
      klein.put(e.getKey().toLowerCase(), s);
    }
    assertEquals(List.of(),
        Schemapruefung.pruefe(Schemapruefung.VERSION_GEPRUEFT, klein));
  }

  // ---------------------------------------------------------------------
  // Der eigentliche Wert der Probe: sie muss abdecken, was die Abfragen
  // wirklich anfassen. Ergaenzt jemand dort eine Spalte, ohne sie hier
  // nachzutragen, faellt die Probe still aus - und der naechste Schemabruch
  // wieder erst im Betrieb auf.
  // ---------------------------------------------------------------------

  private static final Map<String, String> ALIAS = Map.ofEntries(
      Map.entry("b", "BUCHUNG"), Map.entry("k", "KONTO"),
      Map.entry("ba", "BUCHUNGSART"), Map.entry("bk", "BUCHUNGSKLASSE"),
      Map.entry("d", "BUCHUNGDOKUMENT"), Map.entry("ja", "JAHRESABSCHLUSS"),
      Map.entry("p", "PROJEKT"), Map.entry("a", "ABRECHNUNGSLAUF"),
      Map.entry("w", "WIRTSCHAFTSPLAN"), Map.entry("wi", "WIRTSCHAFTSPLANITEM"));

  private static final Pattern SPALTE = Pattern.compile("\\b([a-z]{1,2})\\.([a-z_]+)\\b");

  private static void sammle(Abfrage a, Map<String, Set<String>> nach)
  {
    Matcher m = SPALTE.matcher(a.sql());
    while (m.find())
    {
      String tabelle = ALIAS.get(m.group(1));
      assertTrue(tabelle != null,
          "Unbekannter Alias '" + m.group(1) + "' in:\n" + a.sql());
      nach.computeIfAbsent(tabelle, x -> new TreeSet<>())
          .add(m.group(2).toUpperCase());
    }
  }

  @Test
  @DisplayName("Jede in den Abfragen benutzte Spalte steht in BENOETIGT")
  void abfragenUndProbeDeckenSichAb()
  {
    Map<String, Set<String>> benutzt = new HashMap<>();

    // alle Filter gleichzeitig, damit auch die bedingten Zweige im SQL landen
    sammle(BuchungAbfrage.suche(new BuchungAbfrage.Kriterien(LocalDate.now(),
        LocalDate.now(), 1L, 2L, 3L, java.math.BigDecimal.ONE, "x", Boolean.TRUE, 10,
        0)), benutzt);
    sammle(BuchungAbfrage.suche(new BuchungAbfrage.Kriterien(null, null, null, null,
        null, null, null, Boolean.FALSE, null, null)), benutzt);
    sammle(BuchungAbfrage.anzahl(BuchungAbfrage.Kriterien.leer()), benutzt);
    sammle(BuchungAbfrage.splitgruppe(500), benutzt);
    sammle(StammdatenAbfrage.konten(Boolean.TRUE), benutzt);
    sammle(StammdatenAbfrage.konten(null), benutzt);
    sammle(StammdatenAbfrage.buchungsarten(Boolean.TRUE, 1), benutzt);
    sammle(StammdatenAbfrage.buchungsarten(null, 1), benutzt);
    sammle(StammdatenAbfrage.buchungsklassen(), benutzt);
    sammle(StammdatenAbfrage.projekte(), benutzt);
    sammle(PruefAbfrage.geldtransitSalden(2025, null), benutzt);
    sammle(PruefAbfrage.geldtransitSalden(null, null), benutzt);
    sammle(PruefAbfrage.geldtransitBuchungsarten(null), benutzt);
    sammle(PruefAbfrage.geldtransitBuchungen(2025, null, 50), benutzt);
    sammle(PruefAbfrage.splitzeilen(), benutzt);
    sammle(PruefAbfrage.abrechnungslaufzeilen(), benutzt);
    sammle(PruefAbfrage.abrechnungslaeufe(), benutzt);
    sammle(StrukturAbfrage.jahresabschluesse(), benutzt);
    sammle(StrukturAbfrage.wirtschaftsplaene(), benutzt);
    sammle(StrukturAbfrage.wirtschaftsplanposten(1L), benutzt);
    sammle(StrukturAbfrage.wirtschaftsplanposten(null), benutzt);
    sammle(StrukturAbfrage.anlagen(2), benutzt);

    List<String> fehlend = new ArrayList<>();
    for (Map.Entry<String, Set<String>> e : benutzt.entrySet())
    {
      Set<String> deklariert = Schemapruefung.BENOETIGT.get(e.getKey());
      for (String spalte : e.getValue())
      {
        if (deklariert == null || !deklariert.contains(spalte))
        {
          fehlend.add(e.getKey() + "." + spalte);
        }
      }
    }
    assertEquals(List.of(), fehlend,
        "In den Abfragen benutzt, aber in Schemapruefung.BENOETIGT nicht deklariert");
  }

  @Test
  @DisplayName("BENOETIGT enthaelt nichts, was keine Abfrage benutzt")
  void keineToteDeklaration()
  {
    Map<String, Set<String>> benutzt = new HashMap<>();
    sammle(BuchungAbfrage.suche(new BuchungAbfrage.Kriterien(LocalDate.now(),
        LocalDate.now(), 1L, 2L, 3L, java.math.BigDecimal.ONE, "x", Boolean.TRUE, 10,
        0)), benutzt);
    sammle(StammdatenAbfrage.konten(Boolean.TRUE), benutzt);
    sammle(StammdatenAbfrage.buchungsarten(Boolean.TRUE, 1), benutzt);
    sammle(StammdatenAbfrage.buchungsklassen(), benutzt);
    sammle(StammdatenAbfrage.projekte(), benutzt);
    sammle(PruefAbfrage.geldtransitSalden(2025, null), benutzt);
    sammle(PruefAbfrage.geldtransitSalden(null, null), benutzt);
    sammle(PruefAbfrage.geldtransitBuchungsarten(null), benutzt);
    sammle(PruefAbfrage.geldtransitBuchungen(2025, null, 50), benutzt);
    sammle(PruefAbfrage.splitzeilen(), benutzt);
    sammle(PruefAbfrage.abrechnungslaufzeilen(), benutzt);
    sammle(PruefAbfrage.abrechnungslaeufe(), benutzt);
    sammle(StrukturAbfrage.jahresabschluesse(), benutzt);
    sammle(StrukturAbfrage.wirtschaftsplaene(), benutzt);
    sammle(StrukturAbfrage.wirtschaftsplanposten(1L), benutzt);
    sammle(StrukturAbfrage.wirtschaftsplanposten(null), benutzt);
    sammle(StrukturAbfrage.anlagen(2), benutzt);

    Set<String> ueberfluessig = new TreeSet<>();
    for (Map.Entry<String, Set<String>> e : Schemapruefung.BENOETIGT.entrySet())
    {
      if (e.getKey().equals("VERSION"))
      {
        continue; // wird nicht ueber die Abfrage-Erzeuger gelesen
      }
      Set<String> da = benutzt.getOrDefault(e.getKey(), new HashSet<>());
      for (String spalte : e.getValue())
      {
        if (!da.contains(spalte))
        {
          ueberfluessig.add(e.getKey() + "." + spalte);
        }
      }
    }
    assertTrue(ueberfluessig.isEmpty(),
        "In Schemapruefung.BENOETIGT deklariert, aber von keiner Abfrage benutzt: "
            + ueberfluessig);
  }

  @Test
  @DisplayName("Der Index liegt im eigenen Namensraum und ist idempotent")
  void indexNamensraum()
  {
    assertTrue(Schemapruefung.INDEX_NAME.startsWith("IX_JVREST_"),
        "sonst kann er mit einem Index von JVerein kollidieren");
    assertTrue(Schemapruefung.INDEX_SQL.contains("IF NOT EXISTS"));
    assertFalse(Schemapruefung.INDEX_SQL.contains("DROP"));
  }
}
