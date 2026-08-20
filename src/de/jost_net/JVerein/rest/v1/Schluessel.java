package de.jost_net.JVerein.rest.v1;

import java.util.List;
import java.util.Map;

import de.jost_net.JVerein.rest.api.Schluesselkatalog;
import de.willuhn.logging.Logger;

/**
 * Duenne Huelle um {@link Schluesselkatalog}: liest das Verzeichnis und schreibt
 * die Hinweise ins Log.
 * <p>
 * Die Trennung besteht, damit das Lesen selbst ohne Jameica pruefbar ist - es
 * ist die Stelle, an der sich Aenderungen an JVerein zuerst bemerkbar machen.
 * Siehe {@link Schluesselkatalog} zur Begruendung des Verfahrens.
 */
final class Schluessel
{

  private Schluessel()
  {
  }

  static List<Map<String, Object>> katalog(Class<?> klasse)
  {
    Schluesselkatalog.Ergebnis e = Schluesselkatalog.lies(klasse);
    e.hinweise().forEach(h -> Logger.warn("jverein.rest: " + h));
    return e.eintraege();
  }

  static int wert(Class<?> klasse, String feld, int ersatz)
  {
    return Schluesselkatalog.wert(klasse, feld, ersatz);
  }
}
