package de.jost_net.JVerein.rest.schreib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.jost_net.JVerein.rest.regeln.SplitRegel;
import de.jost_net.JVerein.rest.schreib.SplitPlan.Art;
import de.jost_net.JVerein.rest.schreib.SplitPlan.IstZeile;
import de.jost_net.JVerein.rest.schreib.SplitPlan.Plan;
import de.jost_net.JVerein.rest.schreib.SplitPlan.Schritt;
import de.jost_net.JVerein.rest.schreib.SplitPlan.SollTeil;

class SplitPlanTest
{

  private static BigDecimal e(String s)
  {
    return new BigDecimal(s);
  }

  private static BuchungEingabe betrag(String s)
  {
    return new BuchungEingabe(null, null, e(s), null, null, null, null, null, null,
        null, null, null, null, null);
  }

  private static SollTeil teil(Long id, String betrag)
  {
    return new SollTeil(id, betrag(betrag));
  }

  /**
   * Eine gesunde Gruppe: Hauptbuchung 100, Gegenbuchung -100, zwei Teile 60+40.
   */
  private static List<IstZeile> gesundeGruppe()
  {
    return List.of(new IstZeile(500, 500L, SplitRegel.TYP_HAUPT, e("100.00")),
        new IstZeile(501, 500L, SplitRegel.TYP_GEGEN, e("-100.00")),
        new IstZeile(502, 500L, SplitRegel.TYP_SPLIT, e("60.00")),
        new IstZeile(503, 500L, SplitRegel.TYP_SPLIT, e("40.00")));
  }

  private static List<Schritt> mitArt(Plan p, Art art)
  {
    return p.schritte().stream().filter(s -> s.art() == art).toList();
  }

