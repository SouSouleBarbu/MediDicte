package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.HorizontalScrollView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Synthetic dictation in the actual IME view and an isolated editor. Never starts the microphone. */
final class AutoSpeechUiCheck {
  private static final String PREFIX="Déjà écrit. ";
  private static final String FROM="amoxici-lline";
  private static final String TO="amoxicilline";
  private static final String RAW="Prescription de "+FROM+".";
  private static final String CORRECTED="Prescription de "+TO+".";
  private final Instrumentation test;
  private final KeyboardCheck k;

  private AutoSpeechUiCheck(Instrumentation test) {
    this.test=test;
    k=new KeyboardCheck(test.getTargetContext());
  }

  // Narrow interface for paired replays. KeyboardCheck uses a private, off-screen editor.
  static AutoSpeechUiCheck replayEditor(Instrumentation test)throws Exception{
    check("org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()),"package");
    return ui(test,()->new AutoSpeechUiCheck(test));
  }
  String insertForReplay(String transcript)throws Exception{
    dictate(transcript,true);
    return ui(test,()->{
      String text=k.editor.getEditable().toString();
      check(text.startsWith(PREFIX)&&text.length()>PREFIX.length(),"insert");
      return text.substring(PREFIX.length());
    });
  }
  void closeReplay(){test.runOnMainSync(k::onWindowHidden);}

  private static <T> T ui(Instrumentation test,Callable<T> code)throws Exception {
    FutureTask<T> t=new FutureTask<>(code);test.runOnMainSync(t);return t.get();
  }
  private static Field field(String name)throws Exception {
    Field f=DictationService.class.getDeclaredField(name);f.setAccessible(true);return f;
  }
  private static Method method(String name,Class<?>... params)throws Exception {
    Method m=DictationService.class.getDeclaredMethod(name,params);m.setAccessible(true);return m;
  }
  private static void check(boolean ok,String step){
    if(!ok)throw new AssertionError(step);
  }
  private void expect(String suffix,String step){
    check((PREFIX+suffix).contentEquals(k.editor.getEditable()),step);
  }
  private static View find(View v,String label){
    if(v==null||v.getVisibility()!=View.VISIBLE)return null;
    CharSequence desc=v.getContentDescription();
    if(desc!=null&&desc.toString().startsWith(label)&&v.isEnabled()&&v.isClickable())return v;
    if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
      View child=find(g.getChildAt(i),label);if(child!=null)return child;
    }
    return null;
  }
  private View find(String label)throws Exception {
    return find((HorizontalScrollView)field("speechStrip").get(k),label);
  }
  private View need(String label)throws Exception {
    View v=find(label);check(v!=null,"Action vocale absente "+label);return v;
  }
  private void open(boolean personal)throws Exception {
    k.onWindowHidden();
    k.editor.getEditable().clear();k.editor.commitText(PREFIX,1);
    int pos=PREFIX.length();
    k.info.imeOptions=personal?0:EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
    k.info.initialSelStart=k.info.initialSelEnd=pos;
    k.onStartInput(k.info,false);k.onStartInputView(k.info,false);
    // Keep auto-start disarmed. Only the already-recognized string enters the service.
    k.toBoard();k.onWindowShown();
    method("displayBoard",boolean.class).invoke(k,false);
    field("phase").set(k,DictationService.Phase.RECORD);
    field("target").set(k,k.editor);
    field("atStart").setInt(k,pos);field("atEnd").setInt(k,pos);
    field("speechPersonal").setBoolean(k,personal);
  }
  private void dictate(String text,boolean personal)throws Exception{
    ui(test,()->{
      open(personal);
      method("appendText",String.class).invoke(k,text);
      expect("","Insertion prématurée");
      field("finishRequested").setBoolean(k,true);
      method("waitForResult").invoke(k);
      method("insertResult",String.class).invoke(k,field("observation").get(k).toString());
      return null;
    });
    // The correction worker must return to the main looper to commit. Do not block it.
    long limit=SystemClock.elapsedRealtime()+20000L;
    while(SystemClock.elapsedRealtime()<limit){
      boolean done=ui(test,()->{
        if(k.typingConnection()!=k.editor||k.editor.getEditable().length()<=PREFIX.length())return false;
        int pos=k.editor.getEditable().length();
        k.onUpdateSelection(PREFIX.length(),PREFIX.length(),pos,pos,-1,-1);
        return true;
      });
      if(done)return;
      SystemClock.sleep(25L);
    }
    throw new AssertionError("Délai d’insertion automatique");
  }
  private void capture(String name)throws Exception{
    int width=k.getResources().getDisplayMetrics().widthPixels;
    k.root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    k.root.layout(0,0,width,k.root.getMeasuredHeight());
    File dir=test.getTargetContext().getExternalFilesDir(null);
    check(dir!=null,"Dossier de captures absent");
    Bitmap bm=Bitmap.createBitmap(width,k.root.getMeasuredHeight(),Bitmap.Config.ARGB_8888);
    try(FileOutputStream file=new FileOutputStream(new File(dir,name+".png"))){
      bm.eraseColor(Ui.PAPER);
      k.root.draw(new Canvas(bm));
      check(bm.compress(Bitmap.CompressFormat.PNG,100,file),"Enregistrement de la capture");
    }finally{bm.recycle();}
  }
  private void exercise(Bundle out)throws Exception{
    dictate(RAW,false);
    ui(test,()->{
      expect(RAW,"Modification dans un champ privé");
      check(find("Annuler")==null&&find("Proposer")==null,"Actions en mode privé");
      return null;
    });
    out.putString("auto_private","PASS");

    String protectedText="Pas de prescription de "+FROM+".";
    dictate(protectedText,true);
    ui(test,()->{
      expect(protectedText,"Correction automatique malgré la négation");
      check(find("Annuler")==null,"Annulation pour une négation");
      return null;
    });
    out.putString("auto_negation","PASS");

    String review="Prescription de amoksissiline.";
    dictate(review,true);
    ui(test,()->{
      expect(review,"Niveau 1 inséré sans validation");
      need("Proposer");
      capture("speechReview");
      return null;
    });
    out.putString("auto_review","PASS");

    dictate("Prescription de amoxicillinne.",true);
    ui(test,()->{
      expect(CORRECTED,"Correction de niveau 2 absente");
      need("Annuler");
      capture("speechVisible");
      return null;
    });
    out.putString("auto_visible","PASS");

    dictate(RAW,true);
    ui(test,()->{
      expect(CORRECTED,"Correction absente avant modification externe");
      View stale=need("Annuler");
      k.editor.commitText(" Suite.",1);
      stale.performClick();
      expect(CORRECTED+" Suite.","Réécriture après modification du champ");
      check(SpeechFeedback.count(k)==0,"Apprentissage sur une annulation refusée");
      return null;
    });
    out.putString("auto_stale","PASS");

    dictate(RAW,true);
    ui(test,()->{
      expect(CORRECTED,"Correction automatique absente");
      capture("speechAuto");
      check(need("Annuler").performClick(),"Annulation inaccessible");
      expect(RAW,"L’annulation doit restaurer la dictée exacte");
      check(SpeechFeedback.count(k)==1&&SpeechFeedback.rejected(k,FROM,TO)
          &&!SpeechFeedback.rejected(k,TO,FROM),"Apprentissage du sens de l’annulation");
      return null;
    });
    out.putString("auto_undo","PASS");

    dictate(RAW,true);
    ui(test,()->{
      expect(RAW,"Annulation ignorée sur la dictée suivante");
      check(find("Annuler")==null,"Correction réappliquée après refus");
      capture("speechVeto");
      check(need("Proposer").performClick(),"Suggestion non disponible");
      expect(CORRECTED,"Validation manuelle de la proposition");
      return null;
    });
    out.putString("auto_veto","PASS");
  }
  // Instrumentation terminates the process even if apply() still has pending writes.
  private static void flush(Context app){
    for(String file:new String[]{"dictation-vetoes-v1",SpeechConfig.STORE}){
      check(app.getSharedPreferences(file,0).edit().commit(),"preference write failed");
    }
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName()),"Paquet de vérification requis");
    if(SpeechFeedback.count(app)==1&&SpeechFeedback.rejected(app,FROM,TO))SpeechFeedback.clear(app);
    check(SpeechFeedback.enabled(app)&&VoiceLearning.enabled(app)&&SpeechFeedback.count(app)==0,
        "Profil de test non vierge ou désactivé");
    AutoSpeechUiCheck run=ui(test,()->new AutoSpeechUiCheck(test));
    try{
      run.exercise(out);
      out.putString("auto_ui","PASS");
    }finally{
      test.runOnMainSync(run.k::onWindowHidden);
      SpeechFeedback.clear(app);
      flush(app);
      check(SpeechFeedback.count(app)==0,"Nettoyage des refus de test");
    }
  }
  // Iterate over the isolated audio-only decoder output using the same real commit path
  // as the IME. Expected texts are never staged in the test input.
  static void bench(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName()),"package");
    check(SpeechFeedback.enabled(app)&&SpeechFeedback.count(app)==0,"preferences");
    File root=app.getExternalFilesDir(null);check(root!=null,"storage");
    org.json.JSONArray raw;
    try(java.io.InputStream in=new java.io.FileInputStream(new File(root,"AudioOnly04.json"))){
      raw=new org.json.JSONArray(new String(TrialReplay.read(in,500000),java.nio.charset.StandardCharsets.UTF_8));
    }
    check(raw.length()==37,"inputs");
    AutoSpeechUiCheck run=ui(test,()->new AutoSpeechUiCheck(test));
    org.json.JSONArray results=new org.json.JSONArray();
    try{
      for(int i=0;i<raw.length();i++){
        org.json.JSONObject r=raw.getJSONObject(i);
        String rawText=r.getString("transcript");
        SpeechFeedback.setEnabled(app,false);
        run.dictate(rawText,true);
        String baseline=ui(test,()->run.k.editor.getEditable().toString().substring(PREFIX.length()));
        SpeechFeedback.setEnabled(app,true);
        run.dictate(rawText,true);
        String actual=ui(test,()->run.k.editor.getEditable().toString().substring(PREFIX.length()));
        AutoSpeech motor=(AutoSpeech)field("autoSpeech").get(run.k);
        check(motor!=null,"missing engine");
        long start=System.nanoTime();
        AutoSpeech.Result prediction=motor.apply(baseline,(a,b)->SpeechFeedback.rejected(app,a,b));
        double ms=(System.nanoTime()-start)/1e6;
        org.json.JSONArray edits=new org.json.JSONArray();
        java.util.List<AutoSpeech.Edit> all=new java.util.ArrayList<>(prediction.applied);
        all.addAll(prediction.suggestions);
        for(AutoSpeech.Edit e:all)edits.put(new org.json.JSONObject()
          .put("a",e.a).put("b",e.b).put("level",e.level).put("from",e.from).put("to",e.to));
        results.put(new org.json.JSONObject().put("id",r.getString("id")).put("baseline",baseline)
          .put("actual",actual).put("predicted",prediction.text).put("edits",edits).put("ms",ms));
      }
      check(SpeechFeedback.count(app)==0,"unexpected training");
      AudioOnly04.save(root,"AutoSpeech05.json",results);
      out.putString("auto_bench","PASS");
    }finally{
      SpeechFeedback.setEnabled(app,true);
      test.runOnMainSync(run.k::onWindowHidden);
    }
  }

  static void extra(Instrumentation test,Bundle out,boolean afterRestart)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName()),"package");
    AutoSpeechUiCheck run=ui(test,()->new AutoSpeechUiCheck(test));
    String high="Prescription de amoxicillinne.";
    try{
      if(afterRestart){
        check(SpeechFeedback.count(app)==2,"storage");
        run.dictate(RAW+" "+high,true);
        ui(test,()->{run.expect(RAW+" "+high,"rejected after restart");run.need("Proposer");return null;});
        SpeechFeedback.clear(app);
        run.dictate(RAW,true);
        ui(test,()->{run.expect(CORRECTED,"reset");run.need("Annuler");return null;});
        out.putString("restart05","PASS");
        return;
      }
      check(SpeechFeedback.count(app)==0,"clean");
      run.dictate(RAW+" "+high,true);
      ui(test,()->{
        run.expect(CORRECTED+" "+CORRECTED,"both corrections");
        run.need("Annuler la correction de "+FROM+" en ").performClick();
        run.expect(RAW+" "+CORRECTED,"isolated undo");
        check(SpeechFeedback.count(app)==1&&SpeechFeedback.rejected(app,FROM,TO),"single veto");
        run.need("Annuler").performClick();
        run.expect(RAW+" "+high,"remaining undo");
        check(SpeechFeedback.count(app)==2,"both vetoes");
        return null;
      });
      out.putString("multiple05","PASS");
      AutoSpeech motor=(AutoSpeech)field("autoSpeech").get(run.k);
      File root=app.getExternalFilesDir(null);check(root!=null,"storage");
      Controls04.run(app,root,new SpanPhonetics04(app));
      org.json.JSONArray controls;
      try(java.io.InputStream in=new java.io.FileInputStream(new File(root,"Controls04.json"))){
        controls=new org.json.JSONArray(new String(TrialReplay.read(in,500000),java.nio.charset.StandardCharsets.UTF_8));
      }
      for(int i=0;i<controls.length();i++){
        org.json.JSONObject r=controls.getJSONObject(i);
        AutoSpeech.Result res=motor.apply(r.getString("input"),(a,b)->false);
        r.put("automatic",res.text).put("applied",res.applied.size()).put("review",res.suggestions.size());
      }
      AudioOnly04.save(root,"Controls05.json",controls);
      out.putString("controls05","PASS");
    }finally{
      test.runOnMainSync(run.k::onWindowHidden);
      if(afterRestart)SpeechFeedback.clear(app);
      flush(app);
    }
  }



  // Replay each recording in a fresh refusal profile. Never use a reference to select edits.
  static void refusals(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName()),"package");
    check(SpeechFeedback.enabled(app)&&SpeechFeedback.count(app)==0,"test preferences");
    File root=app.getExternalFilesDir(null);check(root!=null,"storage");
    org.json.JSONArray raw,bench;
    try(java.io.InputStream in=new java.io.FileInputStream(new File(root,"AudioOnly04.json"))){
      raw=new org.json.JSONArray(new String(TrialReplay.read(in,500000),java.nio.charset.StandardCharsets.UTF_8));
    }
    try(java.io.InputStream in=new java.io.FileInputStream(new File(root,"AutoSpeech05.json"))){
      bench=new org.json.JSONArray(new String(TrialReplay.read(in,500000),java.nio.charset.StandardCharsets.UTF_8));
    }
    check(raw.length()==37&&bench.length()==37,"inputs");
    AutoSpeechUiCheck run=ui(test,()->new AutoSpeechUiCheck(test));
    int actions=0,passages=0;
    try{
      for(int i=0;i<raw.length();i++){
        org.json.JSONObject r=raw.getJSONObject(i),b=bench.getJSONObject(i);
        check(r.getString("id").equals(b.getString("id")),"order");
        String before=b.getString("baseline"),after=b.getString("actual");
        if(before.equals(after))continue;
        String transcript=r.getString("transcript");
        run.dictate(transcript,true);
        org.json.JSONArray edits=b.getJSONArray("edits");
        java.util.ArrayList<String[]> automatic=new java.util.ArrayList<>();
        for(int j=0;j<edits.length();j++){
          org.json.JSONObject change=edits.getJSONObject(j);
          if(change.getInt("level")>1)automatic.add(new String[]{change.getString("from"),change.getString("to")});
        }
        check(!automatic.isEmpty(),"no actions");
        ui(test,()->{
          run.expect(after,"reproduce");
          for(String[] pair:automatic){
            check(run.need("Annuler la correction de "+pair[0]+" en "+pair[1]).performClick(),"tap");
            check(SpeechFeedback.rejected(app,pair[0],pair[1]),"veto");
          }
          run.expect(before,"restored");
          return null;
        });
        run.dictate(transcript,true);
        ui(test,()->{
          run.expect(before,"veto not effective");
          check(run.find("Annuler")==null,"automatic still present");
          for(String[] pair:automatic)run.need("Proposer "+pair[1]+" à la place de "+pair[0]);
          return null;
        });
        actions+=automatic.size();passages++;
        SpeechFeedback.clear(app);
      }
      out.putInt("restored_actions",actions);out.putInt("restored_passages",passages);
      check(actions>0&&passages>0,"empty");
      out.putString("recorded_undo","PASS");
    }finally{
      test.runOnMainSync(run.k::onWindowHidden);
      SpeechFeedback.clear(app);flush(app);
    }
  }

}
