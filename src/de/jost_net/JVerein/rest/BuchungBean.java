package de.jost_net.JVerein.rest;

import java.io.InputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import de.jost_net.JVerein.Einstellungen;
import de.jost_net.JVerein.rest.util.JsonUtil;
import de.jost_net.JVerein.rmi.Buchung;
import de.jost_net.JVerein.rmi.BuchungDokument;
import de.jost_net.JVerein.rmi.Jahresabschluss;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.messaging.QueryMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.annotation.Request;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;
import de.willuhn.util.ApplicationException;

/**
 * REST-Bean zum Zugriff auf Buchungen und Anhänge (PDF/Bilder).
 */
@Doc("Jverein: Liefert Informationen über Buchungen und verwaltet Beleg-Anhänge (PDF/Bilder)")
public class BuchungBean implements AutoRestBean
{
  @Request
  private HttpServletRequest request = null;

  private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");

  /**
   * Channel-Prefix im jameica.messaging-Storage, identisch zur JVerein-GUI.
   * Der Storage escaped Channel-Namen: '/' wird entfernt, '.' wird zum
   * Verzeichnistrenner. "buchungen.123" landet also unter "buchungen/123".
   */
  private static final String STORAGE_CHANNEL_PREFIX = "buchungen.";

  /**
   * Liefert alle Buchungen.
   */
  @Doc(value = "Liefert eine Liste der Buchungen im JSON-Format", example = "jverein/buchung/list")
  @Path("/jverein/buchung/list$")
  public Object getBuchungen() throws Exception
  {
    return JsonUtil.toJson(Einstellungen.getDBService().createList(Buchung.class));
  }

  /**
   * Liefert eine einzelne Buchung.
   */
  @Doc(value = "Liefert eine Buchung im JSON-Format", example = "jverein/buchung/123")
  @Path("/jverein/buchung/([0-9]{1,8})$")
  public Object getBuchung(String id) throws Exception
  {
    Buchung b = (Buchung) Einstellungen.getDBService().createObject(Buchung.class, id);
    return JsonUtil.toJson(b);
  }

  /**
   * Liefert alle Anhänge/Dokumente einer Buchung.
   */
  @Doc(value = "Liefert die Liste der Anhänge (PDFs/Bilder) einer Buchung", example = "jverein/buchung/123/attachment/list")
  @Path("/jverein/buchung/([0-9]{1,8})/attachment/list$")
  public Object getAttachments(String buchungId) throws Exception
  {
    DBIterator list = Einstellungen.getDBService().createList(BuchungDokument.class);
    list.addFilter("referenz = ?", new Object[] { Long.valueOf(buchungId) });
    
    JSONArray resultList = new JSONArray();
    while (list.hasNext())
    {
      BuchungDokument dok = (BuchungDokument) list.next();
      JSONObject item = JsonUtil.toJson(dok);
      item.put("meta", new JSONObject(readMeta(dok.getUUID())));
      resultList.put(item);
    }
    return resultList;
  }

  /**
   * Liefert alle Anhänge aller Buchungen in einem Rutsch (ohne Storage-Metadaten,
   * damit die Abfrage ohne rekursive Storage-Suche auskommt). Für Wartung/Abgleich.
   */
  @Doc(value = "Liefert alle Buchungs-Anhänge (ohne Storage-Metadaten)", example = "jverein/buchung/attachment/list")
  @Path("/jverein/buchung/attachment/list$")
  public Object getAllAttachments() throws Exception
  {
    DBIterator list = Einstellungen.getDBService().createList(BuchungDokument.class);
    JSONArray resultList = new JSONArray();
    while (list.hasNext())
    {
      BuchungDokument dok = (BuchungDokument) list.next();
      JSONObject item = new JSONObject();
      item.put("id", dok.getID());
      item.put("referenz", dok.getReferenz());
      item.put("uuid", dok.getUUID());
      item.put("bemerkung", dok.getBemerkung());
      item.put("datum", dok.getDatum() == null ? JSONObject.NULL : DATE_FORMAT.format(dok.getDatum()));
      resultList.put(item);
    }
    return resultList;
  }

