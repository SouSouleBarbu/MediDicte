package org.diclair.ime;

import android.app.Instrumentation;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import static android.text.InputType.*;

/** Real editing and gesture handling in a synthetic editor. No user text or live app. */
final class FrenchSpacingCheck {
  private static final String SETTING="frenchSpacing";
  private final KeyboardCheck service;
  private final Typing typing;
  private final Azerty board;
  private int anchor,head;

  private static <T> T ui(Instrumentation test,Callable<T> work)throws Exception{
    FutureTask<T> task=new FutureTask<>(work);
    test.runOnMainSync(task);
    return task.get();
  }
  private FrenchSpacingCheck(Instrumentation test)throws Exception{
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
  // BaseInputConnection does not dispatch the editor's selection callbacks.
  private void sync(){
    int a=Selection.getSelectionStart(service.editor.getEditable());
    int b=Selection.getSelectionEnd(service.editor.getEditable());
    if(anchor!=a||head!=b)service.onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void key(String value){typing.action(value);sync();}
  private void type(String text){
    for(int i=0;i<text.length();i++)key(text.substring(i,i+1));
  }
  private void expect(String text){
    String actual=service.editor.getEditable().toString().replace('\u00a0',' ').replace('\u202f',' ');
    if(!text.equals(actual))throw new AssertionError("Espacement attendu ["+text+"], obtenu ["+actual+"]");
  }
  private void check(String input,String expected){
    open(TYPE_CLASS_TEXT);type(input);expect(expected);
    if(anchor!=expected.length()||head!=anchor)throw new AssertionError("Position du curseur");
  }
  private void typed(){
    check("Bonjour!","Bonjour !");
    check("Ça va?","Ça va ?");
    check("Diagnostic:","Diagnostic :");
    check("Oui ,merci","Oui, merci");
    check("«Bonjour»","« Bonjour »");
    check("Diagnostic:fièvre;repos","Diagnostic : fièvre ; repos");
    check("Bonjour ! Ça va ?","Bonjour ! Ça va ?");
    check("Oui, merci","Oui, merci");
    check("« Bonjour »","« Bonjour »");
    check("Dose: 2,5 mg","Dose : 2,5 mg");
    check("2.5 mg/mL","2.5 mg/mL");
    check("14:30","14:30");
    check("https://exemple.fr/a?x=1","https://exemple.fr/a?x=1");
    check("test@exemple.fr","test@exemple.fr");
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_URI);
    type("https://exemple.fr/a?x=1");expect("https://exemple.fr/a?x=1");
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
    type("test@exemple.fr");expect("test@exemple.fr");
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD);
    type("Ab!c:de");expect("Ab!c:de");
    check("Oui ,","Oui,");
    key("undo");expect("Oui ");
    key("redo");expect("Oui,");
    check("Bonjour!","Bonjour !");
    key("undo");expect("Bonjour");
    key("redo");expect("Bonjour !");
    open(TYPE_CLASS_TEXT);
    service.editor.commitText("motXX suite",1);sync();
    Selection.setSelection(service.editor.getEditable(),3,5);sync();
    key("!");expect("mot! suite");
    key("undo");expect("motXX suite");
    board.prefs.edit().putBoolean(SETTING,false).apply();
    check("Bonjour!","Bonjour!");
    check("Oui ,merci","Oui ,merci");
    board.prefs.edit().putBoolean(SETTING,true).apply();
    check("Oui ,merci","Oui, merci");
  }
  private Azerty.Key letter(char value){
    for(Azerty.Key item:board.keys)
      if(item.title.equalsIgnoreCase(String.valueOf(value)))return item;
    throw new AssertionError("Lettre absente du clavier");
  }
  private void finger(int action,float x,float y,long start,int delta){
    MotionEvent event=MotionEvent.obtain(start,start+delta,action,x*board.sx,y*board.sy,0);
    try{board.onTouchEvent(event);}finally{event.recycle();}
  }
  private void glide(){
    long t=SystemClock.uptimeMillis();
    String word="metformine";
    float px=0,py=0;
    for(int i=0;i<word.length();i++){
      Azerty.Key key=letter(word.charAt(i));
      float x=key.rect.centerX(),y=key.rect.centerY();
      if(i==0)finger(MotionEvent.ACTION_DOWN,x,y,t,0);
      else for(int j=1;j<=9;j++)
        finger(MotionEvent.ACTION_MOVE,px+(x-px)*j/9,py+(y-py)*j/9,t,((i-1)*9+j)*11);
      px=x;py=y;
    }
    finger(MotionEvent.ACTION_UP,px,py,t,920);
  }
  private static void waitForGlide(Instrumentation test)throws Exception{
    CountDownLatch gate=new CountDownLatch(1);
    Glide.prepare(test.getTargetContext(),gate::countDown);
    if(!gate.await(15,TimeUnit.SECONDS)||!Glide.ready())throw new AssertionError("Moteur non prêt");
  }
  private void swipe(Instrumentation test,boolean quote)throws Exception{
    ui(test,()->{
      open(TYPE_CLASS_TEXT);
      type(quote?"Le mot «":"Traitement:");
      glide();
      return null;
    });
    waitForGlide(test);
    ui(test,()->{
      sync();
      if(quote){
        expect("Le mot « metformine");
        key("»");expect("Le mot « metformine »");
      }else{
        expect("Traitement : metformine");
        key("!");expect("Traitement : metformine !");
      }
      return null;
    });
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    SharedPreferences p=test.getTargetContext().getSharedPreferences("azerty",0);
    boolean wasSet=p.contains(SETTING),enabled=p.getBoolean(SETTING,true);
    p.edit().remove(SETTING).apply();
    FrenchSpacingCheck checks=ui(test,()->new FrenchSpacingCheck(test));
    try{
      ui(test,()->{checks.typed();return null;});
      waitForGlide(test);
      checks.swipe(test,false);
      checks.swipe(test,true);
      out.putString("french_spacing","PASS");
    }finally{
      ui(test,()->{checks.service.onWindowHidden();return null;});
      if(wasSet)p.edit().putBoolean(SETTING,enabled).apply();
      else p.edit().remove(SETTING).apply();
    }
  }
}
