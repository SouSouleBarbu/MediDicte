package org.diclair.ime;

import android.app.Instrumentation;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import static android.text.InputType.*;

/** Synthetic local editor. Never attach these checks to the production input method. */
final class NextWordCheck {
  private static final String PREDICT="nextWords", ACCENTS="autoAccents";
  private final KeyboardCheck service;
  private final Typing typing;
  private final Azerty board;
  private int anchor,head;

  private static <T> T ui(Instrumentation test,Callable<T> code)throws Exception{
    FutureTask<T> task=new FutureTask<>(code);
    test.runOnMainSync(task);
    return task.get();
  }
  private NextWordCheck(Instrumentation test)throws Exception{
    service=new KeyboardCheck(test.getTargetContext());
    Field field=DictationService.class.getDeclaredField("typing");
    field.setAccessible(true);
    typing=(Typing)field.get(service);
    board=typing.board;
  }
  private void open(int type){
    service.onWindowHidden();
    service.editor.getEditable().clear();
    Selection.setSelection(service.editor.getEditable(),0);
    service.info.initialSelStart=service.info.initialSelEnd=anchor=head=0;
    service.info.inputType=type;
    service.onStartInput(service.info,false);
    service.onStartInputView(service.info,false);
    if(EditorMode.detect(service.info)==EditorMode.TEXT)service.toBoard();
    service.onWindowShown();
    service.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    service.root.layout(0,0,1080,service.root.getMeasuredHeight());
  }
  // BaseInputConnection does not dispatch the editor's cursor notifications.
  private void sync(){
    int a=Selection.getSelectionStart(service.editor.getEditable());
    int b=Selection.getSelectionEnd(service.editor.getEditable());
    if(anchor!=a||head!=b)service.onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void type(String text){
    for(int i=0;i<text.length();i++){typing.action(text.substring(i,i+1));sync();}
  }
  private void touch(float x,float y){
    long t=SystemClock.uptimeMillis();
    for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
      MotionEvent e=MotionEvent.obtain(t,t+50L*action,action,x*board.sx,y*board.sy,0);
      try{board.onTouchEvent(e);}finally{e.recycle();}
    }
    sync();
  }
  private void tap(String key){
    for(Azerty.Key item:board.keys)if(item.title.equalsIgnoreCase(key)){
      touch(item.rect.centerX(),item.rect.centerY());return;
    }
    throw new AssertionError("Touche absente "+key);
  }
  private void expect(String expected){
    if(!expected.contentEquals(service.editor.getEditable())||anchor!=expected.length()||head!=anchor)
      throw new AssertionError("Texte ou curseur inattendu après la saisie fictive de « "+expected+" »");
  }
  private void sentence(String text){
    open(TYPE_CLASS_TEXT);type(text);expect(text);
  }
  private void testPrediction(Instrumentation test,String prefix,String word,boolean choose)throws Exception{
    ui(test,()->{sentence(prefix+" ");return null;});
    long end=SystemClock.elapsedRealtime()+8000;
    do{
      boolean done=ui(test,()->{
        String[] suggestions=board.suggestions;
        int index=Arrays.asList(suggestions).indexOf(word);
        if(index<0)return false;
        if(suggestions.length!=3||new HashSet<>(Arrays.asList(suggestions)).size()!=3)
          throw new AssertionError("Trois propositions distinctes attendues après « "+prefix+" »");
        for(String candidate:suggestions)if(candidate==null||candidate.trim().isEmpty())
          throw new AssertionError("Proposition vide");
        expect(prefix+" ");
        if(choose){
          // Use the physical suggestion strip including its two side controls.
          touch(120+(index+.5f)*816/suggestions.length,64);
          String sentence=prefix+" "+word;
          if(!sentence.contentEquals(service.editor.getEditable()))expect(sentence+" ");
          else expect(sentence);
          if(word.equals("suis")){
            tap("a");expect(sentence+" à");tap("v");expect(sentence+" av");
          }else{tap("p");expect(sentence+" p");}
        }
        return true;
      });
      if(done)return;
      Thread.sleep(25);
    }while(SystemClock.elapsedRealtime()<end);
    throw new AssertionError("Proposition « "+word+" » absente après « "+prefix+" »");
  }
  private void accents(){
    sentence("Je suis ");tap("a");expect("Je suis à");
    tap("space");expect("Je suis à ");
    sentence("Je suis ");tap("a");expect("Je suis à");
    tap("v");expect("Je suis av");tap("e");tap("c");expect("Je suis avec");
    sentence("Il ");tap("a");expect("Il a");tap("space");expect("Il a ");
    sentence("Le patient ");tap("a");expect("Le patient a");
    sentence("Il y ");tap("a");expect("Il y a");
    sentence("Je suis ");type("arrivé");expect("Je suis arrivé");
    sentence("Je suis ");type("au");expect("Je suis au");
    sentence("Je suis ");type("ACFA");expect("Je suis ACFA");
    sentence("Je suis ");type("à");tap("del");expect("Je suis ");
    sentence("Je suis ");type("deja");expect("Je suis déjà");
    tap("del");expect("Je suis deja");
    sentence("Je suis ");type("tres");expect("Je suis très");
    sentence("Mal de ");type("tete");expect("Mal de tête");
    sentence("Je suis ");type("a");typing.action("undo");sync();expect("Je suis ");
    typing.action("redo");sync();expect("Je suis à");
    sentence("Je suis ");type("a");tap("del");tap("del");expect("Je suis ");
    sentence("Je suis ");tap("a");expect("Je suis à");
    tap("del");expect("Je suis a");tap("space");expect("Je suis a ");
    sentence("Je suis XX");Selection.setSelection(service.editor.getEditable(),8,10);sync();
    typing.action("a");sync();expect("Je suis a");
    board.prefs.edit().putBoolean(ACCENTS,false).apply();
    sentence("Je suis ");tap("a");expect("Je suis a");tap("space");expect("Je suis a ");
    board.prefs.edit().putBoolean(ACCENTS,true).apply();
    for(int variation:new int[]{TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_VARIATION_URI,TYPE_TEXT_VARIATION_EMAIL_ADDRESS}){
      open(TYPE_CLASS_TEXT|variation);
      type("Je suis a");expect("Je suis a");
      if(board.suggestions.length!=0)throw new AssertionError("Propositions dans un champ spécialisé");
    }
  }
  // Separate instrumentation entry point. Never run this with the normal keyboard
  // package, a live editor, actual history files or a connected microphone.
  static void adaptiveEditor(Instrumentation test,Bundle out)throws Exception{
    profileEditor(test,out,false);
  }
  static void messagingEditor(Instrumentation test,Bundle out)throws Exception{
    profileEditor(test,out,true);
  }
  private static void profileEditor(Instrumentation test,Bundle out,boolean messaging)throws Exception{
    android.content.Context app=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(app.getPackageName()))
      throw new AssertionError("adaptive_package");
    SharedPreferences style=app.getSharedPreferences("history-import-v1",0);
    String oldMode=style.getString("nextMode",null);
    String oldBrowser=style.getString("medicalBrowser",null);
    Set<String> oldApps=messaging?style.getStringSet("medicalApps",null):null;
    if(oldApps!=null)oldApps=new HashSet<>(oldApps);
    boolean hadFirst=style.contains("nextFirst"),oldFirst=style.getBoolean("nextFirst",false);
    SharedPreferences keys=app.getSharedPreferences("azerty",0);
    String[] options={PREDICT,"ctxPhrase","contacts"};
    boolean[] present=new boolean[options.length],previous=new boolean[options.length];
    for(int i=0;i<options.length;i++){
      present[i]=keys.contains(options[i]);previous[i]=keys.getBoolean(options[i],false);
    }
    if(HistoryStore.busy()||Journal.prefs(app).getBoolean("on",false))
      throw new AssertionError("adaptive_isolation");
    HistoryProfile.Builder training=new HistoryProfile.Builder(new HashSet<>(
        Arrays.asList("je","suis","libre","lundi","mardi","mercredi")));
    for(String day:new String[]{"lundi","mardi","mercredi"})training.accept("Je suis libre "+day);
    HistoryProfile synthetic=training.finish();
    if(synthetic.count("je suis libre")!=3)throw new AssertionError("adaptive_fixture");
    PharmaLexicon.medicines(app);
    Field active=HistoryStore.class.getDeclaredField("active");active.setAccessible(true);
    Field predicting=Azerty.class.getDeclaredField("predicting");predicting.setAccessible(true);
    HistoryProfile saved=(HistoryProfile)active.get(null);
    NextWordCheck[] holder=new NextWordCheck[1];
    try{
      // Exercise the built-in list even if this isolated installation had a custom selection.
      if(oldApps!=null&&!style.edit().remove("medicalApps").commit())
        throw new AssertionError("messaging_defaults");
      keys.edit().putBoolean(PREDICT,true).putBoolean("ctxPhrase",true).putBoolean("contacts",false).apply();
      active.set(null,synthetic);
      NextWordCheck check=ui(test,()->{
        NextWordCheck c=new NextWordCheck(test);
        holder[0]=c;
        c.service.startVoiceForTest=false;c.service.denyTestMic=true;
        c.service.info.packageName="org.example.notes";
        c.service.info.privateImeOptions=null;c.service.info.imeOptions=0;
        return c;
      });
      String custom="org.example.cabinet";
      String[] apps={"org.example.notes","com.whatsapp","com.whatsapp.fake","com.whatsapp.w4b",
                     "com.google.android.apps.messaging","com.samsung.android.messaging",
                     "com.whatsapp","com.whatsapp","org.example.notes","com.google.android.apps.messaging",
                     "org.mozilla.firefox","com.android.chrome",
                     "com.mobicrea.vidal","com.jle.urgdegarde2023_2024","com.nhcps.medicode",
                     "com.esccardio.escpocketguidelines","com.mobicrea.vidal.fake",
                     custom,custom,custom};
      NextMode[] modes=messaging?new NextMode[apps.length]:new NextMode[]{
          NextMode.PRUDENT,NextMode.PRUDENT,NextMode.PRIORITY,NextMode.PRIORITY,
          NextMode.ADAPTIVE,NextMode.ADAPTIVE,NextMode.ADAPTIVE};
      if(messaging){
        Arrays.fill(modes,NextMode.ADAPTIVE);
        modes[6]=NextMode.PRUDENT;
      }
      boolean[] medical={false,true,false,true,false,true,false};
      boolean[] learned=messaging?new boolean[]{false,true,false,true,true,true,false,true,false,true,false,true,
                                               false,false,false,false,true,true,false,true}
                                 :new boolean[]{false,false,true,true,true,false,true};
      String lane=messaging?"messaging":"adaptive";
      long limit=SystemClock.elapsedRealtime()+30000;
      for(int i=0;i<modes.length;i++){
        final int index=i;
        String prefix=(messaging?i<10:medical[i])?"En consultation je suis":"Je suis";
        ui(test,()->{
          HistoryStore.mode(app,modes[index]);
          if(messaging){
            // Same app and same text before selection, while selected, and after removal.
            if(index>=apps.length-2){
              boolean select=index==apps.length-2;
              Set<String> selected=new HashSet<>(HistoryStore.medicalApps(app));
              if(select)selected.add(custom);else selected.remove(custom);
              HistoryStore.medicalApps(app,selected);
              if(HistoryStore.medicalApps(app).contains(custom)!=select)
                throw new AssertionError("messaging_custom_app");
            }
            if(index==10){
              HistoryStore.medicalBrowser(app,"org.mozilla.firefox");
              if(!"org.mozilla.firefox".equals(HistoryStore.medicalBrowser(app)))
                throw new AssertionError("messaging_browser");
            }
            if(index==8||index==9){
              // Queue a real prediction for the opposite package before the switch.
              // Keep the text identical so stale results cannot hide behind a prefix change.
              check.service.info.packageName=apps[index-1];
              check.open(TYPE_CLASS_TEXT);check.type(prefix);check.tap("space");
              java.lang.reflect.Method pending=Typing.class.getDeclaredMethod("computeNext");
              pending.setAccessible(true);pending.invoke(check.typing);
            }
            check.service.info.packageName=apps[index];
          }
          check.open(TYPE_CLASS_TEXT);
          if(check.typing.history()!=synthetic||HistoryStore.mode(app)!=modes[index])
            throw new AssertionError("adaptive_state");
          check.type(prefix);
          check.tap("space");
          if(!(prefix+" ").contentEquals(check.service.editor.getEditable()))
            throw new AssertionError("adaptive_input");
          return null;
        });
        long deadline=Math.min(limit,SystemClock.elapsedRealtime()+8000);
        boolean matched=false;
        while(SystemClock.elapsedRealtime()<deadline){
          int result=ui(test,()->{
            if(!predicting.getBoolean(check.board)||check.board.suggestions.length==0)return 0;
            boolean correct=(learned[index]?"libre":"en").equals(check.board.suggestions[0]);
            return correct?1:-1;
          });
          if(result<0)throw new AssertionError(lane+"_top1_"+index);
          if(result==1){matched=true;break;}
          Thread.sleep(25);
        }
        if(!matched)throw new AssertionError(lane+"_timeout_"+index);
      }
      if(messaging){
        // Message app identification may never override field protections.
        for(int i=0;i<2;i++){
          final boolean privateField=i==0;
          ui(test,()->{
            check.service.info.packageName="com.whatsapp";
            check.service.info.imeOptions=privateField
                ?android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING:0;
            check.open(privateField?TYPE_CLASS_TEXT:TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            check.type("En consultation je suis");check.tap("space");
            return null;
          });
          Thread.sleep(100);
          PersonalWords.WORKER.submit(()->{}).get(5,java.util.concurrent.TimeUnit.SECONDS);
          if(!ui(test,()->check.typing.history().size()==0&&!predicting.getBoolean(check.board)
              &&check.board.suggestions.length==0))throw new AssertionError("messaging_private_"+i);
        }
        out.putString("messaging_protected","PASS");
        String sms=android.provider.Telephony.Sms.getDefaultSmsPackage(app);
        if(sms!=null&&!sms.isEmpty()){
          if(new HistoryStore.EditorRoute().resolve(app,sms)!=NextMode.PRIORITY)
            throw new AssertionError("messaging_default_sms");
          out.putString("messaging_default_sms","PASS");
        }
        out.putString("messaging_switch","PASS");
        out.putString("messaging_browser","PASS");
        out.putString("messaging_medical_apps","PASS");
        out.putString("messaging_custom_app","PASS");
      }
      out.putInt(lane+"_editor_checks",modes.length+(messaging?2:0));
      out.putString(lane+"_editor","PASS");
    }catch(Exception|AssertionError failure){
      // Do not leak editor contents, choices or raw exception messages to instrumentation logs.
      String reason=failure.getMessage();
      throw new AssertionError(reason!=null&&reason.matches("(?:adaptive|messaging)_(?:top1|timeout|private)_[0-9]{1,2}")
          ?reason:messaging?"messaging_editor_failed":"adaptive_editor_failed");
    }finally{
      try{
        if(holder[0]!=null)ui(test,()->{holder[0].service.onWindowHidden();return null;});
      }finally{
        active.set(null,saved);
        SharedPreferences.Editor restore=keys.edit();
        for(int i=0;i<options.length;i++){
          if(present[i])restore.putBoolean(options[i],previous[i]);else restore.remove(options[i]);
        }
        boolean restoredKeys=restore.commit();
        SharedPreferences.Editor restoreMode=style.edit();
        if(oldMode==null)restoreMode.remove("nextMode");else restoreMode.putString("nextMode",oldMode);
        if(hadFirst)restoreMode.putBoolean("nextFirst",oldFirst);else restoreMode.remove("nextFirst");
        if(oldBrowser==null)restoreMode.remove("medicalBrowser");else restoreMode.putString("medicalBrowser",oldBrowser);
        if(messaging){
          if(oldApps==null)restoreMode.remove("medicalApps");else restoreMode.putStringSet("medicalApps",oldApps);
        }
        // Wait for disk before instrumentation tears down the isolated process.
        if(!restoreMode.commit())throw new AssertionError("messaging_restore_mode");
        if(!restoredKeys)throw new AssertionError("messaging_restore_keys");
      }
    }
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    SharedPreferences p=test.getTargetContext().getSharedPreferences("azerty",0);
    boolean wasPredict=p.contains(PREDICT),wasAccents=p.contains(ACCENTS);
    boolean predict=p.getBoolean(PREDICT,true),accent=p.getBoolean(ACCENTS,true);
    NextWordCheck checks=ui(test,()->new NextWordCheck(test));
    try{
      p.edit().remove(PREDICT).remove(ACCENTS).apply();
      checks.testPrediction(test,"Je suis","à",false);
      checks.testPrediction(test,"Merci","beaucoup",true);
      checks.testPrediction(test,"Je","suis",true);
      checks.testPrediction(test,"Le patient","présente",false);
      checks.testPrediction(test,"Traitement","par",false);
      ui(test,()->{checks.accents();return null;});
      out.putString("auto_accent","PASS");
      p.edit().putBoolean(PREDICT,false).apply();
      ui(test,()->{checks.sentence("Merci ");return null;});
      Thread.sleep(200);
      ui(test,()->{
        if(checks.board.suggestions.length!=0)throw new AssertionError("Prédiction désactivée");
        return null;
      });
      out.putString("next_word","PASS");
    }finally{
      ui(test,()->{checks.service.onWindowHidden();return null;});
      SharedPreferences.Editor restore=p.edit();
      if(wasPredict)restore.putBoolean(PREDICT,predict);else restore.remove(PREDICT);
      if(wasAccents)restore.putBoolean(ACCENTS,accent);else restore.remove(ACCENTS);
      restore.apply();
    }
  }
}
