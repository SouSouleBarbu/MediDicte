package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.inputmethodservice.InputMethodService;
import android.media.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class DictationService extends InputMethodService {
  enum Phase {
    IDLE,
    LOCKED,
    SETUP,
    RECORD,
    PAUSING,
    PAUSED,
    WAIT,
    REVIEW
  }

  private Typing typing;
  private SpeechStrip speechStrip;
  // Only accessed from Models.WORKER. Cache the index, never a dictation.
  private AutoSpeech autoSpeech;
  private boolean reviewedSpeech;
  void dismissSpeechActions(){if(speechStrip!=null)speechStrip.dismiss();}
  ClipHistory clipHistory;
  ClipPanel clips;
  EditPanel tools;
  boolean pastedInField;
  private ImeLayout inputRoot;
  private boolean onBoard;
  private Phase phase = Phase.IDLE;
  private LinearLayout panel;
  private TextView message, badge, detail;
  private ScrollView scroll;
  private ScrollView guide;
  private Button guideButton;
  private TextView guideStatus;
  private Button primary, secondary, pauseButton;
  private long recordedSamples;
  private VoiceSpelling.Result spelling;
  private Space actionGap;
  private Meter meter;
  private boolean windowVisible, opened, finishRequested;
  private volatile long generation;
  private volatile boolean stopping;
  private StringBuilder observation = new StringBuilder();
  private final ArrayList<Integer> editChoices=new ArrayList<>();
  private VoiceEdits.Result preview;
  private volatile SpeechConfig recognition=SpeechConfig.preset(0);
  private volatile boolean speechPersonal;
  private final SpeechAudio acousticMemory=new SpeechAudio();
  private LinearLayout contextBar;
  private final Runnable expireSpeech=()->{
    acousticMemory.reset();
    if(contextBar!=null)contextBar.setVisibility(View.GONE);
  };
  private final ArrayDeque<SpeechQuestion> speechQuestions=new ArrayDeque<>();
  private static final class SpeechQuestion {
    final int start;
    final SpeechPipeline.Result proposal;
    SpeechQuestion(int at,SpeechPipeline.Result p){start=at;proposal=p;}
  }
  private void clearSpeech(){
    Models.MAIN.removeCallbacks(expireSpeech);expireSpeech.run();
  }
  private HorizontalScrollView choicesBar;
  private LinearLayout choicesRow;
  private LinearLayout alternatives;
  private boolean missing;
  private boolean active;
  private InputConnection target;
  private EditHistory.Selection replacement;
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

  private final BroadcastReceiver screenOff =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
            clearSpeech();
            closeHistory();
            if(typing!=null)typing.forget();
            discard();
            if (panel != null) reset();
            restoreKeysIfNeeded();
          }
        }
      };

  @Override
  public void onCreate() {
    super.onCreate();
    clipHistory=new ClipHistory(this);
    clipHistory.start();
    ContactNames.start(this);
    Models.ensureBundle(this);
    HistoryStore.prepare(this);
    IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(screenOff, filter);
  }

  boolean deviceReady() {
    return getSystemService(PowerManager.class).isInteractive()
        && !getSystemService(KeyguardManager.class).isDeviceLocked();
  }

  @Override
  public boolean onEvaluateFullscreenMode() {
    return false;
  }

  @Override
  public View onCreateInputView() {
    closeHistory();
    if (panel != null) { discard(); if(typing!=null)typing.forget(); }
    getWindow().getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    panel = col(this);
    panel.setBackgroundColor(PAPER);
    pad(panel, 14, 10);
    LinearLayout row = row(this);
    if(getResources().getConfiguration().screenWidthDp>=360){
      addLogo(row,true);space(row,8);
    }
    guideButton=btn(this,"Commandes",false,v->displayGuide(guide.getVisibility()!=View.VISIBLE));
    guideButton.setTextSize(14);pad(guideButton,4,0);
    flex(row,guideButton,48,1);
    space(row,8);
    badge = label(this, "", 12, JADE, true);
    row.addView(badge);
    space(row, 6);
    Button back = btn(this, "AZERTY", false, v -> {if(phase==Phase.LOCKED)leave();else toBoard();});
    back.setOnLongClickListener(
        v -> {
          discard();
          reset();
          picker();
          return true;
        });
    back.setContentDescription("Afficher le clavier AZERTY. Appui long pour choisir un clavier.");
    row.addView(back, WRAP_CONTENT, dp(this, 48));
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
    guideStatus=label(this,"",13,MUTED,true);
    guideStatus.setGravity(Gravity.CENTER);
    pad(guideStatus,0,4);
    panel.addView(guideStatus,MATCH_PARENT,WRAP_CONTENT);
    guide=new ScrollView(this);
    guide.setBackground(bg(this,WHITE,16));
    guide.setScrollbarFadingEnabled(false);
    guide.setClipToOutline(true);
    int guideHeight=Math.max(100,Math.min(236,getResources().getConfiguration().screenHeightDp-208));
    full(panel,guide,guideHeight);
    meter = new Meter();
    full(panel, meter, 40);
    detail = label(this, "", 13, MUTED, false);
    detail.setGravity(Gravity.CENTER);
    pad(detail, 2, 7);
    panel.addView(detail, MATCH_PARENT, WRAP_CONTENT);
    choicesBar=new HorizontalScrollView(this);
    choicesBar.setFillViewport(true);
    choicesRow=row(this);
    choicesBar.addView(choicesRow,WRAP_CONTENT,WRAP_CONTENT);
    choicesBar.setVisibility(View.GONE);
    full(panel,choicesBar,52);
    alternatives=row(this);
    alternatives.setVisibility(View.GONE);
    full(panel,alternatives,52);
    contextBar=row(this);contextBar.setVisibility(View.GONE);
    flex(contextBar,btn(this,"Même patient",false,v->{
      if(acousticMemory.allow(target,SystemClock.elapsedRealtime()))detail.setText("Contexte autorisé pour cette dictée courte.");
      contextBar.setVisibility(View.GONE);
    }),46,1);
    space(contextBar,6);
    flex(contextBar,btn(this,"Nouveau patient",false,v->{clearSpeech();detail.setText("Contexte audio effacé.");}),46,1);
    panel.addView(contextBar,MATCH_PARENT,WRAP_CONTENT);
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
    primary = btn(this, "Nouvelle dictée", true, v -> handle());
    pauseButton=btn(this,"Pause",false,v->togglePause());
    for(Button button:new Button[]{primary,secondary,pauseButton}){
      pad(button,4,0);
      button.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
      button.setMaxLines(1);
    }
    flex(action, secondary, 56, 1);
    actionGap = new Space(this);
    action.addView(actionGap, dp(this, 6), 1);
    LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(0,dp(this,56),1.18f);
    slot.rightMargin=dp(this,6);
    action.addView(pauseButton,slot);
    flex(action, primary, 56, 1.12f);
    panel.addView(action);
    reset();
    typing=new Typing(this);
    inputRoot=new ImeLayout(this,panel,typing.board);
    speechStrip=new SpeechStrip(this,typing);
    inputRoot.addView(speechStrip,1,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
    if(clipHistory==null)clipHistory=new ClipHistory(this);
    clips=new ClipPanel(this,typing.board,clipHistory);
    inputRoot.addView(clips,MATCH_PARENT,WRAP_CONTENT);
    tools=new EditPanel(this,typing);
    inputRoot.addView(tools,MATCH_PARENT,WRAP_CONTENT);
    if(typing.board.prefs.getBoolean("typedSuggestions",true)||
        typing.board.prefs.getBoolean("autoCorrect",true)||
        typing.board.prefs.getBoolean("autoGrammar",true))PersonalWords.prepare(this);
    displayBoard(!autoVoice());
    return inputRoot;
  }

  @Override
  public void onStartInput(EditorInfo info, boolean restarting) {
    super.onStartInput(info, restarting);
    clearSpeech();
    if(!restarting)pastedInField=false;
    discard();
    if(typing!=null){
      boolean sameMode=typing.board.layout==EditorMode.detect(info);
      typing.forget();
      // A restart discards the old recording. Never carry its panel into a
      // new session unless the user opted into opening in dictation mode.
      boolean keepKeys=restarting&&windowVisible&&sameMode&&onBoard;
      displayBoard(keepKeys||!autoVoice());
    }
    start = info.initialSelStart;
    end = info.initialSelEnd;
    if (panel != null) reset();
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting) {
    super.onStartInputView(info, restarting);
    active = true;
    if(!restarting||!windowVisible||typing!=null&&typing.board.layout!=EditorMode.detect(info))
      displayBoard(!autoVoice());
    else restoreKeysIfNeeded();
    if(typing!=null&&onBoard)typing.refreshCase();
    if (target == null) reset();
    autoStartOnce();
  }

  @Override
  public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
    super.onUpdateSelection(os, oe, ns, ne, cs, ce);
    start = ns;
    end = ne;
    if(speechStrip!=null)speechStrip.moved(ns,ne);
    if(typing!=null)typing.moved(ns,ne,os!=ns||oe!=ne,cs>=0&&ce>cs);
    if (target != null && (ns != atStart || ne != atEnd)) {
      discard();
      reset();
      detail.setText("Curseur déplacé. Dictée annulée.");
    }
  }

  @Override
  public void onFinishInputView(boolean finishing) {
    clearSpeech();
    active = false;
    closeHistory();
    if(typing!=null)typing.forget();
    discard();
    super.onFinishInputView(finishing);
  }

  @Override
  public void onFinishInput() {
    clearSpeech();
    active = false;
    closeHistory();
    if(typing!=null)typing.forget();
    discard();
    super.onFinishInput();
  }

  @Override
  public void onWindowHidden() {
    clearSpeech();
    windowVisible = false;
    closeHistory();
    opened = false;
    active = false;
    if(typing!=null)typing.forget();
    discard();
    super.onWindowHidden();
  }

  @Override
  public void onWindowShown() {
    super.onWindowShown();
    windowVisible = true;
    restoreKeysIfNeeded();
    if(typing!=null&&onBoard)typing.refreshCase();
    autoStartOnce();
  }

  // The host can show the IME before restarting its input view. A stale
  // dictation panel (including one left by a transient TYPE_NULL) is not
  // a request to dictate. Leave an ongoing manual recording untouched.
  private void restoreKeysIfNeeded(){
    if(typing!=null&&!onBoard&&target==null&&!autoVoice())displayBoard(true);
  }

  // Android can report these callbacks in either order and may restart input after commitText.
  // Only reopening the keyboard arms another automatic recording.
  private void autoStartOnce() {
    if (!active || !windowVisible || opened || panel == null) return;
    opened = true;
    if(onBoard&&typing!=null)typing.requestRetap();
    if (!onBoard && autoVoice() && voiceField(getCurrentInputEditorInfo())
        && phase == Phase.IDLE && target == null) record();
  }

  @Override
  public void onDestroy() {
    clearSpeech();
    active = false;
    closeHistory();
    if(clipHistory!=null)clipHistory.stop();
    ContactNames.stop();
    if(typing!=null)typing.forget();
    discard();
    unregisterReceiver(screenOff);
    Models.WORKER.execute(Models::unload);
    super.onDestroy();
  }

  private void discard() {
    if(guide!=null)displayGuide(false);
    generation++;
    stopping = true;
    target = null;
    replacement = null;
    finishRequested = false;
    recordedSamples=0;
    spelling=null;
    observation = new StringBuilder();
    preview=null;editChoices.clear();reviewedSpeech=false;
    speechQuestions.clear();acousticMemory.cancel();
    if(contextBar!=null)contextBar.setVisibility(View.GONE);
    recognition=SpeechConfig.preset(0);speechPersonal=false;
    if(choicesBar!=null){choicesBar.setVisibility(View.GONE);choicesRow.removeAllViews();}
    if(alternatives!=null){alternatives.setVisibility(View.GONE);alternatives.removeAllViews();}
    missing = false;
    if (message != null) message.setText("");
    if (panel != null) panel.setKeepScreenOn(false);
  }

  private boolean permitted() {
    return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED;
  }

  private static boolean voiceField(EditorInfo f){
    return f!=null&&EditorMode.supported(f.inputType)&&!EditorRules.protectedField(f.inputType)
        &&EditorMode.detect(f)==EditorMode.TEXT;
  }
  private void reset() {
    if (panel == null) return;
    EditorInfo info = getCurrentInputEditorInfo();
    if (!voiceField(info)) {
      show(
          Phase.LOCKED,
          "Dictée indisponible dans ce champ.",
          "Utilise le clavier habituel.",
          "Changer de clavier");
    } else if (!Models.ready(this) || !permitted()) {
      show(
          Phase.SETUP,
          permitted() ? "Importe le modèle UltiMed." : "Autorise le microphone dans MédiDicte.",
          "Configuration nécessaire",
          "Configurer");
    } else {
      show(Phase.IDLE, "Micro coupé", "Français médical  ·  Hors ligne", "Nouvelle dictée");
    }
  }

  private void displayGuide(boolean open){
    boolean recording=phase==Phase.RECORD;
    boolean available=(recording||phase==Phase.PAUSED||phase==Phase.IDLE||phase==Phase.SETUP)&&(preview==null||!preview.pending);
    open=open&&available;
    if(open){
      if(guide.getChildCount()==0)guide.addView(VoiceGuideView.build(this,true),MATCH_PARENT,WRAP_CONTENT);
      guide.scrollTo(0,0);
      String status=!DictationHelpActivity.spelling(this)?"Épellation désactivée":
          !DictationHelpActivity.edits(this)?"Correction vocale désactivée":"Fais défiler les commandes";
      guideStatus.setText((recording?"Micro actif · ":phase==Phase.PAUSED?"Micro coupé · ":"")+status);
      guideStatus.setTextColor(recording?RED:MUTED);
    }
    guideButton.setEnabled(available);
    guideButton.setText(open?"Fermer l’aide":"Commandes");
    guideButton.setContentDescription(open?"Fermer l’aide et revoir le brouillon":"Afficher les commandes de dictée");
    tint(guideButton,open?JADE:PALE,open?WHITE:available?INK:MUTED);
    guideStatus.setVisibility(open?View.VISIBLE:View.GONE);
    guide.setVisibility(open?View.VISIBLE:View.GONE);
    scroll.setVisibility(open?View.GONE:View.VISIBLE);
    detail.setVisibility(open?View.GONE:View.VISIBLE);
    meter.setVisibility(recording&&!open?View.VISIBLE:View.GONE);
    if(!open&&(recording||phase==Phase.PAUSED))scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
  }

  private void show(Phase next, CharSequence body, String hint, String action) {
    phase = next;
    displayGuide(false);
    boolean rec = next == Phase.RECORD;
    boolean paused=next==Phase.PAUSED, pausing=next==Phase.PAUSING;
    boolean busy = next == Phase.WAIT||pausing;
    panel.setKeepScreenOn(rec || busy);
    boolean learn=typing!=null&&typing.tracking()&&Journal.prefs(this).getBoolean("voice",false);
    badge.setText(rec ? elapsed(recordedSamples) : paused ? "En pause" : pausing ? "Arrêt…" : busy ? "Transcription" : learn ? "Journal actif" : "Hors ligne");
    badge.setTextColor(rec ? RED : JADE);
    int height = getResources().getConfiguration().screenHeightDp;
    int box = Math.min(rec ? 94 : 80, Math.round(height * .19f));
    ViewGroup.LayoutParams lp = scroll.getLayoutParams();
    lp.height = dp(this, Math.max(76, box));
    scroll.setLayoutParams(lp);
    message.setGravity(Gravity.CENTER);
    message.setText(body);
    scroll.scrollTo(0, 0);
    meter.setVisibility(rec ? View.VISIBLE : View.GONE);
    detail.setText(hint);
    detail.setTextColor(MUTED);
    secondary.setVisibility(rec || busy || paused || next==Phase.REVIEW ? View.VISIBLE : View.GONE);
    pauseButton.setVisibility(rec||paused||pausing?View.VISIBLE:View.GONE);
    pauseButton.setEnabled(!pausing);
    pauseButton.setText(paused?"Reprendre":pausing?"Arrêt…":"Pause");
    pauseButton.setContentDescription(paused?"Reprendre la dictée avec le micro":"Mettre en pause et couper le micro");
    tint(pauseButton,paused?JADE:PALE,paused?WHITE:pausing?MUTED:INK);
    actionGap.setVisibility(secondary.getVisibility() == View.VISIBLE ? View.INVISIBLE : View.GONE);
    primary.setEnabled(!busy);
    primary.setText(action);
    tint(primary, rec ? RED : busy ? PALE : JADE, busy ? MUTED : WHITE);
  }

  boolean autoVoice(){return getSharedPreferences("azerty",0).getBoolean("auto",false);}
  int cursor(){return start==end?start:-1;}
  int rangeFrom(){return Math.min(start,end);}
  int rangeTo(){return Math.max(start,end);}
  void showPicker(){picker();}
  void openWordRules(String word){
    if(typingConnection()==null||typing.board.layout.literal()||WordRules.key(word).isEmpty())return;
    Intent intent=new Intent(this,RulesActivity.class).putExtra("word",word);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    try{startActivity(intent);}
    catch(ActivityNotFoundException|SecurityException e){typing.board.notice("Ouvre Mes suggestions dans les réglages");}
  }
  void openOptions(){startActivity(new Intent(this,SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
  InputConnection typingConnection(){
    EditorInfo field=getCurrentInputEditorInfo();
    if(!active||!windowVisible||!onBoard||!deviceReady()||field==null||!EditorMode.supported(field.inputType)
        ||typing==null||typing.board.layout!=EditorMode.detect(field))return null;
    return getCurrentInputConnection();
  }
  void openDictionary(){
    startActivity(new Intent(this,WordsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  }
  void openTools(){
    openTools(false);
  }
  void openSelection(){
    openTools(true);
  }
  private void openTools(boolean selected){
    dismissSpeechActions();
    if(typingConnection()==null||typing.board.layout.literal()||tools==null)return;
    if(selected)typing.edits.startSelecting(typingConnection());
    tools.selection(selected);
    typing.board.setVisibility(View.GONE);
    tools.setVisibility(View.VISIBLE);
  }
  void editStatus(String status){
    if(tools!=null&&tools.getVisibility()==View.VISIBLE)tools.feedback(status);
    else if(typing!=null&&!status.isEmpty())typing.board.notice(status);
  }
  void openHistory(){
    dismissSpeechActions();
    InputConnection ic=typingConnection();
    if(ic==null||typing.board.layout.literal()||clips==null||clips.showing())return;
    typing.board.setVisibility(View.GONE);
    clips.open(ic);
  }
  void closeHistory(){
    boolean editing=tools!=null&&tools.getVisibility()==View.VISIBLE;
    if(!editing&&(clips==null||!clips.showing()))return;
    if(editing){tools.setVisibility(View.GONE);typing.edits.stopSelecting();}
    if(clips!=null&&clips.showing())clips.hidePanel();
    if(onBoard&&typing!=null){
      typing.board.setVisibility(View.VISIBLE);
      if(active&&windowVisible)typing.refreshCase();
    }
  }
  boolean pasteHistory(InputConnection owner,String text){
    return clips!=null&&clips.showing()&&owner!=null&&owner==typingConnection()
        &&typing.paste(owner,text);
  }
  private void displayBoard(boolean showKeys){
    if(typing==null)return;
    if(clips!=null&&clips.showing())clips.hidePanel();
    if(tools!=null)tools.setVisibility(View.GONE);
    EditorInfo field=getCurrentInputEditorInfo();
    EditorMode layout=EditorMode.detect(field);
    // A special editor always opens its own keyboard, even when automatic dictation is on.
    onBoard=(showKeys||layout.literal())&&field!=null&&EditorMode.supported(field.inputType);
    if(onBoard)typing.board.start(field,layout.literal());
    typing.board.setVisibility(onBoard?View.VISIBLE:View.GONE);
    if(onBoard&&active&&windowVisible)typing.refreshCase();
    panel.setVisibility(onBoard?View.GONE:View.VISIBLE);
    inputRoot.setBackgroundColor(onBoard?typing.board.paper:PAPER);
    Window w=getWindow().getWindow();
    w.setNavigationBarColor(onBoard?typing.board.paper:PAPER);
    View decor=w.getDecorView();
    int flags=decor.getSystemUiVisibility();
    boolean light=!onBoard||Color.luminance(typing.board.paper)>.5f;
    decor.setSystemUiVisibility(light?flags|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:flags&~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  }
  void toBoard(){
    discard();reset();opened=true;displayBoard(true);
  }
  void toVoice(){
    if(typingConnection()==null||!voiceField(getCurrentInputEditorInfo()))return;
    startVoice(null);
  }
  void dictateSelection(){
    InputConnection ic=typingConnection();
    if(ic==null||typing.board.privateMode||!voiceField(getCurrentInputEditorInfo()))return;
    EditHistory.Selection chosen=EditHistory.selection(ic);
    if(chosen==null||!chosen.range(start,end)||ic!=typingConnection()){
      editStatus("Vérifie la sélection");return;
    }
    startVoice(chosen);
  }
  private void startVoice(EditHistory.Selection chosen){
    dismissSpeechActions();
    typing.releaseSuggestions();discard();reset();opened=true;displayBoard(false);
    if(phase==Phase.IDLE)record(chosen);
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
        finishRequested = true;
        stopping = true;
        waitForResult();
        break;
      case PAUSED:
        if(observation.length()==0){
          discard();reset();detail.setText("Brouillon vide. Aucun texte inséré.");return;
        }
        finishRequested=true;
        waitForResult();
        insertResult(observation.toString());
        break;
      case REVIEW:
        if(!speechQuestions.isEmpty())return;
        if((preview==null||!preview.pending)&&finishRequested){
          phase=Phase.WAIT;insertResult(observation.toString());
        }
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
    if (observation.length() > 0) showTail();
  }

  private void record() {
    record(null);
  }
  private void record(EditHistory.Selection chosen) {
    dismissSpeechActions();
    EditorInfo field = getCurrentInputEditorInfo();
    if (!active
        || !windowVisible
        || !permitted()
        || !voiceField(field)
        || !Models.ready(this)) {
      reset();
      return;
    }
    if (!deviceReady()) {
      detail.setText("Déverrouille le téléphone pour dicter.");
      return;
    }
    if (chosen==null && start != end) {
      detail.setText("Désélectionne le texte pour éviter de l’écraser.");
      return;
    }
    target = getCurrentInputConnection();
    if (target == null) {
      fail("Champ de texte indisponible.");
      return;
    }
    if (chosen!=null && (!chosen.range(start,end)||!chosen.matches(target))) {
      fail("Sélection modifiée. Dictée annulée.");return;
    }
    if (chosen==null && !TextUtils.isEmpty(target.getSelectedText(0))) {
      fail("Désélectionne le texte pour éviter de l’écraser.");
      return;
    }
    if (target == null || !active) return;
    atStart = start;
    atEnd = end;
    replacement=chosen;
    recognition=SpeechConfig.read(this);
    speechPersonal=CorrectionBook.allowed(field.inputType,field.imeOptions)&&
        (field.inputType&android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0&&!typing.board.privateMode;
    if(!speechPersonal||recognition.seconds==0)clearSpeech();
    boolean offer=speechPersonal&&recognition.seconds>0&&acousticMemory.available(target,SystemClock.elapsedRealtime());
    recordedSamples=0;
    listen(false);
    if(offer)contextBar.setVisibility(View.VISIBLE);
  }

  private void togglePause(){
    if(phase==Phase.RECORD){
      stopping=true;
      show(Phase.PAUSING,"Mise en pause…","Traitement des derniers mots…","Terminer");
      if(observation.length()>0)showTail();
    }else if(phase==Phase.PAUSED){
      if(!sameEditor(target,generation)||(replacement!=null&&!replacement.matches(target))){
        fail("Champ modifié. Dictée annulée.");return;
      }
      if(!permitted()||!Models.ready(this)){
        detail.setText("Micro indisponible. Tu peux terminer la dictée.");return;
      }
      listen(true);
    }
  }

  private void paused(String issue){
    if(!sameEditor(target,generation)){fail("Champ modifié. Dictée annulée.");return;}
    show(Phase.PAUSED,"Dictée en pause","Micro coupé · Reprends ou termine la dictée.","Terminer");
    if(observation.length()>0)showTail();
    if(issue!=null){detail.setText(issue);detail.setTextColor(RED);}
  }

  private void listen(boolean resume){
    long id = ++generation;
    stopping = false;
    finishRequested=false;
    Arrays.fill(meter.points, 0);
    if(replacement==null)show(Phase.RECORD, "Je t’écoute…", "« Terminer » écrit directement dans le champ.", "Terminer");
    else show(Phase.RECORD,"Dicte le remplacement","« Terminer » remplacera uniquement la sélection.","Terminer");
    if(resume&&observation.length()>0)showTail();
    boolean commands=DictationHelpActivity.edits(this)||DictationHelpActivity.spelling(this);
    long offset=recordedSamples;
    Thread t = new Thread(() -> capture(id,commands,offset,resume), "MediDicte-micro");
    t.start();
  }

  private void post(long id, Runnable r) {
    Models.MAIN.post(
        () -> {
          if (generation == id && active) r.run();
        });
  }

  // Package-visible so the instrumentation APK can replace the microphone with a
  // synthetic PCM source and exercise the real recording/stop/finalisation path.
  interface Input extends AutoCloseable {
    int read(short[] dst);

    @Override
    void close();
  }

  Input microphone() {
    int min =
        AudioRecord.getMinBufferSize(
            Engine.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
    if (min <= 0) throw new IllegalStateException();
    AudioRecord mic =
        new AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            Engine.RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            Math.max(32768, min * 2));
    try {
      mic.startRecording();
      if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
        throw new IllegalStateException();
      return new Input() {
        public int read(short[] dst) {
          return mic.read(dst, 0, dst.length);
        }

        public void close() {
          mic.release();
        }
      };
    } catch (RuntimeException e) {
      mic.release();
      throw e;
    }
  }

  static String elapsed(long samples) {
    long seconds = samples / Engine.RATE;
    return String.format(Locale.FRANCE, "●  %02d:%02d", seconds / 60, seconds % 60);
  }

  private void capture(long id,boolean commands,long offset,boolean resume) {
    short[] block = new short[800];
    // Bound the amount of outstanding audio, even if the device is under heavy load.
    AtomicInteger pending = new AtomicInteger();
    String problem = null;
    try (Segments segments = new Segments(part -> enqueue(id, pending, part),commands)) {
      if (generation != id) return;
      if(!stopping)try (Input mic = microphone()) {
        while (generation == id && !stopping) {
          int n = mic.read(block);
          if (n <= 0) throw new IllegalStateException();
          if (generation != id) return;
          segments.accept(block, n);
          long samples = offset+segments.samples();
          int peak = 0;
          for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs((int) block[i]));
          float amp = (float) Math.min(1, Math.sqrt(peak / 11000.0));
          post(
              id,
              () -> {
                if (phase == Phase.RECORD) {
                  meter.sample(amp);
                  badge.setText(elapsed(samples));
                }
              });
          if (pending.get() >= 6) {
            problem = "Téléphone surchargé. La dictée a été interrompue.";
            break;
          }
        }
      } catch (RuntimeException e) {
        if(resume&&segments.samples()==0){
          post(id,()->paused("Micro indisponible. Brouillon conservé."));return;
        }
        problem = "Micro interrompu. Vérifie la fin de la dictée.";
      }
      if (generation != id) return;
      long total=offset+segments.samples();
      post(
          id,
          () -> {
            recordedSamples=total;
            if (phase == Phase.RECORD) waitForResult();
          });
      segments.finish();
    } finally {
      Arrays.fill(block, (short) 0);
    }
    // The single inference executor also orders the last result after every partial.
    String reason = problem;
    Models.WORKER.execute(
        () ->
            post(
                id,
                () -> {
                  // Only announce a pause once the microphone is closed and the last
                  // decoded segment is visible. No recording thread survives this transition.
                  if(phase==Phase.PAUSING&&reason==null&&!missing){
                    paused(null);return;
                  }
                  if (observation.length() == 0) {
                    fail(
                        reason != null
                            ? reason
                            : missing
                                ? "Transcription impossible."
                                : "Aucune voix détectée. Réessaie.");
                    return;
                  }
                  if (!finishRequested || reason != null || missing) {
                    fail("Dictée interrompue ou incomplète. Aucun texte inséré.");
                    return;
                  }
                  insertResult(observation.toString());
                }));
  }

  private void enqueue(long id, AtomicInteger pending, Segments.Part part) {
    if (generation != id || !Engine.audible(part.audio, part.audio.length)) {
      part.erase();
      return;
    }
    SpeechConfig config=recognition;
    boolean personal=speechPersonal;
    pending.incrementAndGet();
    Models.WORKER.execute(
        () -> {
          try {
            if (id != generation) return;
            Engine engine = Models.engine(getApplicationContext());
            if (id != generation) return;
            SpeechPipeline.Result result;
            try{
              result=SpeechPipeline.decode(getApplicationContext(),engine,part,config,personal,acousticMemory);
            }catch(Exception|OutOfMemoryError issue){
              if(config.nativeOnly())throw issue;
              result=new SpeechPipeline.Result(engine.transcribe(part));
              post(id,()->detail.setText("Décodage de secours · Greedy"));
            }
            SpeechPipeline.Result ready=result;
            if(!ready.text.isEmpty()){
              synchronized(acousticMemory){
                if(id==generation&&personal&&config.seconds>0)acousticMemory.collect(part,config.seconds);
              }
              post(id,()->appendSpeech(ready));
            }
          } catch (Exception | OutOfMemoryError | LinkageError error) {
            post(
                id,
                () -> {
                  missing = true;
                  appendText("[… passage non transcrit …]");
                });
          } finally {
            part.erase();
            pending.decrementAndGet();
          }
        });
  }

  void appendSpeech(SpeechPipeline.Result ready){
    if(!ready.alternatives.isEmpty())
      speechQuestions.addFirst(new SpeechQuestion(observation.length()==0?0:observation.length()+1,ready));
    appendText(ready.text);
  }
  private void appendText(String text) {
    if (observation.length() != 0) observation.append(' ');
    observation.append(text);
    if (phase == Phase.RECORD || phase == Phase.WAIT || phase==Phase.PAUSING) {
      preview=transcript(observation.toString());
      showTail();
      if(phase==Phase.RECORD&&preview!=null&&preview.finish&&!preview.pending&&!missing
          &&(spelling==null||!spelling.uncertain))handle();
    }
  }

  private VoiceEdits.Result transcript(String text){
    spelling=DictationHelpActivity.spelling(this)?VoiceSpelling.parse(text):null;
    String spoken=spelling==null?text:spelling.text;
    return DictationHelpActivity.edits(this)?VoiceEdits.parse(spoken,editChoices,DictationHelpActivity.natural(this)):null;
  }

  private void answerButton(String label,int answer){
    VoiceEdits.Result shown=preview;
    Button b=btn(this,label,answer>0,v->{if(preview==shown)chooseVoiceEdit(answer);});
    b.setTextSize(14);b.setMaxLines(2);b.setMinHeight(0);pad(b,6,2);
    LinearLayout container=answer>0?choicesRow:alternatives;
    boolean half=answer<=0||shown.options.size()<=2&&shown.options.stream().allMatch(s->s.length()<=32);
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(half?0:WRAP_CONTENT,dp(this,46),half?1:0);
    if(container.getChildCount()>0)lp.leftMargin=dp(this,6);
    container.addView(b,lp);
  }
  void chooseVoiceEdit(int answer){
    if(preview==null||!preview.pending||phase!=Phase.RECORD&&phase!=Phase.PAUSED&&phase!=Phase.REVIEW||
        !sameEditor(target,generation))return;
    editChoices.clear();editChoices.addAll(preview.answers(answer));
    preview=transcript(observation.toString());
    showTail();
  }
  private String personalized(String raw,VoiceEdits.Result result){
    if(typing==null||spelling!=null&&(spelling.uncertain||spelling.count>0)||
        result!=null&&(result.pending||result.applied>0||!result.resolved.isEmpty()))return raw;
    String text=typing.adaptDictation(raw);
    if(recognition.post==0)return text;
    return PostProcess.apply(text,recognition.post,typing::protectSpeech);
  }
  private void showTail() {
    String visible=preview!=null?preview.text:spelling!=null?spelling.text:observation.toString();
    String initial=visible;
    visible=personalized(visible,preview);
    int n = visible.length();
    boolean pending=preview!=null&&preview.pending;
    boolean waiting=phase==Phase.WAIT||phase==Phase.PAUSING;
    if(pending||!guideButton.isEnabled()&&(phase==Phase.RECORD||phase==Phase.PAUSED))displayGuide(false);
    choicesRow.removeAllViews();
    alternatives.removeAllViews();
    boolean choose=pending&&!waiting;
    choicesBar.setVisibility(choose&&!preview.options.isEmpty()?View.VISIBLE:View.GONE);
    alternatives.setVisibility(choose?View.VISIBLE:View.GONE);
    if(choose){
      for(int i=0;i<preview.options.size();i++)answerButton(preview.options.get(i),i+1);
      answerButton(preview.naturalPending?"Garder l’original":"Ignorer l’ordre",0);
      answerButton("Garder les paroles",-2);
      choicesBar.scrollTo(0,0);
    }
    if(phase==Phase.REVIEW){
      primary.setEnabled(!pending);
      primary.setText(pending?"Choisis une réponse":"Insérer");
      tint(primary,pending?PALE:JADE,pending?MUTED:WHITE);
    }
    if(!waiting){
      if(pending){
        detail.setText(preview.notice+(choose&&!preview.naturalPending&&!preview.options.isEmpty()&&phase==Phase.RECORD?"  Dis « la première » ou « la deuxième ».":""));
        detail.setTextColor(INK);
      }else if(spelling!=null&&spelling.uncertain){
        detail.setText("Épellation incertaine · Vérifie les mots conservés.");
        detail.setTextColor(RED);
      }else if(phase==Phase.PAUSED){
        detail.setText("Micro coupé · Reprends ou termine la dictée.");
        detail.setTextColor(JADE);
      }else if(!initial.equals(visible)){
        detail.setText("Correction apprise · Vérifie le brouillon.");detail.setTextColor(JADE);
      }else if(preview!=null&&!preview.notice.isEmpty()){
        detail.setText(preview.notice);detail.setTextColor(JADE);
      }else if(spelling!=null&&spelling.count>0){
        detail.setText("Épellation · "+spelling.last);detail.setTextColor(JADE);
      }else{
        detail.setText(replacement==null?"« Terminer » écrit dans le champ.":"« Terminer » remplace la sélection.");
        detail.setTextColor(MUTED);
      }
    }
    // The preview is bounded. The editor receives the full transcript once at the end.
    message.setGravity(Gravity.START | Gravity.TOP);
    message.setText(n>650?"… "+visible.substring(n-650):n==0?"Brouillon vide":visible);
    long id = generation;
    scroll.post(
        () -> {
          if (generation == id && (phase == Phase.RECORD || phase == Phase.WAIT || phase==Phase.REVIEW
              ||phase==Phase.PAUSED||phase==Phase.PAUSING))
            scroll.scrollTo(0, message.getHeight());
        });
  }

  private boolean sameEditor(InputConnection connection, long id) {
    EditorInfo field = getCurrentInputEditorInfo();
    return active
        && windowVisible
        && generation == id
        && target == connection
        && connection != null
        && getCurrentInputConnection() == connection
        && voiceField(field)
        && start == atStart
        && end == atEnd
        && (replacement==null ? start==end : replacement.range(start,end))
        && deviceReady();
  }

  private void speechReview(){
    SpeechQuestion q=speechQuestions.peekFirst();
    contextBar.setVisibility(View.GONE);
    displayGuide(false);
    show(Phase.REVIEW,q.proposal.text,"Vérifie avant insertion · "+speechQuestions.size()+" passage(s)","Choisir");
    primary.setEnabled(false);
    choicesRow.removeAllViews();alternatives.removeAllViews();
    choicesBar.setVisibility(View.VISIBLE);alternatives.setVisibility(View.VISIBLE);
    for(String candidate:q.proposal.alternatives){
      Button pick=btn(this,candidate,true,v->resolveSpeech(q,candidate));
      pick.setTextSize(15);pick.setSingleLine(true);pick.setContentDescription("Utiliser "+candidate);
      choicesRow.addView(pick,WRAP_CONTENT,dp(this,48));space(choicesRow,6);
    }
    choicesBar.scrollTo(0,0);
    flex(alternatives,btn(this,"Garder la transcription affichée",false,v->resolveSpeech(q,q.proposal.text)),48,1);
  }
  private void resolveSpeech(SpeechQuestion q,String selected){
    if(phase!=Phase.REVIEW||q!=speechQuestions.peekFirst()||!sameEditor(target,generation))return;
    if(!observation.toString().startsWith(q.proposal.text,q.start)){fail("Passage modifié. Dictée annulée.");return;}
    reviewedSpeech=true;
    observation.replace(q.start,q.start+q.proposal.text.length(),selected);
    speechQuestions.removeFirst();
    if(!speechQuestions.isEmpty()){speechReview();return;}
    preview=transcript(observation.toString());
    show(Phase.REVIEW,"","Vérifie la transcription.","Insérer");
    showTail();
  }
  private void insertResult(String text) {
    long id = generation;
    InputConnection connection = target;
    if (!finishRequested || phase != Phase.WAIT || text.isEmpty() || !sameEditor(connection, id)) {
      fail("Champ indisponible. Aucun texte inséré.");
      return;
    }
    if(!speechQuestions.isEmpty()){speechReview();return;}
    VoiceEdits.Result result=transcript(text);
    if(result==null&&spelling!=null)text=spelling.text;
    if(result!=null){
      if(result.pending){
        if(!text.contentEquals(observation))observation=new StringBuilder(text);
        preview=result;
        show(Phase.REVIEW,"","Vérifie la correction.","Insérer");
        showTail();return;
      }
      text=result.text;
      if(text.isEmpty()){
        discard();reset();detail.setText("Brouillon vide. Aucun texte inséré.");return;
      }
    }
    text=personalized(text,result);
    EditHistory.Selection chosen=replacement;
    CharSequence before = chosen==null ? connection.getTextBeforeCursor(1, 0) : "";
    String inserted=typing.rules().dictation(DictationHelpActivity.insertion(this, before, text),
        spelling==null?Collections.emptyList():spelling.words);
    if(chosen!=null){
      inserted=chosen.replacementText(inserted.trim());
      connection.finishComposingText();
    }
    boolean valid=chosen==null?TextUtils.isEmpty(connection.getSelectedText(0)):chosen.matches(connection);
    if (id != generation) return;
    if (!sameEditor(connection, id) || !valid || inserted.isEmpty()) {
      fail("Champ modifié. Aucun texte inséré.");
      return;
    }
    int insertAt=rangeFrom(),oldEnd=rangeTo();
    EditHistory.Mark mark=typing.edits.before(connection,start,end);
    if(!sameEditor(connection,id)||chosen!=null&&(mark==null||!chosen.matches(connection))){
      fail("Champ modifié. Aucun texte inséré.");return;
    }
    // Respect explicit speech choices, spelling, private fields and manual rules.
    boolean eligible=speechPersonal&&!reviewedSpeech&&typing.speechPermitted()&&
        (spelling==null||!spelling.uncertain&&spelling.count==0)&&
        (result==null||!result.pending&&result.applied==0&&result.resolved.isEmpty())&&
        inserted.length()<=32768&&typing.edits.canInsertVoice(connection,mark,insertAt,oldEnd,inserted.length());
    final String original=inserted;
    if(eligible){
      detail.setText("Vérification de la dictée…");
      HistoryProfile history=typing.history();
      int historyEpoch=HistoryStore.epoch();
      Context app=getApplicationContext();
      Models.WORKER.execute(()->{
        if(generation!=id)return;
        AutoSpeech.Result suggestion=null;
        try{
          PersonalWords.words(app);
          if(autoSpeech==null)autoSpeech=new AutoSpeech(app);
          suggestion=autoSpeech.apply(original,(a,b)->SpeechFeedback.rejected(app,a,b),history);
        }catch(RuntimeException|OutOfMemoryError|LinkageError failure){
          // A missing or unreadable optional index cannot prevent the original insertion.
        }
        AutoSpeech.Result ready=suggestion;
        post(id,()->{
          if(!sameEditor(connection,id)||!finishRequested||phase!=Phase.WAIT||
              !typing.edits.canInsertVoice(connection,mark,insertAt,oldEnd,original.length())){
            fail("Champ modifié. Aucun texte inséré.");return;
          }
          AutoSpeech.Result plan=ready!=null&&typing.speechPermitted()&&historyEpoch==HistoryStore.epoch()
              ?filterVoice(original,ready):null;
          if(plan!=null&&!typing.edits.canInsertVoice(connection,mark,insertAt,oldEnd,plan.text.length())){
            fail("Champ modifié. Aucun texte inséré.");return;
          }
          commitVoice(connection,mark,insertAt,oldEnd,plan==null?original:plan.text,result,plan,id);
        });
      });
      return;
    }
    commitVoice(connection,mark,insertAt,oldEnd,original,result,null,id);
  }

  private AutoSpeech.Result filterVoice(String original,AutoSpeech.Result plan){
    ArrayList<AutoSpeech.Edit> applied=new ArrayList<>(),suggested=new ArrayList<>();
    StringBuilder actual=new StringBuilder();int last=0;
    for(AutoSpeech.Edit edit:plan.applied){
      if(typing.speechProtected(edit))continue;
      actual.append(original,last,edit.a).append(edit.to);last=edit.b;applied.add(edit);
    }
    for(AutoSpeech.Edit edit:plan.suggestions)if(!typing.speechProtected(edit))suggested.add(edit);
    return new AutoSpeech.Result(actual.append(original,last,original.length()).toString(),applied,suggested);
  }

  private void commitVoice(InputConnection connection,EditHistory.Mark mark,int insertAt,int oldEnd,
      String inserted,VoiceEdits.Result result,AutoSpeech.Result plan,long id){
    if(generation!=id||!sameEditor(connection,id))return;
    int expiry=recognition.expiry;
    short[] recent=speechPersonal&&recognition.seconds>0?acousticMemory.detach():null;
    clearSpeech();
    // Consume this session before the editor can synchronously signal a selection change.
    discard();
    reset();
    boolean wrote=false;
    try{wrote=connection.commitText(inserted, 1);}
    finally{if(!wrote&&recent!=null)Arrays.fill(recent,(short)0);}
    if(wrote) {
      typing.edits.record(connection,mark);
      toBoard();
      if(recent!=null){
        if(getCurrentInputConnection()==connection&&active&&windowVisible&&deviceReady()&&voiceField(getCurrentInputEditorInfo())){
          acousticMemory.remember(connection,recent,SystemClock.elapsedRealtime(),expiry);
          Models.MAIN.postDelayed(expireSpeech,expiry*1000L);
        }else Arrays.fill(recent,(short)0);
      }
      if(getCurrentInputConnection()==connection){
        typing.rememberDictation(insertAt,oldEnd,inserted);
        if(result!=null)typing.rememberVoiceEdits(result.changes);
        if(plan!=null&&typing.speechPermitted())speechStrip.present(connection,insertAt,plan);
      }
      message.setText("Texte inséré");
      detail.setText("Relis le texte dans ton application.");
    } else fail("Insertion refusée par l’application.");
  }
}
