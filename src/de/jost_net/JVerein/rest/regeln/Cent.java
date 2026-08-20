package de.jost_net.JVerein.rest.regeln;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Geldvergleiche auf Cent-Basis.
 * <p>
 * BUCHUNG.BETRAG ist in der Datenbank DOUBLE. In den Echtdaten gibt es dadurch
 * bereits Drift: eine Splitgruppe weicht um 2e-12 auf einen Betrag von rund
 * 15.000 EUR ab. Jeder exakte Gleichheitsvergleich auf Geldbetraegen ist damit
 * unbrauchbar - es muss auf Cent gerundet verglichen werden.
 */
public final class Cent
{

  private Cent()
  {
  }

  /**
   * Rundet auf zwei Nachkommastellen, kaufmaennisch.
   */
  public static BigDecimal of(BigDecimal betrag)
  {
    return betrag == null ? null : betrag.setScale(2, RoundingMode.HALF_UP);
  }

  /**
   * Rundet einen double-Betrag auf Cent. Der Umweg ueber valueOf ist
   * beabsichtigt: new BigDecimal(double) uebernaehme den Binaerfehler.
   */
  public static BigDecimal of(double betrag)
  {
    return BigDecimal.valueOf(betrag).setScale(2, RoundingMode.HALF_UP);
  }

  /**
   * Vergleicht zwei Betraege auf Cent-Ebene. null == null gilt als gleich.
   */
  public static boolean gleich(BigDecimal a, BigDecimal b)
  {
    if (a == null || b == null)
    {
      return a == b;
    }
    return of(a).compareTo(of(b)) == 0;
  }

  /**
   * Summiert auf Cent-Ebene. Ein null-Element zaehlt als 0.
   */
  public static BigDecimal summe(Iterable<BigDecimal> betraege)
  {
    BigDecimal s = BigDecimal.ZERO;
    for (BigDecimal b : betraege)
    {
      if (b != null)
      {
        s = s.add(b);
      }
    }
    return of(s);
  }

  /**
   * Formatiert fuer Fehlermeldungen, immer mit zwei Nachkommastellen.
   */
  public static String text(BigDecimal betrag)
  {
    return betrag == null ? "null" : of(betrag).toPlainString();
  }
}
