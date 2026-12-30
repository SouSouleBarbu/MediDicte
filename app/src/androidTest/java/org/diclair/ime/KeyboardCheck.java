package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Render the actual IME into an off-screen view, with a private test editor and no mic. */
final class KeyboardCheck extends DictationService {
  final EditorInfo info = new EditorInfo();
  final Dialog dialog;
  final BaseInputConnection editor;
  final View root;

  KeyboardCheck(Context c) {
    attachBaseContext(c);
    dialog = new Dialog(c);
    info.inputType = 1;
    info.initialSelStart = info.initialSelEnd = 0;
    editor = new BaseInputConnection(new EditText(c), true);
    root = onCreateInputView();
    onStartInput(info, false);
    onStartInputView(info, false);
  }

  @Override
  public Dialog getWindow() {
    return dialog;
  }

  @Override
  public EditorInfo getCurrentInputEditorInfo() {
    return info;
  }

  @Override
  public InputConnection getCurrentInputConnection() {
    return editor;
  }

  private short[] recording;
  final CountDownLatch endOfSpeech = new CountDownLatch(1);
  final CountDownLatch stopPressed = new CountDownLatch(1);

  @Override
  Input microphone() {
    if (recording == null) throw new AssertionError("This test never records from the device");
    return new Input() {
      int at;
      final long begin = SystemClock.elapsedRealtime();

      public int read(short[] dst) {
        if (at == recording.length) {
          endOfSpeech.countDown();
          try {
            if (!stopPressed.await(10, TimeUnit.SECONDS)) throw new IllegalStateException();
          } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
          }
          Arrays.fill(dst, (short) 0);
          return 320;
        }
        int n = Math.min(dst.length, recording.length - at);
        System.arraycopy(recording, at, dst, 0, n);
        at += n;
        long remaining = begin + at * 1000L / Engine.RATE - SystemClock.elapsedRealtime();
        if (remaining > 0) SystemClock.sleep(remaining);
        return n;
      }

      public void close() {}
    };
  }

  static void verifyContinuous(Instrumentation test, short[] pcm, Bundle out) throws Exception {
    AtomicReference<Throwable> error = new AtomicReference<>();
    AtomicReference<KeyboardCheck> instance = new AtomicReference<>();
    test.runOnMainSync(
        () -> {
          try {
            KeyboardCheck k = new KeyboardCheck(test.getTargetContext());
            instance.set(k);
            k.recording = pcm;
            ((Button) k.field("primary").get(k)).performClick();
          } catch (Throwable e) {
            error.set(e);
          }
        });
    if (error.get() != null) throw new Exception(error.get());
    KeyboardCheck k = instance.get();
    if (!k.endOfSpeech.await(120, TimeUnit.SECONDS))
      throw new AssertionError("Capture stopped too early");
    long stopped = SystemClock.elapsedRealtime();
    test.runOnMainSync(
        () -> {
          try {
            Button stop = (Button) k.field("primary").get(k);
            if (!"Terminer".contentEquals(stop.getText()))
              throw new AssertionError("Recorder not running");
            if (k.editor.getEditable().length() != 0)
              throw new AssertionError("Unexpected auto-insert");
            String live = ((TextView) k.field("message").get(k)).getText().toString();
            if (!live.toLowerCase(Locale.FRENCH).contains("patient")
                && !live.contains("examen")
                && !live.contains("pupilles")) throw new AssertionError("Missing live text");
            out.putString(
                "timeOnScreen", ((TextView) k.field("badge").get(k)).getText().toString());
            k.capture(test, "live");
            stop.performClick();
          } catch (Throwable e) {
            error.set(e);
          } finally {
            k.stopPressed.countDown();
          }
        });
    if (error.get() != null) throw new Exception(error.get());
    CountDownLatch reviewed = new CountDownLatch(1);
    Handler main = new Handler(Looper.getMainLooper());
    main.post(
        new Runnable() {
          public void run() {
            try {
              Button insert = (Button) k.field("primary").get(k);
              if (!"Insérer".contentEquals(insert.getText())) {
                if (SystemClock.elapsedRealtime() - stopped > 30000)
                  throw new AssertionError("No final review");
                main.postDelayed(this, 100);
                return;
              }
              String text = (String) k.field("draft").get(k);
              out.putLong("final_ms", SystemClock.elapsedRealtime() - stopped);
              out.putString("continuous", text);
              String check = text.toLowerCase(Locale.FRENCH);
              int last = -1;
              for (String word :
                  new String[] {
                    "début",
                    "apixaban",
                    "fauteuil",
                    "pupilles",
                    "abdomen",
                    "créatininémie",
                    "transport",
                    "famille",
                    "fin de"
                  }) {
                int pos = check.indexOf(word);
                if (pos <= last || check.lastIndexOf(word) != pos)
                  throw new AssertionError("Missing, repeated or out of order: " + word);
                last = pos;
              }
              if (check.contains("non transcrit")) throw new AssertionError("Incomplete dictation");
              if (k.editor.getEditable().length() != 0) throw new AssertionError("Auto-inserted");
              k.capture(test, "longreview");
              insert.performClick();
              if (!text.contentEquals(k.editor.getEditable()))
                throw new AssertionError("Incomplete insertion");
              out.putInt("insertedChars", text.length());
              out.putString("continuousInsertion", "PASS");
            } catch (Throwable t) {
              error.set(t);
            }
            reviewed.countDown();
          }
        });
    if (!reviewed.await(35, TimeUnit.SECONDS)) throw new AssertionError("Review timeout");
    if (error.get() != null) throw new Exception(error.get());
  }

  private void capture(Instrumentation test, String name) throws Exception {
    int width = getResources().getDisplayMetrics().widthPixels;
    root.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    root.layout(0, 0, width, root.getMeasuredHeight());
    Bitmap bm = Bitmap.createBitmap(width, root.getMeasuredHeight(), Bitmap.Config.ARGB_8888);
    bm.eraseColor(Ui.PAPER);
    root.draw(new Canvas(bm));
    try (ByteArrayOutputStream file = new ByteArrayOutputStream()) {
      bm.compress(Bitmap.CompressFormat.PNG, 100, file);
      android.os.Bundle image = new android.os.Bundle();
      image.putString(
          name,
          android.util.Base64.encodeToString(file.toByteArray(), android.util.Base64.NO_WRAP));
      test.sendStatus(1, image);
    }
    bm.recycle();
  }

  private Field field(String name) throws Exception {
    Field f = DictationService.class.getDeclaredField(name);
    f.setAccessible(true);
    return f;
  }

  private void previewSample(String sample) throws Exception {
    field("target").set(this, editor);
    Method ready = DictationService.class.getDeclaredMethod("preview", String.class, boolean.class);
    ready.setAccessible(true);
    ready.invoke(this, sample, false);
  }

  private void check(Instrumentation c, String transcript) throws Exception {
    Button insert = (Button) field("primary").get(this);
    if (!"Dicter".contentEquals(insert.getText()))
      throw new AssertionError("Not ready: " + insert.getText());
    capture(c, "idle");
    previewSample(transcript);
    capture(c, "review");
    ((Button) field("secondary").get(this)).performClick();
    if (editor.getEditable().length() != 0) throw new AssertionError("Reject inserted text");
    previewSample(transcript);
    onUpdateSelection(0, 0, 1, 1, -1, -1);
    if (!"Dicter".contentEquals(insert.getText())) throw new AssertionError("Moved cursor");
    onUpdateSelection(1, 1, 0, 0, -1, -1);
    previewSample(transcript);
    if (!"Insérer".contentEquals(insert.getText())) throw new AssertionError("No insertion button");
    insert.performClick();
    if (!transcript.contentEquals(editor.getEditable())) throw new AssertionError("Commit failed");
    info.inputType = 0x81;
    onStartInput(info, false);
    if (!"Changer de clavier".contentEquals(insert.getText())) throw new AssertionError("Password");
  }

  static void verify(Instrumentation i, String text) throws Exception {
    AtomicReference<Throwable> error = new AtomicReference<>();
    i.runOnMainSync(
        () -> {
          try {
            new KeyboardCheck(i.getTargetContext()).check(i, text);
          } catch (Throwable e) {
            error.set(e);
          }
        });
    if (error.get() != null) throw new Exception(error.get());
  }
}
