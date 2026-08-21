package de.jost_net.JVerein.rest.schreib;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Prozessweite Sperre fuer schreibende Zugriffe.
 * <p>
 * Warum ueberhaupt: JVerein haelt pro JVM genau eine JDBC-Connection mit
 * abgeschaltetem Auto-Commit, und {@code DBTransaction} ist ein statischer
 * Singleton mit einem einzigen Feld. Laufen zwei Schreibvorgaenge nebenlaeufig,
 * meldet der zweite {@code starten()} nur "laeuft bereits" und schreibt in die
 * fremde Transaktion; das erste {@code commit()} macht dann beides dauerhaft.
 * Jetty bedient mehrere Anfragen gleichzeitig - ohne Sperre ist das kein
 * theoretischer Fall.
 * <p>
 * <b>Was diese Sperre nicht leistet:</b> sie haelt nur die Schreibzugriffe
 * dieses Plugins auseinander. Die Oberflaeche von JVerein kennt sie nicht. Wer
 * gleichzeitig in der Oberflaeche und ueber die API bucht, kann sich weiterhin
 * ins Gehege kommen. Das ist keine Nachlaessigkeit, sondern die Grenze dessen,
 * was von hier aus erreichbar ist - siehe die Fremdtransaktionspruefung im
 * Schreibvorgang, die den haeufigsten Fall wenigstens erkennt.
 * <p>
 * Fair, damit ein Aufrufer bei Andrang nicht beliebig lange hinten ansteht.
 */
public final class Schreibsperre
{

  /** Wartezeit, bevor ein Aufrufer abgewiesen wird. */
  public static final long STANDARD_WARTEZEIT_MS = 5000;

  private static final Schreibsperre EINE = new Schreibsperre();

  private final ReentrantLock sperre = new ReentrantLock(true);

  private volatile String inhaber = null;

  Schreibsperre()
  {
  }

  public static Schreibsperre die()
  {
    return EINE;
  }

  /**
   * Versucht, die Sperre zu bekommen.
   *
   * @return das Griffstueck, oder {@code null} bei Zeitueberschreitung. Kein
   *         Werfen: der Aufrufer soll daraus eine Antwort mit
   *         {@code SCHREIBZUGRIFF_BELEGT} machen, und die ist wiederholbar.
   */
  public Griff versuche(String zweck, long wartemillis) throws InterruptedException
  {
    if (sperre.tryLock(wartemillis, TimeUnit.MILLISECONDS))
    {
      if (sperre.getHoldCount() == 1)
      {
        inhaber = zweck;
      }
      return new Griff(zweck);
    }
    return null;
  }

  /** Wer die Sperre gerade haelt, oder {@code null}. Nur zur Auskunft. */
  public String inhaber()
  {
    return sperre.isLocked() ? inhaber : null;
  }

  public boolean istBelegt()
  {
    return sperre.isLocked();
  }

  /**
   * Freigabe ueber try-with-resources. Reentrant: derselbe Thread darf
   * verschachteln, ohne sich selbst auszusperren.
   */
  public final class Griff implements AutoCloseable
  {

    private final String zweck;

    private boolean offen = true;

    private Griff(String zweck)
    {
      this.zweck = zweck;
    }

    public String zweck()
    {
      return zweck;
    }

    @Override
    public void close()
    {
      if (!offen)
      {
        return; // zweimal schliessen darf nicht die Sperre eines anderen loesen
      }
      offen = false;
      if (sperre.getHoldCount() == 1)
      {
        inhaber = null;
      }
      sperre.unlock();
    }
  }
}
