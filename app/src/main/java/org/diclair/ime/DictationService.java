package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.inputmethodservice.InputMethodService;
import android.media.*;
import android.os.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;

public class DictationService extends InputMethodService {
  enum Phase {
    IDLE,
    LOCKED,
    SETUP,
    RECORD,
    WAIT,
    REVIEW
  }

  private Phase phase = Phase.IDLE;
  private LinearLayout panel;
  private TextView message, badge, detail;
  private ScrollView scroll;
  private Button primary, secondary;
  private Space actionGap;
  private Meter meter;
  private String draft = "";
  private volatile long generation;
  private volatile boolean stopping;
  private boolean active;
  private InputConnection target;
  private int start, end, atStart, atEnd;

  private final class Meter extends View {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float[] points = new float[35];

    Meter() {
      super(DictationService.this);
    }

    void sample(float v) {
      System.arraycopy(points, 1, points, 0, points.length - 1);
      points[points.length - 1] = v;
      invalidate();
    }

    protected void onDraw(Canvas c) {
      float step = getWidth() / 35f, mid = getHeight() / 2f;
      paint.setStrokeWidth(Math.min(dp(getContext(), 4), step * .6f));
      paint.setStrokeCap(Paint.Cap.ROUND);
      for (int i = 0; i < points.length; i++) {
        float h = points[i] * (mid - dp(getContext(), 3));
        paint.setColor(points[i] > .01f ? JADE : 0xFFBADAD4);
        c.drawLine(step * (i + .5f), mid - h, step * (i + .5f), mid + h, paint);
      }
    }
  }

  @Override
  public boolean onEvaluateFullscreenMode() {
    return false;
  }

  @Override
  public View onCreateInputView() {
    if (panel != null) discard();
    getWindow().getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    panel = col(this);
    panel.setBackgroundColor(PAPER);
    pad(panel, 14, 10);
    LinearLayout row = brand(this, true);
    flex(row, new Space(this), 1, 1);
    badge = label(this, "", 12, JADE, true);
    row.addView(badge);
    space(row, 6);
    Button back = btn(this, "Clavier", false, v -> leave());
    back.setOnLongClickListener(
        v -> {
          discard();
          reset();
          picker();
          return true;
        });
    back.setContentDescription("Revenir au clavier précédent. Appui long pour choisir un clavier.");
    row.addView(back, WRAP_CONTENT, dp(this, 46));
    panel.addView(row);
    space(panel, 8);
    scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackground(bg(this, WHITE, 17));
    message = label(this, "", 17, INK, false);
    pad(message, 14, 10);
    scroll.addView(message, MATCH_PARENT, WRAP_CONTENT);
    scroll.setScrollbarFadingEnabled(false);
    full(panel, scroll, 120);
    meter = new Meter();
    full(panel, meter, 40);
    detail = label(this, "", 13, MUTED, false);
    detail.setGravity(Gravity.CENTER);
    pad(detail, 2, 7);
    panel.addView(detail, MATCH_PARENT, WRAP_CONTENT);
    LinearLayout action = row(this);
    secondary =
        btn(
            this,
            "Annuler",
            false,
            v -> {
              discard();
              reset();
            });
    primary = btn(this, "Dicter", true, v -> handle());
    flex(action, secondary, 56, 1);
    actionGap = new Space(this);
    action.addView(actionGap, dp(this, 6), 1);
    flex(action, primary, 56, 1.55f);
    panel.addView(action);
    reset();
    return panel;
  }

  @Override
  public void onStartInput(EditorInfo info, boolean restarting) {
    super.onStartInput(info, restarting);
    discard();
    start = info.initialSelStart;
    end = info.initialSelEnd;
    if (panel != null) reset();
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting) {
    super.onStartInputView(info, restarting);
    active = true;
    reset();
  }

