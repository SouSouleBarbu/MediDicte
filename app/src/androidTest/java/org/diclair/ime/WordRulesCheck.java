package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import static android.text.InputType.*;

/** Synthetic input only. Never open a live picker, contact, app editor or microphone. */
final class WordRulesCheck {
  private static final String FROM="AQFA", TO="ACFA", BLOCK="motessai";
  private final Context context;
  private final KeyboardCheck service;
  private final Typing typing;
  private final Azerty board;
  private int anchor,head,assertions;

  private WordRulesCheck(Context c)throws Exception{
    context=c;
    service=new KeyboardCheck(c);
    typing=(Typing)field("typing").get(service);
    board=typing.board;
  }
  private static Field field(String name)throws Exception{
    Field f=DictationService.class.getDeclaredField(name);
    f.setAccessible(true);return f;
  }
  private void check(boolean ok,String step){
    if(!ok)throw new AssertionError(step);
    assertions++;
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
  private void sync(){
    int a=Selection.getSelectionStart(service.editor.getEditable());
    int b=Selection.getSelectionEnd(service.editor.getEditable());
    if(a!=anchor||b!=head)service.onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void expect(String step,String text){
    check(text.contentEquals(service.editor.getEditable())&&anchor==text.length()&&head==anchor,
        step+" attendu « "+text+" », obtenu « "+service.editor.getEditable()+" » à "+anchor+"/"+head);
  }
  private void type(String raw){
    for(int i=0;i<raw.length();i++){typing.action(raw.substring(i,i+1));sync();}
  }
  private static void finger(Azerty v,int action,long t,long elapsed,float x,float y){
    MotionEvent e=MotionEvent.obtain(t,t+elapsed,action,x*v.sx,y*v.sy,0);
    try{v.onTouchEvent(e);}finally{e.recycle();}
  }
  private void tap(String key){
    for(Azerty.Key item:board.keys)if(item.title.equalsIgnoreCase(key)){
      float x=item.rect.centerX(),y=item.rect.centerY();
      long t=SystemClock.uptimeMillis();
      finger(board,MotionEvent.ACTION_DOWN,t,0,x,y);
      finger(board,MotionEvent.ACTION_UP,t,45,x,y);
      sync();return;
    }
    throw new AssertionError("Touche absente "+key);
  }
  private void typingChecks(Bundle out){
    open(TYPE_CLASS_TEXT);
    for(String key:new String[]{"shift","shift","a","q","f","a"})tap(key);
    expect("Verrouillage des majuscules avant séparateur","AQFA");
    tap("space");expect("Remplacement automatique","ACFA ");
    tap("del");expect("Refus immédiat","AQFA");
    tap("space");expect("Refus respecté pour cette occurrence","AQFA ");

    for(String raw:new String[]{"aqfa","Aqfa","aQfA","AQFA"}){
      open(TYPE_CLASS_TEXT);type(raw);tap(".");expect("Casse et ponctuation "+raw,"ACFA.");
    }
    open(TYPE_CLASS_TEXT);type("AQFA");tap(",");
    expect("Virgule","ACFA,");
    typing.action("undo");sync();expect("Annulation unique","AQFA");
    typing.action("redo");sync();expect("Rétablissement unique","ACFA,");
    open(TYPE_CLASS_TEXT);type("XAQFA AQFAX ");expect("Pas de fragments","XAQFA AQFAX ");
    open(TYPE_CLASS_TEXT);
    service.editor.commitText("AQFA",1);sync();tap("space");
    expect("Mot fourni par l’application","AQFA ");
    out.putString("rules_typed_aqfa","PASS");
  }
  private void protectedFields(Bundle out){
    for(int variation:new int[]{TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        TYPE_TEXT_VARIATION_WEB_PASSWORD,TYPE_TEXT_VARIATION_URI,TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,TYPE_TEXT_FLAG_NO_SUGGESTIONS}){
      open(TYPE_CLASS_TEXT|variation);
      type("AQFA ");expect("Champ spécialisé "+variation,"AQFA ");
    }
    String old=service.info.privateImeOptions;
    int flags=service.info.imeOptions;
    try{
      service.info.privateImeOptions="org.diclair.ime.literal";
      service.info.imeOptions=flags|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
      open(TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_NO_SUGGESTIONS);
      type("AQFA ");expect("Saisie littérale dans les réglages","AQFA ");
    }finally{
      service.info.privateImeOptions=old;
      service.info.imeOptions=flags;
    }
    out.putString("rules_protected","PASS");
  }
  private void insertion(String raw,String expected)throws Exception{
    // Fixture starts at the same hand-off as the final speech transcript.
    // Production insertResult checks the target, formats and actually commits text.
    open(TYPE_CLASS_TEXT);
    field("phase").set(service,DictationService.Phase.WAIT);
    field("finishRequested").setBoolean(service,true);
    field("target").set(service,service.editor);
    field("atStart").setInt(service,anchor);
    field("atEnd").setInt(service,head);
    Method insert=DictationService.class.getDeclaredMethod("insertResult",String.class);
    insert.setAccessible(true);insert.invoke(service,raw);
    sync();
    expect("Insertion de transcription simulée",expected);
  }
  private void strip(Bundle out){
    List<String> events=new ArrayList<>();
    Azerty strip=new Azerty(context,new Azerty.Host(){
      @Override public void action(String value){events.add(value);}
      @Override public void glide(float[] coords,int shift){throw new AssertionError("Geste sur le bandeau");}
      @Override public void manage(String word){events.add("manage:"+word);}
    });
    EditorInfo info=new EditorInfo();info.inputType=TYPE_CLASS_TEXT;
    strip.start(info,false);
    strip.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(939,View.MeasureSpec.EXACTLY));
    strip.layout(0,0,1080,939);
    strip.setChoices(new String[]{"médecin","patient","repos"},false);
    long t=SystemClock.uptimeMillis();
    finger(strip,MotionEvent.ACTION_DOWN,t,0,528,63);
    finger(strip,MotionEvent.ACTION_UP,t,50,528,63);
    check(events.equals(Arrays.asList("choice1")),"Appui bref sur une suggestion");
    events.clear();
    finger(strip,MotionEvent.ACTION_DOWN,t,0,528,63);
    strip.hold();
    finger(strip,MotionEvent.ACTION_UP,t,300,528,63);
    check(events.equals(Arrays.asList("manage:patient")),"Appui long sans insertion "+events);
    events.clear();
    strip.setPredictions(new String[]{"demain","pour","avec"});
    finger(strip,MotionEvent.ACTION_DOWN,t,0,256,63);
    strip.hold();
    finger(strip,MotionEvent.ACTION_UP,t,340,256,63);
    check(events.equals(Arrays.asList("manage:demain")),"Appui long sur la prédiction");
    events.clear();
    finger(strip,MotionEvent.ACTION_DOWN,t,0,256,63);
    strip.setChoices(new String[]{"différent"},false);
    strip.hold();
    finger(strip,MotionEvent.ACTION_UP,t,330,256,63);
    check(events.isEmpty(),"Aucune action après un changement de bandeau");
    strip.cancelTouch();
    out.putString("rules_long_press","PASS");
  }
  private void customRule(Bundle out)throws Exception{
    String source="testsigle";
    SharedPreferences p=board.prefs;
    Map<String,?> saved=p.getAll();
    String[] switches={"autoCorrect","autoGrammar","autoAccents"};
    try{
      SharedPreferences.Editor disabled=p.edit();
      for(String key:switches)disabled.putBoolean(key,false);
      disabled.apply();
      check(WordRules.save(context,null,source,"Épreuve").isEmpty(),"Création de la correction");
      open(TYPE_CLASS_TEXT);type(source);tap("space");expect("Règle manuelle seule","Épreuve ");
      check(WordRules.save(context,source,source,"Exemple").isEmpty(),"Modification de la correction");
      open(TYPE_CLASS_TEXT);type(source);tap("space");expect("Correction modifiée","Exemple ");
      insertion("Un testsigle.","Un Exemple.");
      WordRules.remove(context,source);
      open(TYPE_CLASS_TEXT);type(source);tap("space");expect("Retrait de la correction",source+" ");
      out.putString("rules_custom_edit","PASS");
    }finally{
      WordRules.remove(context,source);
      SharedPreferences.Editor restore=p.edit();
      for(String key:switches){
        if(saved.containsKey(key))restore.putBoolean(key,(Boolean)saved.get(key));else restore.remove(key);
      }
      restore.apply();
    }
  }
  private static <T> T ui(Instrumentation test,Callable<T> code)throws Exception{
    FutureTask<T> task=new FutureTask<>(code);test.runOnMainSync(task);return task.get();
  }
  private String[] typedChoices(Instrumentation test)throws Exception{
    ui(test,()->{
      open(TYPE_CLASS_TEXT);type("Le pati");
      // Start the same delayed completion task immediately. Await its worker off the UI thread.
      Method compute=Typing.class.getDeclaredMethod("computeSuggestions");
      compute.setAccessible(true);compute.invoke(typing);
      return null;
    });
    PersonalWords.WORKER.submit(()->{}).get(10,TimeUnit.SECONDS);
    return ui(test,()->{
      expect("Le bandeau ne saisit rien","Le pati");
      return board.suggestions.clone();
    });
  }
  private void visibleExclusion(Instrumentation test,Bundle out)throws Exception{
    String[] before=typedChoices(test);
    check(before.length>0,"Bandeau de frappe avant exclusion");
    String blocked=before[0];
    check(WordRules.save(context,null,blocked,"").isEmpty(),"Exclusion de la première suggestion");
    try{
      String[] filtered=typedChoices(test);
      check(Arrays.stream(filtered).noneMatch(blocked::equalsIgnoreCase),"Mot toujours sur le bandeau");
      if(before.length>1)check(filtered.length>0,"Les autres mots doivent rester");
    }finally{WordRules.remove(context,blocked);}
    check(Arrays.asList(typedChoices(test)).contains(blocked),"Réapparition de la suggestion");
    out.putString("rules_visible_exclusion","PASS");
  }
  private void verify(Bundle out)throws Exception{
    check(TO.equals(WordRules.get(context).replace(FROM)),"Règle initiale AQFA");
    strip(out);
    typingChecks(out);
    protectedFields(out);
    insertion("AQFA, aqfa. XAQFA","ACFA, ACFA. XAQFA");
    insertion("Suspicion d’Aqfa stable.","Suspicion d’ACFA stable.");
    insertion("À QFA.","ACFA.");
    insertion("Transmettre à QFA.","Transmettre à QFA.");
    out.putString("rules_dictation_insert_aqfa","PASS");
    customRule(out);

    // The full synthetic trace has a separate test. Here inject a fixed ranked list.
    String[] choices=WordRules.get(context).suggestions(new String[]{"Aqfa","ACFA","acte"});
    check(Arrays.equals(choices,new String[]{"ACFA","acte"}),"Substitution et dédoublonnage des candidats");
    out.putString("rules_swipe_candidates_aqfa","PASS");
    try{
      check(WordRules.save(context,null,BLOCK,"").isEmpty(),"Création de l’exclusion");
      String[] filtered=WordRules.get(context).suggestions(new String[]{"Motessai","suivi","MOTESSAI"});
      check(Arrays.equals(filtered,new String[]{"suivi"}),"Exclusion insensible à la casse");
      check(WordRules.get(context).replace(BLOCK).equals(BLOCK),"Ne pas effacer un mot exclu saisi");
      insertion("Un motessai.","Un motessai.");
      WordRules.remove(context,BLOCK);
      check(WordRules.get(context).suggestions(new String[]{BLOCK}).length==1,"Fin d’exclusion");
      out.putString("rules_exclusion","PASS");
      WordRules.remove(context,FROM);
      check(WordRules.get(context).replace(FROM).equals(FROM),"Suppression de la règle par défaut");
      insertion(FROM,FROM);
      check(WordRules.save(context,null,FROM,TO).isEmpty(),"Rétablissement de la règle par défaut");
      insertion(FROM,TO);
      out.putString("rules_remove_restore","PASS");
    }finally{
      WordRules.remove(context,BLOCK);
      if(!TO.equals(WordRules.get(context).replace(FROM)))WordRules.save(context,null,FROM,TO);
    }
  }
  private void draw(String word,int variant){
    open(TYPE_CLASS_TEXT);
    long t=SystemClock.uptimeMillis();float px=0,py=0;
    int interval=new int[]{10,6,15}[variant];
    for(int i=0;i<word.length();i++){
      String letter=word.substring(i,i+1);
      Azerty.Key k=board.keys.stream().filter(a->a.title.equalsIgnoreCase(letter)).findFirst().get();
      float x=k.rect.centerX()+(variant==0?0:variant==1?7:-8);
      float y=k.rect.centerY()+(variant==0?0:variant==1?-5:7);
      if(i==0)finger(board,MotionEvent.ACTION_DOWN,t,0,x,y);
      else for(int j=1;j<=9;j++)
        finger(board,MotionEvent.ACTION_MOVE,t,((i-1)*9+j)*interval,px+(x-px)*j/9,py+(y-py)*j/9);
      px=x;py=y;
    }
    finger(board,MotionEvent.ACTION_UP,t,((word.length()-1)*9+1)*interval,px,py);
  }
  private void gestures(Instrumentation test,Bundle out)throws Exception{
    for(int variant=0;variant<3;variant++){
      final int trial=variant;
      ui(test,()->{draw(FROM,trial);return null;});
      long end=SystemClock.uptimeMillis()+8000;
      while(true){
        boolean done=ui(test,()->{
          if(service.editor.getEditable().length()==0)return false;
          sync();
          expect("Glissement AQFA "+trial,"ACFA");
          check(board.suggestions.length>0&&board.suggestions[0].equals("ACFA"),"Bandeau glissé");
          tap("space");expect("Casse après espace","ACFA ");
          return true;
        });
        if(done)break;
        if(SystemClock.uptimeMillis()>end)throw new AssertionError("Aucune insertion AQFA");
        Thread.sleep(25);
      }
    }
    out.putString("rules_swipe_aqfa","PASS");
    out.putString("rules_swipe_paths","3/3");
  }
  static void speech(Instrumentation test,Bundle out,Engine engine)throws Exception{
    String[] files=test.getContext().getAssets().list("ruleSpeech");
    if(files==null||files.length==0)return;
    checkAudio(files.length==6);
    WordRulesCheck w=ui(test,()->new WordRulesCheck(test.getTargetContext()));
    int ok=0,matched=0,i=0;
    try{
      for(String file:files){
        byte[] bytes;
        try(java.io.InputStream in=test.getContext().getAssets().open("ruleSpeech/"+file);
            java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream()){
          byte[] buf=new byte[16384];
          for(int n;(n=in.read(buf))!=-1;)data.write(buf,0,n);
          bytes=data.toByteArray();
        }
        short[] pcm=new short[bytes.length/2];
        java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        String raw=engine.transcribe(pcm,pcm.length);
        checkAudio(!raw.isEmpty());
        String result=ui(test,()->{
          String expected=WordRules.get(w.context).dictation(DictationHelpActivity.insertion(w.context,"",raw));
          w.insertion(raw,expected);
          return w.service.editor.getEditable().toString();
        });
        out.putString("rules_audio_"+(++i),raw+" → "+result);
        if(result.matches("(?s).*\\bACFA\\b.*"))ok++;
        if(!raw.equals(result)&&result.contains("ACFA"))matched++;
      }
    }finally{test.runOnMainSync(w.service::onWindowHidden);}
    out.putString("rules_audio_correct",ok+"/"+i);
    out.putString("rules_audio_replaced",matched+"/"+i);
    out.putString("rules_audio_insert","PASS");
  }
  private static void checkAudio(boolean ok){if(!ok)throw new AssertionError("Audio synthétique indisponible");}
  private static void views(View v,List<android.widget.TextView> found){
    if(v instanceof android.widget.TextView t)found.add(t);
    if(v instanceof android.view.ViewGroup g)for(int i=0;i<g.getChildCount();i++)views(g.getChildAt(i),found);
  }
  static void form(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))
      throw new AssertionError("Copie de test requise");
    WordRulesCheck w=ui(test,()->new WordRulesCheck(test.getTargetContext()));
    Instrumentation.ActivityMonitor monitor=test.addMonitor(RulesActivity.class.getName(),null,false);
    android.app.Activity activity=null;
    try{
      ui(test,()->{
        w.open(TYPE_CLASS_TEXT);
        w.board.setChoices(new String[]{"suivi","AQFA","repos"},false);
        long now=SystemClock.uptimeMillis();
        finger(w.board,MotionEvent.ACTION_DOWN,now,0,528,63);
        w.board.hold();
        finger(w.board,MotionEvent.ACTION_UP,now,260,528,63);
        w.expect("Appui long sans insertion","");
        return null;
      });
      activity=monitor.waitForActivityWithTimeout(6500);
      if(!(activity instanceof RulesActivity form))throw new AssertionError("Écran de gestion non ouvert");
      test.waitForIdleSync();
      ui(test,()->{
        List<android.widget.TextView> texts=new ArrayList<>();
        views(form.getWindow().getDecorView(),texts);
        for(String label:new String[]{"Ne plus proposer","Oublier ce mot appris","Toujours remplacer par…"}){
          w.check(texts.stream().anyMatch(t->label.contentEquals(t.getText())&&t.isShown()),label);
        }
        w.check(texts.stream().anyMatch(t->t instanceof android.widget.EditText&&"AQFA".contentEquals(t.getText())),"Source");
        w.check(texts.stream().anyMatch(t->t instanceof android.widget.EditText&&"ACFA".contentEquals(t.getText())),"Cible");
        w.check("AQFA".equals(form.getIntent().getStringExtra("word")),"Suggestion reçue");
        return null;
      });
      out.putString("rules_form","PASS");
    }finally{
      test.removeMonitor(monitor);
      if(activity!=null)test.runOnMainSync(activity::finish);
      test.runOnMainSync(w.service::onWindowHidden);
    }
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))return;
    WordRulesCheck w=ui(test,()->new WordRulesCheck(c));
    try{
      ui(test,()->{w.verify(out);return null;});
      w.visibleExclusion(test,out);
      w.gestures(test,out);
      out.putInt("word_rules_checks",w.assertions);
      out.putString("word_rules","PASS");
    }finally{test.runOnMainSync(w.service::onWindowHidden);}
  }
}
