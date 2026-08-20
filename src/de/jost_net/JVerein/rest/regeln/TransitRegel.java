package de.jost_net.JVerein.rest.regeln;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Regeln fuer eine Geldtransit-Umbuchung.
 * <p>
 * Wichtige Einschraenkung: Geldtransit ist in JVerein <em>kein Datenmodell</em>.
 * Es gibt keine Spalte, die die beiden Zeilen verbindet - 686 Buchungen der
 * Buchungsart 13720 in den Echtdaten, keine einzige davon verknuepft.
 * {@code DEPENDENCYID} ist ausschliesslich NULL oder -1 und anderweitig belegt.
 * Die Paarigkeit existiert nur als Absicht im Moment der Erzeugung.
 * <p>
 * Daraus folgt: Diese Regel gilt fuer ein Paar, das die API <em>selbst</em>
 * anlegt. Sie ist <em>keine</em> Vorbedingung fuer beliebige Bestandsbuchungen.
 * Buchung 6373 (13.06.2025, -73,00, ohne Gegenseite) muss lesbar und
 * korrigierbar bleiben; eine API, die sie ablehnt, sperrt genau den Datensatz
 * aus, der repariert werden soll. Fuer den Bestand ist
 * {@link #saldo(Collection)} gedacht - als Befund, nicht als Waechter.
 */
public final class TransitRegel
{

  /**
   * Eine Transitzeile, reduziert auf das fuer die Regel Noetige.
   */
  public record Zeile(long id, long kontoId, BigDecimal betrag, String buchungsartNummer)
  {
  }

  private TransitRegel()
  {
  }

  /**
   * Prueft ein Paar, das gemeinsam geschrieben werden soll.
   *
   * @return Liste der Verstoesse, leer wenn das Paar in Ordnung ist
   */
  public static List<String> pruefePaar(Collection<Zeile> paar)
  {
    List<String> f = new ArrayList<>();
    if (paar == null || paar.size() != 2)
    {
      f.add("Ein Geldtransit besteht aus genau zwei Buchungen, uebergeben: "
          + (paar == null ? 0 : paar.size()) + ".");
      return f;
    }

    List<Zeile> z = new ArrayList<>(paar);
    Zeile a = z.get(0);
    Zeile b = z.get(1);

    if (a.kontoId() == b.kontoId())
    {
      f.add("Abgang und Zugang liegen auf demselben Konto (" + a.kontoId() + ").");
    }

    BigDecimal saldo = Cent.summe(List.of(
        a.betrag() == null ? BigDecimal.ZERO : a.betrag(),
        b.betrag() == null ? BigDecimal.ZERO : b.betrag()));
    if (saldo.signum() != 0)
    {
      f.add("Die beiden Buchungen gleichen sich nicht aus, Saldo " + Cent.text(saldo) + ".");
    }

    if (a.betrag() != null && a.betrag().signum() == 0)
    {
      f.add("Betrag 0,00 ist als Geldtransit nicht sinnvoll.");
    }

    if (a.buchungsartNummer() != null
        && !a.buchungsartNummer().equals(b.buchungsartNummer()))
    {
      f.add("Beide Seiten muessen dieselbe Buchungsart tragen ("
          + a.buchungsartNummer() + " vs. " + b.buchungsartNummer() + ").");
    }

    return f;
  }

  public static boolean istGueltigesPaar(Collection<Zeile> paar)
  {
    return pruefePaar(paar).isEmpty();
  }

  /**
   * Saldo einer Menge von Transitbuchungen - fuer den Konsistenzreport.
   * Ein Saldo ungleich 0 bedeutet: mindestens eine Gegenseite fehlt.
   */
  public static BigDecimal saldo(Collection<Zeile> zeilen)
  {
    if (zeilen == null)
    {
      return BigDecimal.ZERO.setScale(2);
    }
    return Cent.summe(zeilen.stream().map(Zeile::betrag).collect(Collectors.toList()));
  }
}
