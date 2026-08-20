package de.jost_net.JVerein.rest.sql;

import java.util.List;

/**
 * Ein fertiges SQL-Statement mit seinen Bind-Parametern in Reihenfolge.
 * <p>
 * Die Abfrage-Erzeuger dieses Pakets liefern immer dieses Paar und fuehren
 * selbst nichts aus. Dadurch ist das erzeugte Statement ohne Datenbank und ohne
 * Jameica pruefbar - und ein Aufrufer kann es sich ueber die
 * Erklaerungs-Endpunkte ansehen, bevor er die Abfrage stellt.
 * <p>
 * Werte gehoeren ausnahmslos in {@code parameter}, nie in {@code sql}.
 */
public record Abfrage(String sql, List<Object> parameter)
{

  public Abfrage
  {
    parameter = List.copyOf(parameter);
  }

  public static Abfrage ohneParameter(String sql)
  {
    return new Abfrage(sql, List.of());
  }
}
