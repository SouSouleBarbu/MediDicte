package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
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
      image.putString(name, android.util.Base64.encodeToString(file.toByteArray(), android.util.Base64.NO_WRAP));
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