  /**
   * Lädt ein neues Dokument (PDF/Bild) mit Metadaten hoch und verknüpft es mit der Buchung.
   */
  @Doc(value = "Lädt ein Dokument (PDF/Bild) hoch und verknüpft es mit der Buchung.",
      example = "jverein/buchung/123/attachment/upload")
  @Path("/jverein/buchung/([0-9]{1,8})/attachment/upload$")
  public Object uploadAttachment(String buchungId) throws Exception
  {
    Buchung b = (Buchung) Einstellungen.getDBService().createObject(Buchung.class, buchungId);

    JSONObject json = getParsedBodyJson();
    if (json == null)
    {
      throw new IllegalArgumentException("Ungültiger oder fehlender JSON-Request-Body.");
    }

    boolean overrideClosedCheck = json.optBoolean("allowClosedYear", false) || json.optBoolean("force", false);
    if (!overrideClosedCheck)
    {
      checkBuchungNotAbgeschlossen(b);
    }

    String filename = json.optString("filename", null);
    String base64Content = json.optString("data", null);
    if (filename == null || filename.length() == 0 || base64Content == null || base64Content.length() == 0)
    {
      throw new IllegalArgumentException("Parameter 'filename' und 'data' (Base64) sind erforderlich.");
    }

    byte[] content = Base64.getDecoder().decode(base64Content);
    String sha256 = sha256Hex(content);

    // 1. Idempotenz: identischer Inhalt an derselben Buchung wird nicht erneut gespeichert.
    if (!json.optBoolean("allowDuplicate", false))
    {
      BuchungDokument existing = findByHash(buchungId, sha256);
      if (existing != null)
      {
        JSONObject dup = new JSONObject();
        dup.put("status", "duplicate");
        dup.put("buchungId", buchungId);
        dup.put("documentId", existing.getID());
        dup.put("uuid", existing.getUUID());
        dup.put("filename", filename);
        dup.put("sha256", sha256);
        return dup;
      }
    }

    // 2. Speichere Datei im jameica.messaging Storage. Channel wie in der JVerein-GUI
    // (DokumentControl): "buchungen/<referenz>".
    QueryMessage putMsg = new QueryMessage(STORAGE_CHANNEL_PREFIX + buchungId, content);
    Application.getMessagingFactory().getMessagingQueue("jameica.messaging.put").sendSyncMessage(putMsg);

    String uuid = (String) putMsg.getData();
    if (uuid == null || uuid.length() == 0)
    {
      throw new IllegalStateException("Fehler beim Erzeugen der Dokumenten-UUID im Messaging-Storage.");
    }

    // 3. Speichere Metadaten (enthält den vollen Dateinamen für DokumentShowAction/FileViewer).
    // Achtung: der Storage legt die Metadaten via java.util.Properties.store() ab - alle Werte
    // müssen Strings sein, sonst schlägt der Write mit einer ClassCastException fehl und die
    // .properties-Datei bleibt leer (DokumentShowAction öffnet dann "/tmp/null").
    // 'created' und 'filesize' setzt der Storage selbst.
    try
    {
      Map<String, String> metadata = new HashMap<>();
      metadata.put("filename", filename);
      metadata.put("sha256", sha256);
      if (json.has("description")) metadata.put("description", json.getString("description"));
      if (json.has("category")) metadata.put("category", json.getString("category"));
      if (json.has("receiptDate")) metadata.put("receiptDate", json.getString("receiptDate"));

      QueryMessage metaMsg = new QueryMessage(uuid, metadata);
      Application.getMessagingFactory().getMessagingQueue("jameica.messaging.putmeta").sendSyncMessage(metaMsg);

      String storedName = readMeta(uuid).get("filename");
      if (!filename.equals(storedName))
      {
        throw new IllegalStateException("Metadaten wurden nicht übernommen (filename=" + storedName + ").");
      }
    }
    catch (Exception e)
    {
      // Ohne Metadaten ist das Dokument in der GUI nicht brauchbar - Upload zurückrollen.
      deleteFromStorage(uuid);
      throw new ApplicationException("Fehler beim Speichern der Dokument-Metadaten: " + e.getMessage());
    }

    // 4. Truncate bemerkung auf max 50 Zeichen für H2 BUCHUNGDOKUMENT.BEMERKUNG VARCHAR(50)
    String bemerkung = filename;
    if (bemerkung.length() > 50)
    {
      bemerkung = bemerkung.substring(0, 50);
    }

    // Erstelle JVerein BuchungDokument DB-Eintrag mit der generierten Storage-UUID
    BuchungDokument dok = (BuchungDokument) Einstellungen.getDBService().createObject(BuchungDokument.class, null);
    dok.setReferenz(Long.valueOf(buchungId));
    dok.setDatum(new Date());
    dok.setBemerkung(bemerkung);
    dok.setUUID(uuid);
    try
    {
      dok.store();
    }
    catch (Exception e)
    {
      deleteFromStorage(uuid);
      throw e;
    }

    JSONObject response = new JSONObject();
    response.put("status", "success");
    response.put("buchungId", buchungId);
    response.put("documentId", dok.getID());
    response.put("uuid", uuid);
    response.put("filename", filename);
    response.put("sha256", sha256);
    response.put("allowClosedYear", overrideClosedCheck);
    response.put("createdAt", DATE_FORMAT.format(new Date()));
    return response;
  }

