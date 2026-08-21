package de.jost_net.JVerein.rest.regeln;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Prueft einen Abrechnungslauf auf Ausgeglichenheit.
 * <p>
 * Ein Abrechnungslauf erzeugt je Mitglied eine Buchung und dazu eine
 * Gegenbuchung ueber die Summe. Die Buchungen des Laufs muessen sich deshalb zu
 * null aufheben.
 * <p>
 * Geprueft wird genau diese eine Bedingung - <b>nicht</b>, wie sich der Lauf
 * zusammensetzt. Das ist Absicht: die Echtdaten enthalten Laeufe mit einer
 * Gegenbuchung und 524 Einzelbuchungen ebenso wie einen mit 47 Buchungen ohne
 * und 46 mit Sollbuchung. Wer die Zusammensetzung zur Regel macht, meldet den
 * zweiten Fall faelschlich - obwohl er aufgeht.
 * <p>
 * Die Zusammensetzung wird trotzdem mitgeliefert, als Beobachtung ohne Urteil:
 * ein Lauf ganz ohne Gegenbuchung ist auffaellig genug, um ihn zu erwaehnen,
 * aber nicht falsch genug, um ihn zu beanstanden.
 */
public final class AbrechnungslaufRegel
{

  /**
   * @param sollbuchungId
   *          gesetzt bei einer Einzelbuchung zu einem Mitglied, leer bei der
   *          Gegenbuchung. Nur zur Beschreibung, nicht zur Bewertung.
   */
  public record Zeile(long id, BigDecimal betrag, Long sollbuchungId)
  {
  }

  private AbrechnungslaufRegel()
  {
  }

  public static BigDecimal saldo(Collection<Zeile> zeilen)
  {
    List<BigDecimal> betraege = new ArrayList<>();
    if (zeilen != null)
    {
      zeilen.forEach(z -> betraege.add(z.betrag()));
    }
    return Cent.summe(betraege);
  }

  /**
   * @return Befunde, leer wenn der Lauf aufgeht.
   */
  public static List<String> pruefe(long abrechnungslaufId, Collection<Zeile> zeilen)
  {
    List<String> befunde = new ArrayList<>();
    if (zeilen == null || zeilen.isEmpty())
    {
      return List.of();
    }
    BigDecimal saldo = saldo(zeilen);
    if (saldo.signum() != 0)
    {
      befunde.add("Abrechnungslauf " + abrechnungslaufId + ": Summe der "
          + zeilen.size() + " Buchungen ist " + Cent.text(saldo)
          + " statt 0,00. Gegenbuchung und Einzelbuchungen decken sich nicht.");
    }
    return List.copyOf(befunde);
  }

  /** Zahl der Buchungen ohne Sollbuchung - im Regelfall genau eine. */
  public static long anzahlOhneSollbuchung(Collection<Zeile> zeilen)
  {
    return zeilen == null ? 0
        : zeilen.stream().filter(z -> z.sollbuchungId() == null).count();
  }

  /**
   * Beobachtung zur Zusammensetzung, oder {@code null}. Kein Befund - siehe
   * Klassenkommentar.
   */
  public static String beobachtung(long abrechnungslaufId, Collection<Zeile> zeilen)
  {
    if (zeilen == null || zeilen.isEmpty())
    {
      return null;
    }
    long ohne = anzahlOhneSollbuchung(zeilen);
    if (ohne == 0)
    {
      return "Abrechnungslauf " + abrechnungslaufId
          + ": keine Buchung ohne Sollbuchung - eine Gegenbuchung ist nicht "
          + "erkennbar.";
    }
    if (ohne > 1)
    {
      return "Abrechnungslauf " + abrechnungslaufId + ": " + ohne
          + " Buchungen ohne Sollbuchung. Das kommt vor, ist aber nicht die "
          + "uebliche Form mit einer Gegenbuchung.";
    }
    return null;
  }
}
