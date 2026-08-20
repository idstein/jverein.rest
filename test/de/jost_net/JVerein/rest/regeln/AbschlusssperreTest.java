package de.jost_net.JVerein.rest.regeln;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.jost_net.JVerein.rest.regeln.Abschlusssperre.Abschluss;

class AbschlusssperreTest
{

  /** Entspricht den drei Jahresabschluessen der Produktionsdatenbank. */
  private static final List<Abschluss> ABSCHLUESSE = List.of(
      new Abschluss(1L, LocalDate.of(2022, 1, 1), LocalDate.of(2022, 12, 31)),
      new Abschluss(2L, LocalDate.of(2023, 1, 1), LocalDate.of(2023, 12, 31)),
      new Abschluss(3L, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31)));

  @Test
  @DisplayName("Datum innerhalb eines Abschlusses ist gesperrt")
  void innerhalbGesperrt()
  {
    assertTrue(Abschlusssperre.istGesperrt(LocalDate.of(2023, 6, 15), ABSCHLUESSE));
  }

  @Test
  @DisplayName("Beide Grenzen sind einschliesslich")
  void grenzenInklusiv()
  {
    assertTrue(Abschlusssperre.istGesperrt(LocalDate.of(2023, 1, 1), ABSCHLUESSE));
    assertTrue(Abschlusssperre.istGesperrt(LocalDate.of(2023, 12, 31), ABSCHLUESSE));
  }

  @Test
  @DisplayName("Datum nach dem juengsten Abschluss ist offen")
  void nachDemLetztenOffen()
  {
    assertFalse(Abschlusssperre.istGesperrt(LocalDate.of(2026, 3, 1), ABSCHLUESSE));
  }

  @Test
  @DisplayName("REGRESSION: Datum vor dem aeltesten Abschluss ist NICHT gesperrt")
  void vorDemAeltestenOffen()
  {
    // Die fruehere Implementierung nahm den juengsten Abschluss (bis 2024-12-31)
    // und sperrte alles mit datum <= bis. Damit war auch 2021 gesperrt, obwohl
    // kein Abschluss diesen Zeitraum abdeckt - strenger als JVerein selbst.
    assertFalse(Abschlusssperre.istGesperrt(LocalDate.of(2021, 5, 1), ABSCHLUESSE),
        "vor dem aeltesten Abschluss darf nicht gesperrt sein");
  }

  @Test
  @DisplayName("REGRESSION: Luecke zwischen zwei Abschluessen ist NICHT gesperrt")
  void lueckeOffen()
  {
    List<Abschluss> mitLuecke = List.of(
        new Abschluss(1L, LocalDate.of(2022, 1, 1), LocalDate.of(2022, 12, 31)),
        new Abschluss(3L, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31)));
    assertFalse(Abschlusssperre.istGesperrt(LocalDate.of(2023, 6, 1), mitLuecke),
        "2023 ist nicht abgeschlossen und darf nicht gesperrt sein");
  }

  @Test
  @DisplayName("Der sperrende Abschluss wird benannt")
  void meldungNenntAbschluss()
  {
    String m = Abschlusssperre.meldung(LocalDate.of(2024, 7, 1), ABSCHLUESSE);
    assertNotNull(m);
    assertTrue(m.contains("Jahresabschluss 3"), m);
  }

  @Test
  @DisplayName("Ohne Sperre keine Meldung")
  void keineMeldungWennOffen()
  {
    assertNull(Abschlusssperre.meldung(LocalDate.of(2026, 1, 1), ABSCHLUESSE));
  }

  @Test
  @DisplayName("Leere Abschlussliste sperrt nichts")
  void keineAbschluesse()
  {
    assertFalse(Abschlusssperre.istGesperrt(LocalDate.of(2023, 6, 1), List.of()));
  }
}
