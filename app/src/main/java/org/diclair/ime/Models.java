package org.diclair.ime;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

/** The only writer is WORKER. Only complete, verified bundles become visible to the IME. */
final class Models {
  static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
  static final Handler MAIN = new Handler(Looper.getMainLooper());
  static final String BUNDLE = "MediDicte-UltiMed-v2.1.zip";
  static volatile int importing = -1;
  static volatile String status = "";
  private static Engine cached;
  private static final Runnable expire = () -> WORKER.execute(Models::unload);

  static File dir(Context c) {
    return new File(c.getNoBackupFilesDir(), "ultimed-2.1");
  }

  static boolean ready(Context c) {
    File d = dir(c);
    for (int i = 0; i < Engine.FILES.length; i++)
      if (new File(d, Engine.FILES[i]).length() != Engine.SIZES[i]) return false;
    return new File(d, "ok").isFile();
  }

  static File staged(Context c) {
    File ext = c.getExternalFilesDir(null);
    return ext == null ? null : new File(ext, BUNDLE);
  }

  static void unload() {
    if (cached != null) cached.close();
    cached = null;
  }

  static Engine engine(Context c) throws Exception {
    MAIN.removeCallbacks(expire);
    try {
      if (cached == null) cached = new Engine(dir(c));
      return cached;
    } finally {
      MAIN.postDelayed(expire, 180000);
    }
  }

  static synchronized void ensureBundle(Context context) {
    if (ready(context) || importing!=-1 || !status.isEmpty()) return;
    Context c=context.getApplicationContext();
    importing=0;
    WORKER.execute(()->{
      try(InputStream in=c.getAssets().open(BUNDLE,android.content.res.AssetManager.ACCESS_STREAMING)){
        install(c,in);
        status="Modèle vérifié";
      }catch(Exception|OutOfMemoryError problem){
        status="Vérifie l’espace libre pour le modèle vocal.";
      }finally{importing=-1;}
    });
  }

  static synchronized void start(Context context, Uri uri) {
    if (importing != -1 || ready(context)) return;
    Context c = context.getApplicationContext();
    status = "";
    importing = 0;
    WORKER.execute(
        () -> {
          File local = staged(c);
          try (InputStream stream =
              uri != null
                  ? c.getContentResolver().openInputStream(uri)
                  : new FileInputStream(local)) {
            if (stream == null) throw new IOException();
            install(c, stream);
            if (uri == null && local != null) local.delete();
            status = "Modèle vérifié";
          } catch (Exception e) {
            status = "Import impossible. Vérifie le fichier ZIP et l’espace disponible (700 Mo).";
          } finally {
            importing = -1;
          }
        });
  }

  private static void clean(File dir) throws IOException {
    if (!dir.exists()) return;
    for (String name : Engine.FILES) new File(dir, name).delete();
    new File(dir, "ok").delete();
    if (!dir.delete()) throw new IOException("Répertoire non vide");
  }

  static void install(Context c, InputStream input) throws Exception {
    File dest = dir(c), stage = new File(c.getNoBackupFilesDir(), "pending");
    clean(stage);
    if (!stage.mkdir()) throw new IOException();
    boolean[] seen = new boolean[4];
    byte[] b = new byte[128 * 1024];
    long read = 0;
    try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(input, 262144))) {
      int entries = 0;
      for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
        if (++entries > 8) throw new IOException();
        String name = e.getName();
        if (name.equals("config.json") || name.equals("NOTICE.txt")) {
          int bytes = 0;
          for (int n; (n = zip.read(b)) != -1; ) if ((bytes += n) > 100000) throw new IOException();
          continue;
        }
        int i = Arrays.asList(Engine.FILES).indexOf(name);
        if (i < 0 || seen[i]) throw new IOException();
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        long bytes = 0;
        try (OutputStream out =
            new BufferedOutputStream(
                new FileOutputStream(new File(stage, Engine.FILES[i])), 262144)) {
          for (int n; (n = zip.read(b)) != -1; ) {
            if ((bytes += n) > Engine.SIZES[i]) throw new IOException();
            hash.update(b, 0, n);
            out.write(b, 0, n);
            read += n;
            importing = (int) (read * 100L / 667868785L);
          }
        }
        StringBuilder hex = new StringBuilder();
        for (byte x : hash.digest()) hex.append(String.format(Locale.ROOT, "%02x", x & 255));
        if (bytes != Engine.SIZES[i] || !Engine.SHA[i].contentEquals(hex)) throw new IOException();
        seen[i] = true;
      }
      for (boolean value : seen) if (!value) throw new IOException();
      if (!new File(stage, "ok").createNewFile()) throw new IOException();
      if (ready(c)) return;
      clean(dest);
      if (!stage.renameTo(dest)) throw new IOException();
    } finally {
      clean(stage);
    }
  }
}
