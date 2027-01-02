package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Real keyboard, real editor callbacks, synthetic text, no microphone or external editor. */
final class CompoundEditorCheck {
  private final Instrumentation test;
  private final KeyboardCheck service;
  private final Typing typing;
  private final Azerty board;
  private int anchor,head;

  private CompoundEditorCheck(Instrumentation test)throws Exception{
    this.test=test;
    service=new KeyboardCheck(test.getTargetContext());
    service.startVoiceForTest=false;
    service.denyTestMic=true;
    Field field=DictationService.class.getDeclaredField("typing");
    field.setAccessible(true);
    typing=(Typing)field.get(service);
    board=typing.board;
  }

  private static void check(boolean ok,String step){
    if(!ok)throw new AssertionError("compound_"+step);
  }
  private static <T> T ui(Instrumentation test,Callable<T> code)throws Exception{
    FutureTask<T> call=new FutureTask<>(code);
    test.runOnMainSync(call);
    try{return call.get();}
    catch(ExecutionException e){
      if(e.getCause() instanceof AssertionError detail)throw detail;
      throw e;
    }
  }
  private void open(String text){
    service.onWindowHidden();
    service.editor.getEditable().replace(0,service.editor.getEditable().length(),text);
    service.editor.setSelection(text.length(),text.length());
    service.info.inputType=InputType.TYPE_CLASS_TEXT;
    service.info.imeOptions=0;
    service.info.initialSelStart=service.info.initialSelEnd=anchor=head=text.length();
    service.onStartInput(service.info,false);
    service.onStartInputView(service.info,false);
    service.toBoard();
    service.onWindowShown();
    service.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    service.root.layout(0,0,1080,service.root.getMeasuredHeight());
    check(board.sx>0&&board.sy>0&&board.mode==0&&!board.learning,"board");
  }
  private void sync(){
    int a=Selection.getSelectionStart(service.editor.getEditable());
    int b=Selection.getSelectionEnd(service.editor.getEditable());
    if(a!=anchor||b!=head)service.onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void expect(String step,String value,int cursor){
    sync();
    check(value.contentEquals(service.editor.getEditable())&&anchor==cursor&&head==cursor,step);
  }
  private void type(String raw){
    for(int i=0;i<raw.length();i++){typing.action(raw.substring(i,i+1));sync();}
  }
  private void finger(int phase,float x,float y,long down,int elapsed){
    MotionEvent e=MotionEvent.obtain(down,down+elapsed,phase,x*board.sx,y*board.sy,0);
    try{check(board.onTouchEvent(e),"dispatch");}finally{e.recycle();}
  }
  private Azerty.Key key(String label){
    for(Azerty.Key k:board.keys)if(k.title.equalsIgnoreCase(label))return k;
    throw new AssertionError("compound_missing_key");
  }
  private void tap(float x,float y,int ms){
    long t=SystemClock.uptimeMillis();
    finger(MotionEvent.ACTION_DOWN,x,y,t,0);
    finger(MotionEvent.ACTION_UP,x,y,t,ms);sync();
  }
  private void tap(String key,boolean hold){
    Azerty.Key k=key(key);
    tap(k.rect.centerX(),k.rect.centerY(),hold?Azerty.HOLD_MS+20:45);
  }
  private void typed(String raw,String target,String id){
    open("");type(raw);tap("space",false);
    expect(id,target+" ",target.length()+1);
  }
  private void typing(Bundle out){
    typed("la-bas","là-bas","accent");
    typed("labas","là-bas","joined");
    typed("rendezvous","rendez-vous","appointment");
    typed("peutetre","peut-être","maybe");
    typed("parla","parla","ambiguous");
    open("");
    tap("l",false);tap("a",true);tap("h",true);
    tap("b",false);tap("a",false);tap("s",false);tap(".",false);
    expect("held_h","là-bas.",7);
    out.putString("compound_typing","PASS");
    typed("COVID-19","COVID-19","covid");
    typed("sous-cutanee","sous-cutanée","clinical_accent");
    out.putString("compound_medical","PASS");
  }
  private void waitChoice(String word,String step)throws Exception{
    long until=SystemClock.uptimeMillis()+6000;
    do{
      if(ui(test,()->Arrays.asList(board.suggestions).contains(word)))return;
      Thread.sleep(24);
    }while(SystemClock.uptimeMillis()<until);
    throw new AssertionError("compound_"+step+"_missing");
  }
  private void choose(String target){
    int i=Arrays.asList(board.suggestions).indexOf(target);
    check(i>=0,"stale_choice");
    tap(120+816*(i+.5f)/board.suggestions.length,64,45);
  }
  private void completion(String prefix,String target,String step)throws Exception{
    ui(test,()->{open("");type(prefix);return null;});
    waitChoice(target,step);
    ui(test,()->{
      expect(step+"_pending",prefix,prefix.length());
      choose(target);
      expect(step+"_replace",target,target.length());
      return null;
    });
  }
  private void retap(int offset)throws Exception{
    String left="Je vais ",right=" demain.",raw=left+"la-bas"+right;
    int pos=left.length()+offset;
    ui(test,()->{open(raw);service.editor.setSelection(pos,pos);sync();return null;});
    waitChoice("là-bas","retap"+offset);
    ui(test,()->{
      expect("retap_before",raw,pos);
      choose("là-bas");
      expect("retap_replace",left+"là-bas"+right,left.length()+"là-bas".length());
      typing.action("undo");expect("retap_undo",raw,pos);
      return null;
    });
  }
  private void trace(String path){
    long t=SystemClock.uptimeMillis();
    float lastX=0,lastY=0;
    for(int i=0;i<path.length();i++){
      Azerty.Key k=key(path.substring(i,i+1));
      float x=k.rect.centerX(),y=k.rect.centerY();
      if(i==0)finger(MotionEvent.ACTION_DOWN,x,y,t,0);
      else for(int j=1;j<=9;j++)
        finger(MotionEvent.ACTION_MOVE,lastX+(x-lastX)*j/9,lastY+(y-lastY)*j/9,t,((i-1)*9+j)*11);
      lastX=x;lastY=y;
    }
    finger(MotionEvent.ACTION_UP,lastX,lastY,t,(path.length()-1)*99+25);
  }
  private void swipe(Bundle out)throws Exception{
    ui(test,()->{open("");trace("labas");return null;});
    waitChoice("là-bas","swipe");
    ui(test,()->{
      check(board.suggestions.length>0&&"là-bas".equals(board.suggestions[0]),"swipe_top");
      expect("swipe_text","là-bas",6);
      out.putString("compound_swipe","PASS");
      typing.action("undo");expect("swipe_undo","",0);
      out.putString("compound_undo","PASS");
      return null;
    });
  }
  private void pair(Bundle out)throws Exception{
    ui(test,()->{open("");trace("la");return null;});
    waitChoice("la","pair_first");
    ui(test,()->{
      expect("pair_first","la",2);
      trace("bas");
      return null;
    });
    waitChoice("là-bas","pair_second");
    ui(test,()->{
      expect("pair_joined","là-bas",6);
      typing.action("undo");expect("pair_undo","la",2);
      out.putString("compound_pair","PASS");
      return null;
    });
  }

  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName())&&
        !Journal.prefs(app).getBoolean("on",false),"isolation");
    CountDownLatch ready=new CountDownLatch(1);
    Glide.prepare(app,ready::countDown);
    PersonalWords.prepare(app);
    PersonalWords.WORKER.submit(()->{}).get(25,TimeUnit.SECONDS);
    TypoCorrector.load(app.getAssets());
    check(ready.await(20,TimeUnit.SECONDS)&&Glide.ready(),"init");
    CompoundEditorCheck fixture=ui(test,()->new CompoundEditorCheck(test));
    SharedPreferences p=fixture.board.prefs;
    Map<String,?> saved=p.getAll();
    String[] flags={"autoCaps","autoAccents","autoCorrect","autoGrammar","typedSuggestions",
        "retapWords","ctxPhrase","ctxMedical","cal"};
    try{
      SharedPreferences.Editor e=p.edit();
      for(String key:flags)e.putBoolean(key,!"autoCaps".equals(key));
      e.apply();
      ui(test,()->{fixture.typing(out);return null;});
      fixture.completion("la-b","là-bas","prefix");
      fixture.completion("labas","là-bas","joined");
      fixture.completion("sous-cut","sous-cutané","clinical");
      out.putString("compound_suggestions","PASS");
      fixture.retap(1);
      fixture.retap(4);
      out.putString("compound_retap","PASS");
      fixture.swipe(out);
      fixture.pair(out);
      check(p.edit().putBoolean("autoCaps",true).commit(),"caps_on");
      ui(test,()->{
        fixture.open("");
        for(String k:new String[]{"l","a","b","a","s","space"})fixture.tap(k,false);
        fixture.expect("caps_typed","Là-bas ",7);
        fixture.typing.action("del");fixture.expect("revert","Labas",5);
        fixture.open("");
        fixture.trace("labas");
        return null;
      });
      fixture.waitChoice("Là-bas","caps_swipe");
      ui(test,()->{fixture.expect("caps_swipe_text","Là-bas",6);return null;});
      out.putString("compound_caps","PASS");
      check(p.edit().putBoolean("autoCaps",false).putBoolean("autoCorrect",false).commit(),"correction_off");
      ui(test,()->{
        fixture.typed("labas","labas","disabled");
        fixture.typed("la-bas","la-bas","disabled_dash");
        return null;
      });
      out.putString("compound_disabled","PASS");
      out.putString("compound_editor","PASS");
    }finally{
      test.runOnMainSync(fixture.service::onWindowHidden);
      SharedPreferences.Editor restore=p.edit();
      for(String key:flags){
        if(saved.get(key) instanceof Boolean v)restore.putBoolean(key,v);
        else restore.remove(key);
      }
      check(restore.commit(),"prefs_restore");
    }
  }
}
