package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.inputmethod.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Separate instrumentation APK. Only accepts a packaged synthetic 16 kHz PCM test. */
public final class LocalCheck extends Instrumentation {
  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    start();
  }

  @Override
  public void onStart() {
    Bundle out = new Bundle();
    try {
      Context c = getTargetContext();
      if (!Models.ready(c)) {
        File source = Models.staged(c);
        if (source == null || !source.isFile()) throw new IOException("Missing model ZIP");
        try (InputStream input = new FileInputStream(source)) {
          Models.install(c, input);
        }
        if (!Models.ready(c)) throw new IOException("Incomplete import");
        source.delete();
      }
      boolean enabled = false;
      for (InputMethodInfo i :
          c.getSystemService(InputMethodManager.class).getEnabledInputMethodList())
        if (i.getPackageName().equals(c.getPackageName())) enabled = true;
      out.putBoolean("imeEnabled", enabled);
      out.putBoolean(
          "micGranted", c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == 0);
      out.putBoolean(
          "internetDenied", c.checkSelfPermission(android.Manifest.permission.INTERNET) != 0);
      try (InputStream in = getContext().getAssets().open("medidicte-test.pcm");
          ByteArrayOutputStream data = new ByteArrayOutputStream()) {
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) != -1; ) data.write(b, 0, n);
        short[] pcm = new short[data.size() / 2];
        ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        long t = SystemClock.elapsedRealtime();
        try (Engine e = new Engine(Models.dir(c))) {
          out.putLong("load_ms", SystemClock.elapsedRealtime() - t);
          t = SystemClock.elapsedRealtime();
          String s = e.transcribe(pcm, pcm.length);
          out.putLong("decode_ms", SystemClock.elapsedRealtime() - t);
          out.putString("synthetic", s);
          String lower = s.toLowerCase(Locale.FRENCH);
          for (String term :
              new String[] {
                "apixaban", "thrombose", "dyspnée", "créatininémie", "125", "millimoles"
              }) if (!lower.contains(term)) throw new AssertionError(term);
          if (!e.transcribe(new short[16000], 16000).isEmpty()) throw new AssertionError("silence");
          KeyboardCheck.verify(this);
          out.putString("cancelPasswordSelectionLockAndCursor", "PASS");
        }
      }
      if (Arrays.asList(getContext().getAssets().list("")).contains("observation.pcm")) {
        try (InputStream in = getContext().getAssets().open("observation.pcm");
            ByteArrayOutputStream data = new ByteArrayOutputStream()) {
          byte[] b = new byte[16384];
          for (int n; (n = in.read(b)) != -1; ) data.write(b, 0, n);
          short[] pcm = new short[data.size() / 2];
          ByteBuffer.wrap(data.toByteArray())
              .order(ByteOrder.LITTLE_ENDIAN)
              .asShortBuffer()
              .get(pcm);
          out.putLong("sample_ms", pcm.length * 1000L / Engine.RATE);
          KeyboardCheck.verifyContinuous(this, pcm, out);
        }
      }
      out.putString("result", "PASS");
      finish(Activity.RESULT_OK, out);
    } catch (Throwable e) {
      out.putString("error", android.util.Log.getStackTraceString(e));
      finish(Activity.RESULT_CANCELED, out);
    }
  }
}