  /**
   * Löscht einen Anhang einer Buchung.
   */
  @Doc(value = "Löscht einen Anhang einer Buchung", example = "jverein/buchung/123/attachment/456/delete")
  @Path("/jverein/buchung/([0-9]{1,8})/attachment/([0-9]{1,8})/delete$")
  public Object deleteAttachment(String buchungId, String docId) throws Exception
  {
    Buchung b = (Buchung) Einstellungen.getDBService().createObject(Buchung.class, buchungId);

    JSONObject json = getParsedBodyJson();
    boolean overrideClosedCheck = json != null && (json.optBoolean("allowClosedYear", false) || json.optBoolean("force", false));
    if (!overrideClosedCheck)
    {
      checkBuchungNotAbgeschlossen(b);
    }

    BuchungDokument dok = (BuchungDokument) Einstellungen.getDBService().createObject(BuchungDokument.class, docId);
    if (dok != null && dok.getReferenz() != null
        && !dok.getReferenz().equals(Long.valueOf(buchungId)))
    {
      throw new ApplicationException("Dokument " + docId + " gehört nicht zu Buchung " + buchungId + ".");
    }

    if (dok != null)
    {
      // Best effort: bei Altlasten zeigt die UUID auf ein Verzeichnis statt auf eine Datei,
      // dann schlägt das Löschen im Storage fehl. Der DB-Eintrag muss trotzdem weg.
      deleteFromStorage(dok.getUUID());
      dok.delete();
    }

    JSONObject response = new JSONObject();
    response.put("status", "deleted");
    response.put("docId", docId);
    return response;
  }

  /**
   * Liest die Metadaten eines Dokuments aus dem jameica.messaging-Storage.
   * Liefert eine leere Map, wenn keine Metadaten vorhanden sind.
   */
  private Map<String, String> readMeta(String uuid)
  {
    Map<String, String> result = new HashMap<>();
    if (uuid == null || uuid.length() == 0)
    {
      return result;
    }
    try
    {
      QueryMessage msg = new QueryMessage(uuid, null);
      Application.getMessagingFactory().getMessagingQueue("jameica.messaging.getmeta").sendSyncMessage(msg);
      Object data = msg.getData();
      if (data instanceof Map)
      {
        for (Map.Entry<?, ?> e : ((Map<?, ?>) data).entrySet())
        {
          if (e.getKey() != null && e.getValue() != null)
          {
            result.put(e.getKey().toString(), e.getValue().toString());
          }
        }
      }
    }
    catch (Exception e)
    {
      // keine Metadaten vorhanden
    }
    return result;
  }

  /**
   * Sucht ein bereits an dieser Buchung hängendes Dokument mit identischem Inhalt.
   */
  private BuchungDokument findByHash(String buchungId, String sha256) throws Exception
  {
    DBIterator list = Einstellungen.getDBService().createList(BuchungDokument.class);
    list.addFilter("referenz = ?", new Object[] { Long.valueOf(buchungId) });
    while (list.hasNext())
    {
      BuchungDokument dok = (BuchungDokument) list.next();
      if (sha256.equals(readMeta(dok.getUUID()).get("sha256")))
      {
        return dok;
      }
    }
    return null;
  }

  /**
   * Entfernt eine Datei aus dem Storage (Rollback bei fehlgeschlagenem Upload).
   */
  private void deleteFromStorage(String uuid)
  {
    try
    {
      QueryMessage msg = new QueryMessage(uuid, null);
      Application.getMessagingFactory().getMessagingQueue("jameica.messaging.del").sendSyncMessage(msg);
    }
    catch (Exception e)
    {
      // best effort
    }
  }

  private static String sha256Hex(byte[] content) throws Exception
  {
    byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
    StringBuilder sb = new StringBuilder(digest.length * 2);
    for (byte b : digest)
    {
      sb.append(Character.forDigit((b >> 4) & 0xF, 16));
      sb.append(Character.forDigit(b & 0xF, 16));
    }
    return sb.toString();
  }

  /**
   * Prüfung, ob die Buchung durch einen Jahresabschluss gesperrt ist.
   */
  private void checkBuchungNotAbgeschlossen(Buchung buchung) throws ApplicationException, Exception
  {
    if (buchung == null)
    {
      throw new ApplicationException("Buchung nicht gefunden.");
    }

    Date datum = buchung.getDatum();
    DBIterator jaList = Einstellungen.getDBService().createList(Jahresabschluss.class);
    jaList.setOrder("ORDER BY bis DESC");

    if (jaList.hasNext())
    {
      Jahresabschluss ja = (Jahresabschluss) jaList.next();
      if (ja != null && ja.getBis() != null && datum != null && !datum.after(ja.getBis()))
      {
        throw new ApplicationException("Buchung vom " + DATE_FORMAT.format(datum)
            + " ist durch den Jahresabschluss bis " + DATE_FORMAT.format(ja.getBis())
            + " gesperrt und kann nicht verändert werden.");
      }
    }
  }

  private JSONObject getParsedBodyJson()
  {
    if (request == null)
    {
      return null;
    }
    try
    {
      Object attr = request.getAttribute("parsed_json_body");
      if (attr instanceof JSONObject)
      {
        return (JSONObject) attr;
      }
      try (InputStream is = request.getInputStream())
      {
        byte[] bytes = is.readAllBytes();
        if (bytes.length > 0)
        {
          JSONObject json = new JSONObject(new String(bytes, "UTF-8"));
          request.setAttribute("parsed_json_body", json);
          return json;
        }
      }
    }
    catch (Exception e)
    {
      // ignore
    }
    return null;
  }
}
