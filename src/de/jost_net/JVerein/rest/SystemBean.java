package de.jost_net.JVerein.rest;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

import de.willuhn.jameica.backup.BackupEngine;
import de.willuhn.jameica.backup.BackupFile;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.jameica.webadmin.annotation.Doc;
import de.willuhn.jameica.webadmin.annotation.Path;
import de.willuhn.jameica.webadmin.rest.AutoRestBean;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;

/**
 * REST-Bean für Backups und Neustart von Jameica / Docker-Container.
 */
@Doc("Jverein: Backup und Neustart von Jameica")
public class SystemBean implements AutoRestBean
{
  @Doc(value = "Führt einen geordneten Neustart/Shutdown von Jameica durch", example = "jverein/system/restart")
  @Path("/jverein/system/restart$")
  public Object restart() throws Exception
  {
    JSONObject res = new JSONObject();
    res.put("status", "restarting");
    res.put("message", "Jameica shutdown sequence initiated. Container will restart.");

    // Trigger asynchronous shutdown in a separate thread so response can be delivered
    new Thread(new Runnable()
    {
      @Override
      public void run()
      {
        try
        {
          Thread.sleep(1000);
          // Application.shutDown() statt System.exit(0): nur so werden die
          // Plugin-Services geordnet gestoppt und die jameica.lock entfernt.
          // System.exit() als erster Aufruf war unerreichbarer Code danach -
          // exit() wirft nicht, der catch-Zweig lief nie.
          Application.shutDown();
        }
        catch (Throwable t)
        {
          Logger.error("geordneter Shutdown fehlgeschlagen, erzwinge Exit", t);
          System.exit(1);
        }
      }
    }).start();

    return res;
  }

  /**
   * Erzeugt ein Backup des Jameica-Arbeitsverzeichnisses (inkl. Datenbank und
   * jameica.messaging-Storage) über die Jameica-eigene BackupEngine.
   */
  @Doc(value = "Erzeugt ein Backup des Jameica-Arbeitsverzeichnisses", example = "jverein/system/backup")
  @Path("/jverein/system/backup$")
  public Object backup() throws Exception
  {
    if (!Application.getConfig().getUseBackup())
    {
      throw new ApplicationException("Backups sind in der Jameica-Konfiguration deaktiviert.");
    }

    CollectingMonitor monitor = new CollectingMonitor();
    File[] content = BackupEngine.doBackup(monitor, false);

    JSONObject res = new JSONObject();
    res.put("status", content == null ? "skipped" : "success");
    res.put("backupDir", Application.getConfig().getBackupDir());

    JSONArray dirs = new JSONArray();
    if (content != null)
    {
      for (File f : content)
      {
        dirs.put(f.getName());
      }
    }
    res.put("includedDirs", dirs);
    res.put("log", new JSONArray(monitor.messages));

    // Jüngstes Backup ermitteln, damit der Aufrufer die Datei benennen kann
    BackupFile[] backups = BackupEngine.getBackups(null);
    if (backups != null && backups.length > 0)
    {
      BackupFile latest = backups[backups.length - 1];
      res.put("file", latest.getFile().getName());
      res.put("size", latest.getFile().length());
    }
    return res;
  }

  /**
   * Liefert die Liste der vorhandenen Backups.
   */
  @Doc(value = "Liefert die Liste der vorhandenen Backups", example = "jverein/system/backup/list")
  @Path("/jverein/system/backup/list$")
  public Object listBackups() throws Exception
  {
    JSONArray result = new JSONArray();
    BackupFile[] backups = BackupEngine.getBackups(null);
    if (backups != null)
    {
      for (BackupFile b : backups)
      {
        JSONObject item = new JSONObject();
        item.put("file", b.getFile().getName());
        item.put("size", b.getFile().length());
        item.put("created", b.getFile().lastModified());
        result.put(item);
      }
    }
    return result;
  }

  /**
   * ProgressMonitor, der die Statusmeldungen der BackupEngine einsammelt,
   * damit sie in der REST-Antwort zurückgegeben werden können.
   */
  private static class CollectingMonitor implements ProgressMonitor
  {
    private final List<String> messages = new ArrayList<>();

    private int percent = 0;

    @Override
    public void setPercentComplete(int percent)
    {
      this.percent = percent;
    }

    @Override
    public void addPercentComplete(int percent)
    {
      this.percent += percent;
    }

    @Override
    public int getPercentComplete()
    {
      return this.percent;
    }

    @Override
    public void setStatus(int status)
    {
      // nicht relevant
    }

    @Override
    public void setStatusText(String text)
    {
      log(text);
    }

    @Override
    public void log(String msg)
    {
      if (msg != null && messages.size() < 200)
      {
        messages.add(msg);
      }
    }
  }
}
