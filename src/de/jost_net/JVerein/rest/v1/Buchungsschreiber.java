package de.jost_net.JVerein.rest.v1;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import de.jost_net.JVerein.Einstellungen;
import de.jost_net.JVerein.rest.schreib.BuchungEingabe;
import de.jost_net.JVerein.rmi.Buchung;
import de.jost_net.JVerein.rmi.Konto;

/**
 * Uebertraegt eine {@link BuchungEingabe} auf ein Fachobjekt {@code Buchung}.
 * <p>
 * Geschrieben wird ausschliesslich ueber das Fachobjekt, nie per SQL. Nur so
 * laufen {@code plausi()}, die Abschlusssperre und die Aufraeumarbeiten mit, die
 * JVerein an {@code store()} und {@code delete()} haengt - {@code delete()}
 * entfernt zum Beispiel auch die angehaengten Belege aus dem Archiv. Ein
 * UPDATE-Statement waere schneller und in einer Buchhaltung falsch.
 * <p>
 * Nur angegebene Felder werden uebertragen. {@code null} heisst "nicht
 * angegeben", nicht "leeren" - sonst wuerde eine Aenderung an einem Feld alle
 * anderen loeschen. Wer ein Textfeld leeren will, gibt eine leere Zeichenkette.
 */
final class Buchungsschreiber
{

  private Buchungsschreiber()
  {
  }

  static Buchung neu() throws Exception
  {
    return Einstellungen.getDBService().createObject(Buchung.class, null);
  }

  static Buchung lade(String id) throws Exception
  {
    return Einstellungen.getDBService().createObject(Buchung.class, id);
  }

  /**
   * Uebertraegt die angegebenen Felder.
   *
   * @param istNeu
   *          bei einer neuen Buchung wird der Betrag auch dann gesetzt, wenn er
   *          0,00 ist; bei einer Aenderung bleibt ein nicht angegebener Betrag
   *          unberuehrt.
   */
  static void uebernimm(Buchung b, BuchungEingabe e, boolean istNeu) throws Exception
  {
    if (e == null)
    {
      return;
    }
    if (e.kontoId() != null)
    {
      b.setKonto(Einstellungen.getDBService().createObject(Konto.class,
          String.valueOf(e.kontoId())));
    }
    if (e.datum() != null)
    {
      b.setDatum(java.sql.Date.valueOf(e.datum()));
    }
    if (e.betrag() != null)
    {
      b.setBetrag(e.betrag().doubleValue());
    }
    else if (istNeu)
    {
      b.setBetragNull();
    }
    if (e.zweck() != null)
    {
      b.setZweck(e.zweck());
    }
    if (e.name() != null)
    {
      b.setName(e.name());
    }
    if (e.buchungsartId() != null)
    {
      b.setBuchungsartId(e.buchungsartId());
    }
    if (e.buchungsklasseId() != null)
    {
      b.setBuchungsklasseId(e.buchungsklasseId());
    }
    if (e.projektId() != null)
    {
      b.setProjektID(e.projektId());
    }
    if (e.kommentar() != null)
    {
      b.setKommentar(e.kommentar());
    }
    if (e.art() != null)
    {
      b.setArt(e.art());
    }
    if (e.auszugsnummer() != null)
    {
      b.setAuszugsnummer(e.auszugsnummer());
    }
    if (e.blattnummer() != null)
    {
      b.setBlattnummer(e.blattnummer());
    }
    if (e.geprueft() != null)
    {
      b.setGeprueft(e.geprueft());
    }
    if (e.iban() != null)
    {
      b.setIban(e.iban());
    }
  }

  /**
   * Kurzfassung einer Buchung fuer die Antwort - genug, damit der Aufrufer
   * erkennt, was entstanden ist, ohne eine zweite Abfrage.
   */
  static Map<String, Object> kurz(Buchung b) throws Exception
  {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", b.getID() == null ? null : Long.valueOf(b.getID()));
    m.put("datum", b.getDatum() == null ? null
        : new java.sql.Date(b.getDatum().getTime()).toLocalDate().toString());
    m.put("betrag", b.getBetrag() == null ? null : BigDecimal.valueOf(b.getBetrag()));
    m.put("zweck", b.getZweck());
    m.put("konto_id", b.getKonto() == null ? null : Long.valueOf(b.getKonto().getID()));
    m.put("buchungsart_id", b.getBuchungsartId());
    m.put("buchungsklasse_id", b.getBuchungsklasseId());
    m.put("splitid", b.getSplitId());
    m.put("splittyp", b.getSplitTyp());
    return m;
  }
}
