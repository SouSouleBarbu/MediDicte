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
import java.util.concurrent.atomic.AtomicInteger;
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

  boolean startVoiceForTest=true,denyTestMic;
  @Override boolean autoVoice(){return startVoiceForTest;}
  private static void finger(Azerty view,int action,float x,float y,long since,long now) {
    MotionEvent event=MotionEvent.obtain(since,now,action,x*view.sx,y*view.sy,0);
    view.onTouchEvent(event);event.recycle();
  }
  static void traceMetformine(Azerty v){
      String w="metformine";long t=SystemClock.uptimeMillis();
      float lastX=0,lastY=0;
      for(int i=0;i<w.length();i++){
        for(Azerty.Key key:v.keys)if(key.title.equalsIgnoreCase(w.substring(i,i+1))){
          float x=key.rect.centerX(),y=key.rect.centerY();
          if(i==0)finger(v,0,x,y,t,t);
          else for(int j=1;j<=9;j++)finger(v,2,lastX+(x-lastX)*j/9,lastY+(y-lastY)*j/9,t,t+((i-1)*9+j)*11);
          lastX=x;lastY=y;
        }
      }
      finger(v,1,lastX,lastY,t,t+920);
  }
  static void checkBoard(Instrumentation test,Bundle out) throws Exception {
    checkBoard(test,out,false);
  }
  static void checkBoard(Instrumentation test,Bundle out,boolean seedVoice) throws Exception {
    AtomicReference<KeyboardCheck> holder=new AtomicReference<>();
    AtomicReference<Azerty> board=new AtomicReference<>();
    AtomicReference<Throwable> fail=new AtomicReference<>();
    CountDownLatch init=new CountDownLatch(1);
    test.runOnMainSync(()->{
      try{
        KeyboardCheck k=new KeyboardCheck(test.getTargetContext());holder.set(k);k.toBoard();k.onWindowShown();
        Typing typing=(Typing)k.field("typing").get(k);Azerty v=typing.board;board.set(v);
        if(seedVoice)typing.rememberDictation(0,"Message confidentiel. Metformine mentionnée.");
        // JournalCheck reuses the board fixture with collection on and its own voice sample.
        // Exercise the standalone memory check independently while collection is off.
        int flags=k.info.imeOptions;
        if(!typing.tracking())try {
          v.prefs.edit().putBoolean("ctxPhrase",true).putBoolean("ctxMedical",true).putBoolean("ctxVoice",true).apply();
          typing.rememberDictation(0,"La douleur diminue.");
          SwipeContext.Hint h=typing.hint("Traitement par ");
          if(h.mask!=7||h.kind!=2||!h.spoken.contains("douleur"))throw new AssertionError("Indices du clavier");
          typing.forget();
          if(!typing.hint("").spoken.isEmpty())throw new AssertionError("Mémoire après sortie");
          k.info.imeOptions=flags|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
          typing.rememberDictation(0,"Nouvelle consultation");
          if(!typing.hint("Traitement par ").empty())throw new AssertionError("Champ privé");
          out.putString("context_lifecycle","PASS");
        }finally{
          k.info.imeOptions=flags;
          v.prefs.edit().remove("ctxPhrase").remove("ctxMedical").remove("ctxVoice").apply();
          typing.forget();
        }
        k.checkInsets(v,out);
        k.capture(test,"keys");Glide.prepare(test.getTargetContext(),init::countDown);
      }catch(Throwable e){fail.set(e);init.countDown();}
    });
    if(!init.await(15,TimeUnit.SECONDS))throw new AssertionError("Moteur non prêt");
    if(fail.get()!=null)throw new Exception(fail.get());
    if(!Glide.ready())throw new AssertionError("JNI: assets");
    Azerty v=board.get();KeyboardCheck k=holder.get();
    test.runOnMainSync(()->{
      long t=SystemClock.uptimeMillis();finger(v,0,58,208,t,t);finger(v,1,58,208,t,t+40);
      finger(v,0,1020,508,t,t);v.hold();finger(v,1,1020,508,t,t+210);
    });
    if(!"1/".contentEquals(k.editor.getEditable())||Azerty.HOLD_MS!=200)throw new AssertionError("Chiffre et symbole");
    out.putString("numberAndSymbol","PASS");
    String left=seedVoice?"Exemple caché TRAITEMENT par ":"traitement par ";
    test.runOnMainSync(()->{
      k.editor.getEditable().clear();k.editor.commitText(left,1);
      k.onUpdateSelection(0,0,left.length(),left.length(),-1,-1);
      traceMetformine(v);
    });
    CountDownLatch read=new CountDownLatch(1);
    Glide.prepare(test.getTargetContext(),read::countDown);
    if(!read.await(8,TimeUnit.SECONDS))throw new AssertionError("Geste expiré");
    test.runOnMainSync(()->{
      try{
        k.capture(test,"predictions");
        if(!(left+"metformine").contentEquals(k.editor.getEditable())||v.suggestions.length<2)
          throw new AssertionError("Départ M: "+k.editor.getEditable());
        k.onUpdateSelection(left.length(),left.length(),left.length()+10,left.length()+10,-1,-1);
        v.host.action("undo");
        if(!left.contentEquals(k.editor.getEditable()))throw new AssertionError("annulation");
        k.onWindowHidden();
      }catch(Throwable e){fail.set(e);}
    });
    if(fail.get()!=null)throw new Exception(fail.get());
    out.putString("metformineSwipeAndUndo","PASS");
  }

  private short[] recording;
  private boolean unlocked = true;

  @Override
  boolean deviceReady() {
    // All IME events here are simulated against an isolated editor and packaged PCM.
    return unlocked;
  }

  final CountDownLatch endOfSpeech = new CountDownLatch(1);
  final CountDownLatch stopPressed = new CountDownLatch(1);

  // This service double never has a microphone. Simulate the granted state
  // for the PCM lifecycle test without granting access to the actual sensor.
  @Override public int checkSelfPermission(String permission) {
    if(android.Manifest.permission.RECORD_AUDIO.equals(permission))
      return denyTestMic?android.content.pm.PackageManager.PERMISSION_DENIED:android.content.pm.PackageManager.PERMISSION_GRANTED;
    return super.checkSelfPermission(permission);
  }

  @Override
  Input microphone() {
    if(pauseSource!=null)return pauseSource.open();
    if (recording == null) throw new AssertionError("This test never records from the device");
    return new Input() {
      int at;
      final long begin = SystemClock.elapsedRealtime();

      public int read(short[] dst) {
        if (at == recording.length) {
          endOfSpeech.countDown();
          try {
            // Leave time for the 10 s live-preview deadline and the off-screen capture.
            if (!stopPressed.await(15, TimeUnit.SECONDS)) throw new IllegalStateException();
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
            k.onWindowShown();
            if (!"Terminer".contentEquals(((Button) k.field("primary").get(k)).getText()))
              throw new AssertionError("No auto-start");
            out.putString("autoStart", "PASS");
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
              throw new AssertionError("Committed before the stop action");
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
    CountDownLatch inserted = new CountDownLatch(1);
    Handler main = new Handler(Looper.getMainLooper());
    main.post(
        new Runnable() {
          public void run() {
            try {
              Button next = (Button) k.field("primary").get(k);
              if (k.editor.getEditable().length() == 0) {
                if (SystemClock.elapsedRealtime() - stopped > 30000)
                  throw new AssertionError("No automatic insertion");
                main.postDelayed(this, 100);
                return;
              }
              String text = k.editor.getEditable().toString();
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
              if (!"Nouvelle dictée".contentEquals(next.getText()))
                throw new AssertionError("Microphone still open");
              k.capture(test, "done");
              k.onStartInput(k.info, true);
              k.onStartInputView(k.info, true);
              k.onWindowShown();
              if (!"Nouvelle dictée".contentEquals(next.getText())
                  || !text.contentEquals(k.editor.getEditable()))
                throw new AssertionError("Editor restart reopened mic or changed text");
              out.putInt("insertedChars", text.length());
              out.putString("continuousInsertion", "PASS");
            } catch (Throwable t) {
              error.set(t);
            }
            inserted.countDown();
          }
        });
    if (!inserted.await(35, TimeUnit.SECONDS)) throw new AssertionError("Insertion timeout");
    if (error.get() != null) throw new Exception(error.get());
  }

  private static <T> T onUi(Instrumentation test,Callable<T> action)throws Exception{
    FutureTask<T> task=new FutureTask<>(action);
    test.runOnMainSync(task);
    return task.get();
  }

  private void clickTool(String label){
    java.util.ArrayList<View> buttons=new java.util.ArrayList<>();
    tools.findViewsWithText(buttons,label,View.FIND_VIEWS_WITH_TEXT);
    for(View v:buttons){
      if(v instanceof Button b&&label.contentEquals(b.getText())&&b.getVisibility()==View.VISIBLE
          &&b.isEnabled()&&b.performClick())return;
    }
    throw new AssertionError("Action inaccessible : "+label);
  }

  // Use the packaged speech sample through the real recorder loop, recognizer, rule and editor.
  static void verifySelectionSpeech(Instrumentation test,short[] pcm,Bundle out)throws Exception{
    String left="Avant ",right=" Suite",original=left+"erreur."+right;
    int from=left.length(),to=original.length()-right.length();
    KeyboardCheck k=onUi(test,()->new KeyboardCheck(test.getTargetContext()));
    try{
      onUi(test,()->{
        k.recording=pcm;
        k.toBoard();k.onWindowShown();
        k.editor.commitText(original,1);
        k.editor.setSelection(from,to);
        k.onUpdateSelection(0,0,from,to,-1,-1);
        k.openSelection();
        k.capture(test,"selection");
        k.clickTool("Remplacer par dictée");
        Button stop=(Button)k.field("primary").get(k);
        if(!"Terminer".contentEquals(stop.getText()))throw new AssertionError("Dictée non démarrée");
        return null;
      });
      if(!k.endOfSpeech.await(30,TimeUnit.SECONDS))throw new AssertionError("Capture PCM interrompue");
      onUi(test,()->{
        if(!original.contentEquals(k.editor.getEditable()))throw new AssertionError("Remplacement prématuré");
        Button stop=(Button)k.field("primary").get(k);
        if(!"Terminer".contentEquals(stop.getText())||!stop.performClick())
          throw new AssertionError("Arrêt de la dictée indisponible");
        return null;
      });
      k.stopPressed.countDown();
      long timeout=SystemClock.elapsedRealtime()+30000;
      while(onUi(test,()->k.field("phase").get(k)==Phase.WAIT)){
        if(SystemClock.elapsedRealtime()>=timeout)throw new AssertionError("Transcription trop longue");
        Thread.sleep(50);
      }
      onUi(test,()->{
        String text=k.editor.getEditable().toString();
        if(!text.equals(left+"ACFA."+right)&&!text.equals(left+"ACFA"+right))
          throw new AssertionError("Remplacement dicté incorrect : "+text+" / "
              +((TextView)k.field("detail").get(k)).getText());
        k.onUpdateSelection(from,to,android.text.Selection.getSelectionStart(k.editor.getEditable()),
            android.text.Selection.getSelectionEnd(k.editor.getEditable()),-1,-1);
        k.openTools();
        k.clickTool("Annuler");
        if(!original.contentEquals(k.editor.getEditable())
            ||android.text.Selection.getSelectionStart(k.editor.getEditable())!=from
            ||android.text.Selection.getSelectionEnd(k.editor.getEditable())!=to)
          throw new AssertionError("Annulation incomplète du remplacement dicté");
        out.putString("selection_speech_text",text);
        out.putString("selection_speech","PASS");
        return null;
      });
    }finally{
      k.stopPressed.countDown();
      test.runOnMainSync(k::onWindowHidden);
    }
  }

  // Replay common01 through the recorder, silence detector and local speech model.
  // Only key events and the audio source are simulated, never the transcription.
  static void verifyVoiceStop(Instrumentation test,short[] pcm,Bundle out)throws Exception{
    KeyboardCheck k=onUi(test,()->new KeyboardCheck(test.getTargetContext()));
    try{
      onUi(test,()->{k.recording=pcm;k.onWindowShown();return null;});
      long limit=SystemClock.elapsedRealtime()+24000;
      boolean seenLeft=false,seenRight=false;
      while(true){
        String[] now=onUi(test,()->new String[]{k.field("phase").get(k).toString(),
            k.field("observation").get(k).toString(),k.editor.getEditable().toString(),
            ((TextView)k.field("message").get(k)).getText().toString()});
        if(now[0].equals("RECORD")){
          if(!now[2].isEmpty())throw new AssertionError("Écriture avant validation");
          if(now[3].equals("Douleur au genou gauche."))seenLeft=true;
          if(now[3].equals("Douleur au genou droit."))seenRight=true;
        }else if(now[0].equals("WAIT")){
          out.putString("steps_raw",now[1]);k.stopPressed.countDown();
        }else if(!now[2].isEmpty()){
          out.putString("steps_inserted",now[2]);
          if(!seenLeft||!seenRight||!now[2].equals("Douleur au genou droit."))
            throw new AssertionError("Aperçu initial "+seenLeft+", corrigé "+seenRight+", insertion "+now[2]);
          out.putString("steps_medical","PASS");return;
        }
        if(SystemClock.elapsedRealtime()>limit)throw new AssertionError("Commande de fin sans insertion "+Arrays.toString(now));
        Thread.sleep(25);
      }
    }finally{
      k.stopPressed.countDown();
      test.runOnMainSync(k::onWindowHidden);
    }
  }

  static void verifyLiveEdit(Instrumentation test,short[] pcm,Bundle out)throws Exception{
    KeyboardCheck k=onUi(test,()->new KeyboardCheck(test.getTargetContext()));
    try{
      onUi(test,()->{
        k.recording=pcm;
        k.onWindowShown();
        if(!"Terminer".contentEquals(((Button)k.field("primary").get(k)).getText()))
          throw new AssertionError("Correction en direct, dictée non démarrée");
        return null;
      });
      if(!k.endOfSpeech.await(30,TimeUnit.SECONDS))throw new AssertionError("Piste interrompue");
      long previewDeadline=SystemClock.elapsedRealtime()+10000;
      while(true){
        boolean stopped=onUi(test,()->{
          if(k.editor.getEditable().length()!=0)
            throw new AssertionError("Insertion avant Terminer");
          String preview=((TextView)k.field("message").get(k)).getText().toString();
          String check=preview.toLowerCase(Locale.FRENCH);
          if(!check.contains("mardi")||check.contains("lundi")||check.contains("corrig")){
            if(SystemClock.elapsedRealtime()>=previewDeadline)
              throw new AssertionError("Aperçu non corrigé avant Terminer, obtenu « "+preview+" »");
            return false;
          }
          Button stop=(Button)k.field("primary").get(k);
          if(k.field("phase").get(k)!=Phase.RECORD||!"Terminer".contentEquals(stop.getText()))
            throw new AssertionError("Dictée arrêtée avant la correction");
          out.putString("voice_edits_live_preview",preview);
          k.capture(test,"voiceLive");
          if(!stop.performClick())throw new AssertionError("Terminer inaccessible");
          return true;
        });
        if(stopped)break;
        Thread.sleep(35);
      }
      k.stopPressed.countDown();
      long deadline=SystemClock.elapsedRealtime()+30000;
      while(onUi(test,()->k.field("phase").get(k)==Phase.WAIT)){
        if(SystemClock.elapsedRealtime()>=deadline)throw new AssertionError("Transcription trop longue");
        Thread.sleep(50);
      }
      onUi(test,()->{
        String text=k.editor.getEditable().toString();
        out.putString("voice_edits_live_inserted",text);
        String words=text.toLowerCase(Locale.FRENCH).replaceAll("[^\\p{L}]+"," ").trim();
        if(!words.equals("rendez vous mardi"))
          throw new AssertionError("Insertion corrigée attendue « Rendez-vous mardi », obtenu « "+text+" »");
        k.onUpdateSelection(0,0,android.text.Selection.getSelectionStart(k.editor.getEditable()),
            android.text.Selection.getSelectionEnd(k.editor.getEditable()),-1,-1);
        k.openTools();
        k.clickTool("Annuler");
        if(k.editor.getEditable().length()!=0||android.text.Selection.getSelectionStart(k.editor.getEditable())!=0
            ||android.text.Selection.getSelectionEnd(k.editor.getEditable())!=0)
          throw new AssertionError("Annulation incomplète de la dictée corrigée");
        out.putString("voice_edits_live","PASS");
        return null;
      });
    }finally{
      k.stopPressed.countDown();
      test.runOnMainSync(k::onWindowHidden);
    }
  }

  // Each microphone opening consumes exactly one utterance. Once the samples
  // run out, keep returning short blocks of silence until the recorder stops.
  // In particular, the source itself cannot implement the pause under test.
  private PauseSource pauseSource;
  private static final class PauseSource {
    final short[][] sounds;
    final AtomicInteger opens=new AtomicInteger(),closes=new AtomicInteger(),reads=new AtomicInteger();
    final CountDownLatch[] played={new CountDownLatch(1),new CountDownLatch(1)};
    PauseSource(short[] start,short[] end){sounds=new short[][]{start,end};}
    Input open(){
      int number=opens.getAndIncrement();
      if(number>=sounds.length||closes.get()!=number)throw new IllegalStateException("Ouvertures du micro");
      short[] sound=sounds[number];
      return new Input(){
        private int at;
        public int read(short[] dst){
          reads.incrementAndGet();
          if(closes.get()!=number)throw new IllegalStateException("Lecture après fermeture");
          if(at==sound.length){
            played[number].countDown();
            Arrays.fill(dst,(short)0);
            SystemClock.sleep(20);
            return Math.min(dst.length,Engine.RATE/50);
          }
          int n=Math.min(dst.length,sound.length-at);
          System.arraycopy(sound,at,dst,0,n);
          at+=n;
          SystemClock.sleep(5);
          return n;
        }
        public void close(){closes.incrementAndGet();}
      };
    }
    void expectClosed(int n){
      if(opens.get()!=n||closes.get()!=n)
        throw new AssertionError("Micro ouvert "+opens.get()+" fois, libéré "+closes.get()+" fois, attendu "+n);
    }
    void awaitSound(int index)throws Exception{
      if(!played[index].await(12,TimeUnit.SECONDS))throw new AssertionError("Lecture interrompue, piste "+index);
    }
  }

  private void voiceClick(String name,String text)throws Exception{
    Button b=(Button)field(name).get(this);
    if(!b.isEnabled()||b.getVisibility()!=View.VISIBLE||!text.contentEquals(b.getText())||!b.performClick())
      throw new AssertionError("Commande inaccessible "+text+" en "+field("phase").get(this));
  }
  private void awaitPhase(Instrumentation test,Phase expected)throws Exception{
    long deadline=SystemClock.elapsedRealtime()+25000;
    while(!onUi(test,()->field("phase").get(this)==expected)){
      if(SystemClock.elapsedRealtime()>=deadline){
        String state=onUi(test,()->field("phase").get(this)+" "+
            ((TextView)field("detail").get(this)).getText());
        throw new AssertionError("Phase attendue "+expected+", obtenu "+state);
      }
      Thread.sleep(25);
    }
  }

  static void verifyPause(Instrumentation test,short[] startPcm,short[] endPcm,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))
      throw new AssertionError("Copie de test requise");
    for(String action:new String[]{"resume","finish","cancel"}){
      boolean resume=action.equals("resume"),cancel=action.equals("cancel");
      KeyboardCheck k=onUi(test,()->new KeyboardCheck(test.getTargetContext()));
      PauseSource source=new PauseSource(startPcm,endPcm);
      AtomicInteger insertions=new AtomicInteger();
      try{
        onUi(test,()->{
          android.text.Editable editor=k.editor.getEditable();
          editor.setSpan(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
              if(count>0)insertions.incrementAndGet();
            }
            public void afterTextChanged(android.text.Editable s){}
          },0,0,android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE);
          k.pauseSource=source;k.onWindowShown();
          return null;
        });
        source.awaitSound(0);
        onUi(test,()->{
          if(k.field("phase").get(k)!=Phase.RECORD)throw new AssertionError("Micro non démarré");
          k.voiceClick("pauseButton","Pause");
          if(k.field("phase").get(k)!=Phase.PAUSING)throw new AssertionError("Arrêt en cours non signalé");
          return null;
        });
        k.awaitPhase(test,Phase.PAUSED);
        source.expectClosed(1);
        int reads=source.reads.get();
        Thread.sleep(220);
        onUi(test,()->{
          source.expectClosed(1);
          if(reads==0||source.reads.get()!=reads)throw new AssertionError("Lecture pendant la pause");
          String preview=((TextView)k.field("message").get(k)).getText().toString();
          if(!preview.equals("Douleur au genou gauche."))throw new AssertionError("Aperçu en pause "+preview);
          if(insertions.get()!=0||k.editor.getEditable().length()!=0)throw new AssertionError("Écriture à la pause");
          if(resume){
            k.capture(test,"paused");
            k.voiceClick("pauseButton","Reprendre");
            if(k.field("phase").get(k)!=Phase.RECORD||
                !preview.contentEquals(((TextView)k.field("message").get(k)).getText()))
              throw new AssertionError("Brouillon perdu à la reprise");
          }else if(cancel)k.voiceClick("secondary","Annuler");
          else k.voiceClick("primary","Terminer");
          return null;
        });
        if(resume){
          source.awaitSound(1);
          onUi(test,()->{
            if(k.editor.getEditable().length()!=0||insertions.get()!=0)
              throw new AssertionError("Insertion avant Terminer");
            k.voiceClick("primary","Terminer");return null;
          });
        }
        k.awaitPhase(test,Phase.IDLE);
        source.expectClosed(resume?2:1);
        String result=onUi(test,()->k.editor.getEditable().toString());
        String expected=cancel?"":resume?"Douleur au genou droit.":"Douleur au genou gauche.";
        if(!expected.equals(result)||insertions.get()!=(cancel?0:1))
          throw new AssertionError("Après "+action+" obtenu « "+result+" », insertions "+insertions.get());
        out.putString("pause_"+action,"PASS");
        if(resume)out.putString("pause_inserted",result);
      }finally{test.runOnMainSync(k::onWindowHidden);}
    }
    out.putString("pause_release","PASS");
  }
  static void verifySpelling(Instrumentation test,short[] sample,Bundle out)throws Exception{
    KeyboardCheck k=onUi(test,()->new KeyboardCheck(test.getTargetContext()));
    PauseSource source=new PauseSource(sample,new short[0]);
    try{
      onUi(test,()->{k.pauseSource=source;k.onWindowShown();return null;});
      source.awaitSound(0);
      onUi(test,()->{k.voiceClick("pauseButton","Pause");return null;});
      k.awaitPhase(test,Phase.PAUSED);
      source.expectClosed(1);
      onUi(test,()->{
        String text=((TextView)k.field("message").get(k)).getText().toString();
        out.putString("spell_integration_preview",text);
        if(!"ACFA.".equals(text)||k.editor.getEditable().length()!=0)
          throw new AssertionError("Aperçu de la piste épelée "+text);
        k.voiceClick("primary","Terminer");
        if(!"ACFA.".contentEquals(k.editor.getEditable()))throw new AssertionError("Insertion du sigle");
        return null;
      });
      source.expectClosed(1);
      out.putString("spell_integration","PASS");
    }finally{test.runOnMainSync(k::onWindowHidden);}
  }

  private void checkInsets(Azerty board,Bundle result){
    if(Build.VERSION.SDK_INT<30)return;
    for(int[] sample:new int[][]{{63,126,126},{63,126,126},{126,63,126},{0,0,0},{63,126,126},{0,0,0}}){
      WindowInsets wi=new WindowInsets.Builder()
          .setInsets(WindowInsets.Type.navigationBars(),android.graphics.Insets.of(0,0,0,sample[0]))
          .setInsets(WindowInsets.Type.mandatorySystemGestures(),android.graphics.Insets.of(0,0,0,sample[1]))
          .build();
      root.dispatchApplyWindowInsets(wi);
      root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
      root.layout(0,0,1080,root.getMeasuredHeight());
      int navTop=root.getHeight()-sample[2];
      if(root.getPaddingBottom()!=sample[2]||board.getBottom()!=navTop)
        throw new AssertionError("Bande de navigation");
      for(Azerty.Key key:board.keys)if(Math.ceil((key.rect.bottom+12)*board.sy)>navTop)
        throw new AssertionError("Touche dans la navigation");
    }
    result.putString("navigation_insets","PASS");
  }

  void capture(Instrumentation test, String name) throws Exception {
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
      String data=android.util.Base64.encodeToString(file.toByteArray(),android.util.Base64.NO_WRAP);
      // A dense emoji page may exceed the instrumentation status transaction size.
      int chunk="emoji_grid".equals(name)?60000:data.length();
      for(int start=0;start<data.length();start+=chunk){
        android.os.Bundle image=new android.os.Bundle();
        image.putString(data.length()<=chunk?name:name+"_"+(start/chunk),
            data.substring(start,Math.min(start+chunk,data.length())));
        test.sendStatus(1,image);
      }
    }
    bm.recycle();
  }

  private Field field(String name) throws Exception {
    Field f = DictationService.class.getDeclaredField(name);
    f.setAccessible(true);
    return f;
  }

  private void check(Instrumentation c) throws Exception {
    Button primary = (Button) field("primary").get(this);
    Button cancel = (Button) field("secondary").get(this);
    recording = new short[16000];
    stopPressed.countDown();
    if (!"Nouvelle dictée".contentEquals(primary.getText()))
      throw new AssertionError("Recording before opening");
    onWindowShown();
    if (!"Terminer".contentEquals(primary.getText())) throw new AssertionError("Not recording");
    capture(c, "idle");
    cancel.performClick();
    onStartInputView(info, true);
    onWindowShown();
    if (!"Nouvelle dictée".contentEquals(primary.getText())) throw new AssertionError("Cancel");
    primary.performClick();
    if (!"Terminer".contentEquals(primary.getText())) throw new AssertionError("Manual retry");
    onUpdateSelection(0, 0, 1, 1, -1, -1);
    if (!"Nouvelle dictée".contentEquals(primary.getText()))
      throw new AssertionError("Moved cursor");
    onWindowHidden();
    onWindowShown();
    onStartInput(info, false);
    onStartInputView(info, false);
    if (!"Terminer".contentEquals(primary.getText())) throw new AssertionError("Reopen");
    onWindowHidden();
    info.inputType = 0x81;
    onStartInput(info, false);
    onStartInputView(info, false);
    onWindowShown();
    if (!"Changer de clavier".contentEquals(primary.getText()))
      throw new AssertionError("Password");
    onWindowHidden();
    info.inputType = 1;
    info.initialSelEnd = 4;
    onStartInput(info, false);
    onStartInputView(info, false);
    onWindowShown();
    if (field("target").get(this) != null) throw new AssertionError("Selected range");
    onWindowHidden();
    info.initialSelEnd = 0;
    unlocked = false;
    onStartInput(info, false);
    onStartInputView(info, false);
    onWindowShown();
    if (field("target").get(this) != null || editor.getEditable().length() != 0)
      throw new AssertionError("Locked device or accidental insertion");
    onWindowHidden();
  }

  static void verify(Instrumentation i) throws Exception {
    AtomicReference<Throwable> error = new AtomicReference<>();
    i.runOnMainSync(
        () -> {
          try {
            new KeyboardCheck(i.getTargetContext()).check(i);
          } catch (Throwable e) {
            error.set(e);
          }
        });
    if (error.get() != null) throw new Exception(error.get());
  }
}
