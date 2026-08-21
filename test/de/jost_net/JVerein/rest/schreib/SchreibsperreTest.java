package de.jost_net.JVerein.rest.schreib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SchreibsperreTest
{

  @Test
  @DisplayName("Ein zweiter Thread wird abgewiesen statt zu warten")
  void zweiterWirdAbgewiesen() throws Exception
  {
    Schreibsperre s = new Schreibsperre();
    CountDownLatch haelt = new CountDownLatch(1);
    CountDownLatch weiter = new CountDownLatch(1);
    AtomicReference<Object> zweiter = new AtomicReference<>("nicht gelaufen");

    Thread t = new Thread(() -> {
      try (Schreibsperre.Griff g = s.versuche("erster", 1000))
      {
        haelt.countDown();
        weiter.await(5, TimeUnit.SECONDS);
      }
      catch (InterruptedException e)
      {
        Thread.currentThread().interrupt();
      }
    });
    t.start();
    assertTrue(haelt.await(5, TimeUnit.SECONDS));

    zweiter.set(s.versuche("zweiter", 50));
    assertNull(zweiter.get(), "solange der erste haelt, darf der zweite nichts bekommen");
    assertTrue(s.istBelegt());
    assertEquals("erster", s.inhaber());

    weiter.countDown();
    t.join(5000);
    assertFalse(s.istBelegt());
    assertNull(s.inhaber());
  }

  @Test
  @DisplayName("Nach Freigabe bekommt der naechste die Sperre")
  void nachFreigabeFrei() throws Exception
  {
    Schreibsperre s = new Schreibsperre();
    try (Schreibsperre.Griff g = s.versuche("erster", 100))
    {
      assertNotNull(g);
    }
    try (Schreibsperre.Griff g = s.versuche("zweiter", 100))
    {
      assertNotNull(g);
      assertEquals("zweiter", s.inhaber());
    }
  }

  @Test
  @DisplayName("Derselbe Thread darf verschachteln, ohne sich auszusperren")
  void reentrant() throws Exception
  {
    // Sonst blockiert sich ein Schreibvorgang selbst, sobald er einen zweiten
    // gesperrten Abschnitt betritt - ein Fehler, der erst im Betrieb auffaellt.
    Schreibsperre s = new Schreibsperre();
    try (Schreibsperre.Griff aussen = s.versuche("aussen", 100))
    {
      assertNotNull(aussen);
      try (Schreibsperre.Griff innen = s.versuche("innen", 100))
      {
        assertNotNull(innen);
        assertEquals("aussen", s.inhaber(), "der aeussere Zweck bleibt stehen");
      }
      assertTrue(s.istBelegt(), "nach dem inneren close darf die Sperre nicht frei sein");
    }
    assertFalse(s.istBelegt());
  }

  @Test
  @DisplayName("Zweimaliges Schliessen gibt nicht die Sperre eines anderen frei")
  void doppeltesSchliessen() throws Exception
  {
    Schreibsperre s = new Schreibsperre();
    Schreibsperre.Griff g = s.versuche("einer", 100);
    assertNotNull(g);
    g.close();
    g.close();
    assertFalse(s.istBelegt());

    // Wenn das zweite close durchschlagen wuerde, stuende hier ein
    // IllegalMonitorStateException oder - schlimmer - eine fremde Freigabe.
    try (Schreibsperre.Griff anderer = s.versuche("anderer", 100))
    {
      assertNotNull(anderer);
      g.close();
      assertTrue(s.istBelegt(), "die Sperre des anderen muss stehen bleiben");
    }
  }

  @Test
  @DisplayName("Unter Andrang kommt genau einer nach dem anderen durch")
  void serialisiert() throws Exception
  {
    Schreibsperre s = new Schreibsperre();
    int threads = 8;
    AtomicInteger gleichzeitig = new AtomicInteger();
    AtomicInteger hoechstwert = new AtomicInteger();
    AtomicInteger durch = new AtomicInteger();
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch fertig = new CountDownLatch(threads);

    for (int i = 0; i < threads; i++)
    {
      final int n = i;
      new Thread(() -> {
        try
        {
          start.await(5, TimeUnit.SECONDS);
          try (Schreibsperre.Griff g = s.versuche("t" + n, 5000))
          {
            if (g != null)
            {
              int jetzt = gleichzeitig.incrementAndGet();
              hoechstwert.accumulateAndGet(jetzt, Math::max);
              Thread.sleep(5);
              gleichzeitig.decrementAndGet();
              durch.incrementAndGet();
            }
          }
        }
        catch (InterruptedException e)
        {
          Thread.currentThread().interrupt();
        }
        finally
        {
          fertig.countDown();
        }
      }).start();
    }
    start.countDown();
    assertTrue(fertig.await(20, TimeUnit.SECONDS));

    assertEquals(1, hoechstwert.get(), "nie zwei gleichzeitig im gesperrten Abschnitt");
    assertEquals(threads, durch.get(), "bei ausreichender Wartezeit kommt jeder durch");
  }
}