  @Test
  @DisplayName("Unveraenderter Soll-Zustand: nur Aenderungen, nichts wird angelegt oder geloescht")
  void unveraendert()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "60.00"), teil(503L, "40.00")));

    assertTrue(p.istAusfuehrbar(), p.befundeSoll().toString());
    assertEquals(List.of(), mitArt(p, Art.ANLEGEN));
    assertEquals(List.of(), mitArt(p, Art.LOESCHEN));
    assertEquals(3, mitArt(p, Art.AENDERN).size(), "zwei Teile und die Gegenbuchung");
  }

  @Test
  @DisplayName("Teil hinzufuegen und Teil entfernen sind derselbe Aufruf")
  void hinzufuegenUndEntfernen()
  {
    // 502 bleibt (auf 30 geaendert), 503 faellt weg, ein neuer Teil 70 kommt
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "30.00"), teil(null, "70.00")));

    assertTrue(p.istAusfuehrbar(), p.befundeSoll().toString());
    assertEquals(List.of(503L), mitArt(p, Art.LOESCHEN).stream().map(Schritt::id).toList());
    assertEquals(1, mitArt(p, Art.ANLEGEN).size());
    assertEquals(e("70.00"), mitArt(p, Art.ANLEGEN).get(0).felder().betrag());
  }

  @Test
  @DisplayName("Summenbedingung wird vor dem Schreiben geprueft, nicht danach")
  void summeStimmtNicht()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "60.00"), teil(503L, "30.00")));

    assertFalse(p.istAusfuehrbar());
    assertEquals(List.of(), p.schritte(), "bei Ablehnung darf kein Schritt entstehen");
    assertTrue(p.befundeSoll().get(0).contains("90.00"), p.befundeSoll().toString());
    assertTrue(p.befundeSoll().get(0).contains("100.00"), p.befundeSoll().toString());
  }

  @Test
  @DisplayName("Cent-Toleranz: 33,33 + 33,33 + 33,34 ergibt 100,00")
  void centGenau()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "33.33"), teil(503L, "33.33"), teil(null, "33.34")));
    assertTrue(p.istAusfuehrbar(), p.befundeSoll().toString());
  }

  @Test
  @DisplayName("Gegenbuchung wird abgeleitet, nie vom Aufrufer angegeben")
  void gegenbuchungAbgeleitet()
  {
    Plan p = SplitPlan.erstelle(500, e("250.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "250.00")));

    Schritt gegen = p.schritte().stream()
        .filter(s -> s.splitTyp() != null && s.splitTyp() == SplitRegel.TYP_GEGEN)
        .findFirst().orElseThrow();
    assertEquals(Art.AENDERN, gegen.art());
    assertEquals(501L, gegen.id());
    assertEquals(e("-250.00"), gegen.felder().betrag(), "Betrag der Hauptbuchung, negiert");
    assertEquals(7L, gegen.felder().buchungsartId(), "Buchungsart muss der Hauptbuchung gleichen");
  }

  @Test
  @DisplayName("Fehlende Gegenbuchung wird angelegt - so wird eine defekte Gruppe heil")
  void fehlendeGegenbuchungWirdErgaenzt()
  {
    // genau der reale Fall 8516/8906: Teil mit splitid, aber keine Typ-2-Zeile
    List<IstZeile> defekt = List.of(
        new IstZeile(8516, 8516L, SplitRegel.TYP_HAUPT, e("100.00")),
        new IstZeile(8906, 8516L, SplitRegel.TYP_SPLIT, e("100.00")));

    Plan p = SplitPlan.erstelle(8516, e("100.00"), 7L, defekt,
        List.of(teil(8906L, "100.00")));

    assertTrue(p.istAusfuehrbar(), p.befundeSoll().toString());
    List<Schritt> neu = mitArt(p, Art.ANLEGEN);
    assertEquals(1, neu.size());
    assertEquals(SplitRegel.TYP_GEGEN, neu.get(0).splitTyp());
    assertEquals(e("-100.00"), neu.get(0).felder().betrag());
  }

  @Test
  @DisplayName("Der Zustand der vorhandenen Gruppe ist Auskunft, keine Vorbedingung")
  void defekteGruppeBleibtReparierbar()
  {
    List<IstZeile> defekt = List.of(
        new IstZeile(8516, 8516L, SplitRegel.TYP_HAUPT, e("100.00")),
        new IstZeile(8906, 8516L, SplitRegel.TYP_SPLIT, e("100.00")));

    Plan p = SplitPlan.erstelle(8516, e("100.00"), 7L, defekt,
        List.of(teil(8906L, "100.00")));

    assertTrue(p.istAusfuehrbar(), "eine defekte Gruppe muss reparierbar bleiben");
    assertFalse(p.befundeIst().isEmpty(), "der Defekt soll trotzdem benannt werden");
  }

  @Test
  @DisplayName("Fremde Buchung als Splitteil wird abgelehnt")
  void fremdeBuchung()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "60.00"), teil(9999L, "40.00")));

    assertFalse(p.istAusfuehrbar());
    assertTrue(p.befundeSoll().stream().anyMatch(b -> b.contains("9999")),
        p.befundeSoll().toString());
  }

  @Test
  @DisplayName("Derselbe Teil zweimal angegeben wird abgelehnt")
  void teilDoppelt()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "50.00"), teil(502L, "50.00")));

    assertFalse(p.istAusfuehrbar());
    assertTrue(p.befundeSoll().stream().anyMatch(b -> b.contains("doppelt")),
        p.befundeSoll().toString());
  }

  @Test
  @DisplayName("Buchungsart der Hauptbuchung ist Pflicht - so verlangt es JVerein")
  void buchungsartPflicht()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), null, gesundeGruppe(),
        List.of(teil(502L, "100.00")));

    assertFalse(p.istAusfuehrbar());
    assertTrue(p.befundeSoll().stream().anyMatch(b -> b.contains("Buchungsart")),
        p.befundeSoll().toString());
  }

  @Test
  @DisplayName("Leere Teileliste loest die Gruppe auf")
  void aufloesen()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(), List.of());

    assertTrue(p.istAusfuehrbar(), p.befundeSoll().toString());
    assertEquals(List.of(501L, 502L, 503L),
        mitArt(p, Art.LOESCHEN).stream().map(Schritt::id).sorted().toList(),
        "Gegenbuchung und beide Teile");
    List<Schritt> haupt = mitArt(p, Art.AENDERN);
    assertEquals(1, haupt.size());
    assertEquals(500L, haupt.get(0).id());
    assertEquals(null, haupt.get(0).splitTyp(), "die Hauptbuchung wird wieder gewoehnlich");
  }

  @Test
  @DisplayName("Hauptbuchung nicht in der Gruppe: Ablehnung statt stiller Neuanlage")
  void hauptbuchungFehlt()
  {
    Plan p = SplitPlan.erstelle(999, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(502L, "100.00")));

    assertFalse(p.istAusfuehrbar());
    assertTrue(p.befundeSoll().stream().anyMatch(b -> b.contains("999")),
        p.befundeSoll().toString());
  }

  @Test
  @DisplayName("Teil ohne Betrag wird abgelehnt, nicht als null geschrieben")
  void teilOhneBetrag()
  {
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(new SollTeil(502L, BuchungEingabe.leer())));

    assertFalse(p.istAusfuehrbar());
    assertTrue(p.befundeSoll().stream().anyMatch(b -> b.contains("betrag")),
        p.befundeSoll().toString());
  }

  @Test
  @DisplayName("Reihenfolge: Loeschen vor dem Anlegen der Gegenbuchung")
  void reihenfolge()
  {
    // Die Gegenbuchung haengt am Betrag der Hauptbuchung und kommt zuletzt.
    Plan p = SplitPlan.erstelle(500, e("100.00"), 7L, gesundeGruppe(),
        List.of(teil(null, "100.00")));

    List<Art> folge = p.schritte().stream().map(Schritt::art).toList();
    int letztesLoeschen = folge.lastIndexOf(Art.LOESCHEN);
    assertTrue(letztesLoeschen < folge.size() - 1,
        "die Gegenbuchung muss nach den Loeschungen kommen: " + folge);
  }

  @Test
  @DisplayName("Eine noch ungesplittete Buchung ist keine defekte Gruppe")
  void nochKeineGruppe()
  {
    // Sonst bekaeme der Aufrufer beim ersten Splitten fuenf Befunde, von denen
    // keiner ein Problem beschreibt.
    List<IstZeile> einzeln = List.of(new IstZeile(9202, null, null, e("12.34")));

    Plan p = SplitPlan.erstelle(9202, e("12.34"), 7L, einzeln,
        List.of(teil(null, "10.00"), teil(null, "2.34")));

    assertTrue(p.istAusfuehrbar(), p.befundeSoll().toString());
    assertEquals(List.of(), p.befundeIst(),
        "eine gewoehnliche Buchung ist noch keine Gruppe");
    assertEquals(3, mitArt(p, Art.ANLEGEN).size(), "zwei Teile und die Gegenbuchung");
  }
}
