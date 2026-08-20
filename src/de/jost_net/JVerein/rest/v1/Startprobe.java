package de.jost_net.JVerein.rest.v1;

import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.messaging.SystemMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;

/**
 * Faehrt die Schema-Probe, sobald Jameica vollstaendig gestartet ist.
 * <p>
 * Warum ueber eine Nachricht und nicht direkt in {@code Plugin.init()}: dort
 * gibt es die Service-Factory noch nicht, ein DB-Zugriff waere zu frueh. Die
 * Nachricht {@link SystemMessage#SYSTEM_STARTED} kommt, wenn alles steht.
 * <p>
 * Einschraenkung, die man kennen muss: Jameica verschickt diese Nachricht nur im
 * Serverbetrieb, nicht in der Oberflaeche. Das ist hier verkraftbar, weil die
 * Probe ohnehin spaetestens beim ersten Zugriff auf die v1-API laeuft - im
 * Serverbetrieb, also dort wo diese Schnittstelle ihren Zweck hat, steht das
 * Ergebnis schon vorher im Log.
 */
public final class Startprobe implements MessageConsumer
{

  private Startprobe()
  {
  }

  public static void anmelden()
  {
    try
    {
      Application.getMessagingFactory().registerMessageConsumer(new Startprobe());
    }
    catch (Exception e)
    {
      // Ohne Zuhoerer laeuft die Probe eben beim ersten Zugriff. Kein Grund,
      // den Start des Plugins scheitern zu lassen.
      Logger.warn("jverein.rest: Schema-Probe konnte nicht angemeldet werden: "
          + e.getMessage());
    }
  }

  @Override
  public Class<?>[] getExpectedMessageTypes()
  {
    return new Class<?>[] { SystemMessage.class };
  }

  @Override
  public void handleMessage(Message message)
  {
    if (message instanceof SystemMessage s
        && s.getStatusCode() == SystemMessage.SYSTEM_STARTED)
    {
      Schemapruefer.beimStart();
    }
  }

  /**
   * Nein - die Anmeldung erfolgt ausdruecklich in {@code Plugin.init()}. Bei
   * automatischer Anmeldung haengt der Zeitpunkt daran, wann Jameica die
   * Klassen durchsucht, und das ist genau die Art von Unbestimmtheit, die man
   * beim Start nicht braucht.
   */
  @Override
  public boolean autoRegister()
  {
    return false;
  }
}
