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
