package org.diclair.ime;

import android.app.Instrumentation;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.concurrent.FutureTask;
import static android.text.InputType.*;

/** Tap and edit only the in-memory editor of the verification APK. */
final class TypoEditorCheck {
  private static final String SETTING="autoCorrect";
  private final KeyboardCheck service;
  private final Typing typing;
  private final Azerty board;
  private int anchor,head;

  private TypoEditorCheck(Instrumentation test)throws Exception{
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
  // BaseInputConnection needs the cursor callbacks normally supplied by the editor.
  private void sync(){
    int a=Selection.getSelectionStart(service.editor.getEditable());
    int b=Selection.getSelectionEnd(service.editor.getEditable());
    if(anchor!=a||head!=b)service.onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void action(String value){typing.action(value);sync();}
  private void type(String text){
    for(int i=0;i<text.length();i++)action(text.substring(i,i+1));
  }
  private void tap(String key){
    for(Azerty.Key item:board.keys)if(item.title.equalsIgnoreCase(key)){
      float x=item.rect.centerX()*board.sx,y=item.rect.centerY()*board.sy;
      long t=SystemClock.uptimeMillis();
      for(int event:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
        MotionEvent e=MotionEvent.obtain(t,t+50L*event,event,x,y,0);
        try{board.onTouchEvent(e);}finally{e.recycle();}
      }
      sync();return;
    }
    throw new AssertionError("Touche absente "+key);
  }
  private void expect(String step,String expected){expect(step,expected,expected.length());}
  private void expect(String step,String expected,int cursor){
    if(!expected.contentEquals(service.editor.getEditable())||anchor!=cursor||head!=cursor)
      throw new AssertionError(step+" dans l’éditeur fictif, attendu « "+expected+" » à "+cursor+
          ", obtenu « "+service.editor.getEditable()+" » à "+anchor+"/"+head);
  }
  private void begin(String raw){
    open(TYPE_CLASS_TEXT);type(raw);expect("Avant séparateur",raw);
  }
  private void corrections(){
    begin("bonjoru");tap("space");expect("Inversion","bonjour ");
    tap("del");expect("Annulation immédiate","bonjoru");
    tap("space");expect("Respect de la correction refusée","bonjoru ");
    begin("Le medecni");tap("space");expect("Médecin","Le médecin ");
    action("undo");expect("Annuler en une opération","Le medecni");
    action("redo");expect("Rétablir en une opération","Le médecin ");

    // Real AZERTY key positions also exercise automatic sentence casing.
    open(TYPE_CLASS_TEXT);
    for(String key:new String[]{"b","o","n","j","o","r","u"})tap(key);
    expect("Majuscule automatique","Bonjoru");
    tap(",");expect("Ponctuation","Bonjour,");
    tap("del");expect("Annulation après la virgule","Bonjoru");

    board.prefs.edit().putBoolean(SETTING,false).apply();
    begin("bonjoru");tap("space");expect("Option désactivée","bonjoru ");
    board.prefs.edit().putBoolean(SETTING,true).apply();
    begin("Une oite");tap("space");expect("Forme courte ambiguë","Une oite ");
    begin("Je suis ");tap("a");expect("Accent à la frappe","Je suis à");
    tap("del");tap("space");expect("Accent refusé","Je suis a ");
    begin("Je suis ");type("avec ");expect("Continuation sans accent","Je suis avec ");
  }
  private void protectedInputs(){
    for(String raw:new String[]{"bonjour","matin","médecin","patient","douleur","ACFA","AINS",
        "BONJORU","Sophie","metformine","metformien","amoxicillien","paracétmaol",
        "250mg","10bonjoru","bonjoru2","contact@bonjoru","https://exemple.fr/bonjoru"}){
      begin(raw);tap("space");expect("Conserver "+raw,raw+" ");
    }
    for(int variation:new int[]{TYPE_TEXT_VARIATION_EMAIL_ADDRESS,TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        TYPE_TEXT_VARIATION_URI,TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_FLAG_NO_SUGGESTIONS}){
      open(TYPE_CLASS_TEXT|variation);
      type("bonjoru ");expect("Champ spécialisé "+variation,"bonjoru ");
    }
    open(TYPE_CLASS_TEXT);
    service.editor.commitText("bonjoru",1);sync();
    tap("space");expect("Mot fourni par l’application","bonjoru ");
  }
  private void staleEdits(){
    begin("bonjoru");
    Selection.setSelection(service.editor.getEditable(),3);sync();
    tap("space");expect("Déplacement dans le mot","bon joru",4);
    begin("bonjoruXX");
    Selection.setSelection(service.editor.getEditable(),7,9);sync();
    tap("space");expect("Remplacement de sélection","bonjoru ");
    begin("bonjoru");tap("space");expect("Avant changement de champ","bonjour ");
    open(TYPE_CLASS_TEXT);
    // Same connection and same surrounding text but a new session.
    service.editor.commitText("bonjour ",1);sync();
    tap("del");expect("Annulation limitée au champ d’origine","bonjour");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    TypoCorrector.load(test.getTargetContext().getAssets());
    FutureTask<Void> task=new FutureTask<>(()->{
      TypoEditorCheck checks=new TypoEditorCheck(test);
      SharedPreferences p=checks.board.prefs;
      boolean present=p.contains(SETTING),enabled=p.getBoolean(SETTING,true);
      try{
        p.edit().remove(SETTING).apply();
        checks.corrections();
        checks.protectedInputs();
        checks.staleEdits();
      }finally{
        checks.service.onWindowHidden();
        if(present)p.edit().putBoolean(SETTING,enabled).apply();
        else p.edit().remove(SETTING).apply();
      }
      return null;
    });
    test.runOnMainSync(task);task.get();
    out.putString("typo_editor","PASS");
  }
}
