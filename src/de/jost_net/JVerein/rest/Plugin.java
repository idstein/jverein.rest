package de.jost_net.JVerein.rest;

import de.jost_net.JVerein.rest.v1.Startprobe;
import de.willuhn.jameica.plugin.AbstractPlugin;
import de.willuhn.util.ApplicationException;

/**
 * Plugin-Container.
 */
public class Plugin extends AbstractPlugin
{

  /**
   * Hier wird bewusst nicht auf die Datenbank zugegriffen.
   * <p>
   * Zu diesem Zeitpunkt gibt es die Service-Factory noch nicht - JVerein baut
   * sich in seinem eigenen {@code init()} deshalb eine eigene Instanz des
   * DB-Service und stoppt sie wieder. Das nachzumachen hiesse, an der einen
   * geteilten Connection zu ruetteln, bevor irgendjemand sie braucht.
   * <p>
   * Angemeldet wird nur ein Zuhoerer, der die Schema-Probe faehrt, sobald das
   * System oben ist.
   */
  @Override
  public void init() throws ApplicationException
  {
    Startprobe.anmelden();
  }
}