  @Override
  public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
    super.onUpdateSelection(os, oe, ns, ne, cs, ce);
    start = ns;
    end = ne;
    if (target != null && (ns != atStart || ne != atEnd)) {
      discard();
      reset();
      detail.setText("Curseur déplacé. Dictée annulée.");
    }
  }

  @Override
  public void onFinishInputView(boolean finishing) {
    active = false;
    discard();
    super.onFinishInputView(finishing);
  }

  @Override
  public void onFinishInput() {
    active = false;
    discard();
    super.onFinishInput();
  }

  @Override
  public void onWindowHidden() {
    active = false;
    discard();
    super.onWindowHidden();
  }

  @Override
  public void onWindowShown() {
    super.onWindowShown();
    active = true;
    if (panel != null && target == null) reset();
  }

  @Override
  public void onDestroy() {
    active = false;
    discard();
    Models.WORKER.execute(Models::unload);
    super.onDestroy();
  }

  private void discard() {
    generation++;
    stopping = true;
    target = null;
    draft = "";
    if (message != null) message.setText("");
    if (panel != null) panel.setKeepScreenOn(false);
  }

  private boolean permitted() {
    return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED;
  }

  private void reset() {
    if (panel == null) return;
    EditorInfo info = getCurrentInputEditorInfo();
    if (info == null || Review.protectedField(info.inputType)) {
      show(
          Phase.LOCKED,
          "Dictée indisponible dans ce champ.",
          "Utilise le clavier habituel.",
          "Changer de clavier");
    } else if (!Models.ready(this) || !permitted()) {
      show(
          Phase.SETUP,
          permitted() ? "Importe le modèle UltiMed." : "Autorise le microphone dans Diclair.",
          "Configuration nécessaire",
          "Configurer");
    } else {
      show(
          Phase.IDLE,
          "Dicte une phrase ou un court paragraphe.",
          "Français médical  ·  30 s maximum",
          "Dicter");
    }
  }

  private void show(Phase next, CharSequence body, String hint, String action) {
    phase = next;
    boolean rec = next == Phase.RECORD, review = next == Phase.REVIEW;
    boolean busy = next == Phase.WAIT;
    panel.setKeepScreenOn(rec || busy);
    badge.setText(rec ? "●  00:00" : review ? "Relecture" : busy ? "UltiMed" : "Hors ligne");
    badge.setTextColor(rec ? RED : JADE);
    int height = getResources().getConfiguration().screenHeightDp;
    int box = review ? Math.min(184, Math.round(height * .25f))
        : Math.min(rec ? 94 : 134, Math.round(height * .19f));
    ViewGroup.LayoutParams lp = scroll.getLayoutParams();
    lp.height = dp(this, Math.max(76, box));
    scroll.setLayoutParams(lp);
    message.setGravity(review ? Gravity.START | Gravity.TOP : Gravity.CENTER);
    message.setText(body);
    scroll.scrollTo(0, 0);
    meter.setVisibility(rec ? View.VISIBLE : View.GONE);
    detail.setText(hint);
    detail.setTextColor(review ? WARM : MUTED);
    secondary.setVisibility(rec || review || busy ? View.VISIBLE : View.GONE);
    actionGap.setVisibility(secondary.getVisibility() == View.VISIBLE ? View.INVISIBLE : View.GONE);
    secondary.setText(review ? "Rejeter" : "Annuler");
    primary.setEnabled(!busy);
    primary.setText(action);
    tint(primary, rec ? RED : busy ? PALE : JADE, busy ? MUTED : WHITE);
  }

  private void picker() {
    getSystemService(InputMethodManager.class).showInputMethodPicker();
  }

  private void leave() {
    discard();
    reset();
    try {
      if (!switchToPreviousInputMethod()) picker();
    } catch (RuntimeException e) {
      picker();
    }
  }

  private void handle() {
    switch (phase) {
      case SETUP:
        startActivity(
            new Intent(this, SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        break;
      case LOCKED:
        leave();
        break;
      case IDLE:
        record();
        break;
      case RECORD:
        stopping = true;
        waitForResult();
        break;
      case REVIEW:
        if (!active
            || target == null
            || getCurrentInputConnection() != target
            || start != atStart
            || end != atEnd) {
          fail("Champ modifié. Recommence la dictée.");
          return;
        }
        InputConnection connection = target;
        CharSequence last = connection.getTextBeforeCursor(1, 0);
        if (target != connection) return;
        String value = Review.insertion(last, draft);
        if (connection.commitText(value, 1)) {
          discard();
          reset();
          detail.setText("Texte inséré  ·  30 s maximum");
        } else fail("Insertion refusée par l’application.");
        break;
      default:
        break;
    }
  }

  private void fail(String msg) {
    discard();
    reset();
    detail.setText(msg);
    detail.setTextColor(RED);
  }

  private void waitForResult() {
    show(
        Phase.WAIT,
        "Transcription sur le téléphone…",
        "Le premier chargement peut prendre quelques secondes.",
        "En cours…");
  }

  private void record() {
    if (!active || !permitted()) {
      reset();
      return;
    }
    if (start != end) {
      detail.setText("Désélectionne le texte pour éviter de l’écraser.");
      return;
    }
    target = getCurrentInputConnection();
    if (target == null) {
      fail("Champ de texte indisponible.");
      return;
    }
    atStart = start;
    atEnd = end;
    long id = ++generation;
    stopping = false;
    Arrays.fill(meter.points, 0);
    show(Phase.RECORD, "Je t’écoute…", "Arrêt automatique à 30 secondes", "Terminer");
    Thread t = new Thread(() -> capture(id), "Diclair-micro");
    t.start();
  }

  private void post(long id, Runnable r) {
    Models.MAIN.post(
        () -> {
          if (generation == id && active) r.run();
        });
  }

  private void capture(long id) {
    short[] pcm = new short[Engine.LIMIT];
    int n = 0, last = 0;
    AudioRecord recorder = null;
    try {
      int min =
          AudioRecord.getMinBufferSize(
              Engine.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
      if (min <= 0) throw new IllegalStateException();
      recorder =
          new AudioRecord(
              MediaRecorder.AudioSource.VOICE_RECOGNITION,
              Engine.RATE,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
              Math.max(8192, min * 2));
      if (generation != id) return;
      recorder.startRecording();
      if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
        throw new IllegalStateException();
      while (generation == id && !stopping && n < pcm.length) {
        int read = recorder.read(pcm, n, Math.min(800, pcm.length - n));
        if (read <= 0) throw new IllegalStateException();
        n += read;
        if (n - last >= 800) {
          int peak = 0;
          for (int j = last; j < n; j++) peak = Math.max(peak, Math.abs((int) pcm[j]));
          float amp = (float) Math.min(1, Math.sqrt(peak / 11000.0));
          int seconds = n / Engine.RATE;
          last = n;
          post(
              id,
              () -> {
                if (phase == Phase.RECORD) {
                  meter.sample(amp);
                  badge.setText(String.format(Locale.FRANCE, "●  00:%02d", seconds));
                }
              });
        }
      }
    } catch (RuntimeException e) {
      Arrays.fill(pcm, (short) 0);
      post(id, () -> fail("Micro indisponible. Vérifie son accès."));
      return;
    } finally {
      if (recorder != null) recorder.release();
    }
    if (generation != id) {
      Arrays.fill(pcm, (short) 0);
      return;
    }
    int count = n;
    if (!Engine.audible(pcm, count)) {
      Arrays.fill(pcm, (short) 0);
      post(id, () -> fail("Aucune voix détectée. Réessaie."));
      return;
    }
    post(id, this::waitForResult);
    Models.WORKER.execute(
        () -> {
          try {
            if (generation != id) return;
            Engine engine = Models.engine(getApplicationContext());
            if (generation != id) return;
            String text = engine.transcribe(pcm, count);
            post(id, () -> preview(text, count == Engine.LIMIT));
          } catch (Exception | OutOfMemoryError | LinkageError e) {
            post(id, () -> fail("Transcription impossible. Réessaie avec une phrase courte."));
          } finally {
            Arrays.fill(pcm, (short) 0);
          }
        });
  }

  private void preview(String text, boolean cut) {
    if (text.isEmpty()) {
      fail("Aucune parole reconnue. Réessaie.");
      return;
    }
    draft = text;
    SpannableString view = new SpannableString(draft);
    Matcher m = Review.VALUES.matcher(draft);
    while (m.find())
      view.setSpan(
          new BackgroundColorSpan(0xFFFFE6A9),
          m.start(),
          m.end(),
          Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    show(
        Phase.REVIEW,
        view,
        cut
            ? "Limite de 30 s atteinte. Vérifie la fin."
            : "Vérifie termes, chiffres, unités et négations.",
        "Insérer");
  }
}
