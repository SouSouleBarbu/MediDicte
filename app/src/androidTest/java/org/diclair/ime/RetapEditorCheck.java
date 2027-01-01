package org.diclair.ime;

import android.app.Instrumentation;
import android.content.*;
import android.os.*;
import android.text.Selection;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import static android.text.InputType.*;

/** Exercises Android selection callbacks and toolbar taps in an isolated input connection. */
final class RetapEditorCheck {
  final Instrumentation test;
  final KeyboardCheck k;
  final Typing typing;
  final Azerty board;
  final Bundle out;
  int checks,a,b;
  private static Field field(String name)throws Exception{
    Field f=DictationService.class.getDeclaredField(name);f.setAccessible(true);return f;
  }
  private RetapEditorCheck(Instrumentation t,Bundle results)throws Exception{
    test=t;out=results;k=new KeyboardCheck(t.getTargetContext());
    typing=(Typing)field("typing").get(k);board=typing.board;
  }
  private void check(boolean ok,String step){if(!ok)throw new AssertionError(step);checks++;}
  private static <T> T ui(Instrumentation t,Callable<T> code)throws Exception{
    FutureTask<T> call=new FutureTask<>(code);t.runOnMainSync(call);return call.get();
  }
  private String text(){return k.editor.getEditable().toString();}
  private void sync(){
    int n=Selection.getSelectionStart(k.editor.getEditable()),m=Selection.getSelectionEnd(k.editor.getEditable());
    if(n!=a||m!=b)k.onUpdateSelection(a,b,n,m,-1,-1);
    a=n;b=m;
  }
  private void move(int pos){k.editor.setSelection(pos,pos);sync();}
  private void open(String text,int type){
    k.onWindowHidden();
    k.editor.getEditable().replace(0,k.editor.getEditable().length(),text);
    k.editor.setSelection(text.length(),text.length());
    k.info.inputType=type;
    k.info.initialSelStart=k.info.initialSelEnd=a=b=text.length();
    k.onStartInput(k.info,false);k.onStartInputView(k.info,false);
    k.toBoard();k.onWindowShown();
    k.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    k.root.layout(0,0,1080,k.root.getMeasuredHeight());
  }
  private void finger(int action,float x,float y,long t,int delta){
    MotionEvent e=MotionEvent.obtain(t,t+delta,action,x*board.sx,y*board.sy,0);
    try{board.onTouchEvent(e);}finally{e.recycle();}
  }
  private void choose(int index){
    float px=120+816*(index+.5f)/board.suggestions.length;
    long t=SystemClock.uptimeMillis();
    finger(0,px,64,t,0);finger(1,px,64,t,44);sync();
  }
  private String[] waitForChoices()throws Exception{
    long end=SystemClock.uptimeMillis()+4000;
    do{
      String[] words=ui(test,()->board.suggestions.clone());
      if(words.length!=0)return words;
      Thread.sleep(18);
    }while(SystemClock.uptimeMillis()<end);
    throw new AssertionError("Bandeau vide pour "+ui(test,()->text()+" @"+a));
  }
  private void example(String left,String raw,String right,String target,int offset,boolean dictate,boolean type)throws Exception{
    String input=left+raw+right;
    ui(test,()->{
      open(dictate||type?"":input,TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_MULTI_LINE);
      if(dictate){
        field("phase").set(k,DictationService.Phase.WAIT);
        field("finishRequested").setBoolean(k,true);field("target").set(k,k.editor);
        field("atStart").setInt(k,0);field("atEnd").setInt(k,0);
        Method insert=DictationService.class.getDeclaredMethod("insertResult",String.class);
        insert.setAccessible(true);insert.invoke(k,input);sync();
      }
      if(type)for(int i=0;i<input.length();i++){typing.action(input.substring(i,i+1));sync();}
      check(input.equals(text()),"Texte initial "+input+" / "+text());
      move(left.length()+offset);
      return null;
    });
    String[] choices=waitForChoices();
    ui(test,()->{
      check(input.equals(text()),"Aucune modification au toucher");
      int idx=Arrays.asList(choices).indexOf(target);
      check(idx>=0,"Cible absente "+raw+" "+Arrays.toString(choices));
      if(dictate){k.capture(test,"retapPanel");out.putString("retap_voice","PASS");}
      choose(idx);
      check(text().equals(left+target+right)&&a==b&&a==left.length()+target.length(),"Remplacement "+raw+" / "+text()+" @"+a);
      typing.action("undo");sync();
      check(input.equals(text())&&a==b&&a==left.length()+offset,"Annuler "+raw);
      typing.action("redo");sync();check(text().equals(left+target+right),"Rétablir "+raw);
      return null;
    });
    out.putString("retap_example_"+raw,String.join("/",choices));
  }
  private void swipe()throws Exception{
    CountDownLatch init=new CountDownLatch(1);
    Glide.prepare(test.getTargetContext(),init::countDown);
    check(init.await(15,TimeUnit.SECONDS)&&Glide.ready(),"Moteur de glissement");
    ui(test,()->{
      open("Je dis ",TYPE_CLASS_TEXT);
      String path="bonjour";
      long t=SystemClock.uptimeMillis();float px=0,py=0;
      for(int i=0;i<path.length();i++){
        String letter=path.substring(i,i+1);
        Azerty.Key key=board.keys.stream().filter(z->z.title.equalsIgnoreCase(letter)).findFirst().get();
        float x=key.rect.centerX(),y=key.rect.centerY();
        if(i==0)finger(0,x,y,t,0);
        else for(int j=1;j<=9;j++)finger(2,px+(x-px)*j/9,py+(y-py)*j/9,t,((i-1)*9+j)*10);
        px=x;py=y;
      }
      finger(1,px,py,t,((path.length()-1)*9+1)*10);return null;
    });
    String[] original=waitForChoices();
    check(original.length>1&&original[0].equalsIgnoreCase("bonjour"),"Glissement "+Arrays.toString(original));
    ui(test,()->{
      sync();typing.action(" ");sync();typing.action("a");sync();move(10);
      return null;
    });
    String[] recalled=waitForChoices();
    check(Arrays.asList(recalled).contains(original[1]),"Rappel "+Arrays.toString(original)+" / "+Arrays.toString(recalled));
    ui(test,()->{
      String before=text();
      choose(Arrays.asList(recalled).indexOf(original[1]));
      check(text().equals(before.replace(original[0],original[1])),"Remplacement après glissement");
      return null;
    });
    out.putString("retap_swipe","PASS");
    out.putString("retap_swipe_choices",String.join("/",original)+" → "+String.join("/",recalled));
  }
  private void drain()throws Exception{
    PersonalMemory.IO.submit(()->{}).get(12,TimeUnit.SECONDS);
  }
  private void learn()throws Exception{
    SharedPreferences p=Journal.prefs(k);
    String[] switches={"on",PersonalMemory.ENABLED,Journal.CONTEXT};
    Map<String,?> snapshot=p.getAll();
    String original="Une voie rauque.";
    try{
      drain();
      SharedPreferences.Editor start=RetapMemory.clear(p.edit());
      for(String key:switches)start.putBoolean(key,true);
      start.commit();
      ui(test,()->{open(original,TYPE_CLASS_TEXT);move(5);return null;});
      String[] first=waitForChoices();
      check(first.length>=2&&first[0].equals("voix"),"Choix initial "+Arrays.toString(first));
      ui(test,()->{choose(1);return null;});
      drain();check(p.getInt(RetapMemory.COUNT,0)==1,"Mémoriser le choix du bandeau");
      ui(test,()->{typing.action("undo");sync();return null;});
      drain();check(p.getInt(RetapMemory.COUNT,0)==0,"Retrait du choix annulé");
      ui(test,()->{typing.action("redo");sync();return null;});
      drain();check(p.getInt(RetapMemory.COUNT,0)==1,"Rétablir le choix");
      ui(test,()->{open(original,TYPE_CLASS_TEXT);move(5);return null;});
      String[] learned=waitForChoices();
      check(learned[0].equals(first[1]),"Classement après le choix "+Arrays.toString(learned));
      out.putString("retap_vote","PASS");
    }finally{
      test.runOnMainSync(k::onWindowHidden);drain();
      SharedPreferences.Editor restore=RetapMemory.clear(p.edit());
      for(String key:switches)if(snapshot.get(key) instanceof Boolean v)restore.putBoolean(key,v);else restore.remove(key);
      if(snapshot.get("retapData") instanceof String v)restore.putString("retapData",v);
      if(snapshot.get(RetapMemory.COUNT) instanceof Integer v)restore.putInt(RetapMemory.COUNT,v);
      if(snapshot.get(RetapMemory.ERROR) instanceof Boolean v)restore.putBoolean(RetapMemory.ERROR,v);
      restore.commit();
    }
  }
  private void guard()throws Exception{
    String original="Une voie rauque.";
    ui(test,()->{open(original,TYPE_CLASS_TEXT);move(6);return null;});
    waitForChoices();
    ui(test,()->{
      k.editor.getEditable().replace(4,8,"rare");k.editor.setSelection(6,6);choose(0);
      check(text().equals("Une rare rauque."),"Texte modifié avant le choix");
      open(original,TYPE_CLASS_TEXT);move(6);
      return null;
    });
    waitForChoices();
    ui(test,()->{
      k.editor.setSelection(10,10);choose(0);
      check(original.equals(text()),"Déplacement silencieux du curseur");
      open(original,TYPE_CLASS_TEXT);move(6);open("Deuxième champ.",TYPE_CLASS_TEXT);return null;
    });
    Thread.sleep(175);
    ui(test,()->{check(board.suggestions.length==0&&text().equals("Deuxième champ."),"Résultat périmé");return null;});
    for(int type:new int[]{TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD,TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
          TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_URI,TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_NO_SUGGESTIONS,TYPE_CLASS_TEXT}){
      ui(test,()->{
        k.info.imeOptions=type==TYPE_CLASS_TEXT?EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING:0;
        open(original,type);move(6);return null;
      });
      Thread.sleep(130);
      ui(test,()->{check(board.suggestions.length==0&&original.equals(text()),"Champ spécialisé "+type);return null;});
    }
    ui(test,()->{k.info.imeOptions=0;open(original,TYPE_CLASS_TEXT);k.editor.setSelection(4,8);sync();return null;});
    Thread.sleep(130);
    ui(test,()->{check(board.suggestions.length==0&&original.equals(text()),"Sélection existante");return null;});
    out.putString("retap_guard","PASS");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))throw new AssertionError();
    RetapEditorCheck r=ui(test,()->new RetapEditorCheck(test,out));
    SharedPreferences p=r.board.prefs;
    Map<String,?> saved=p.getAll();
    String[] keys={"autoAccents","autoCorrect","autoGrammar","retapWords","ctxPhrase","ctxMedical"};
    try{
      SharedPreferences.Editor e=p.edit();
      for(int i=0;i<keys.length;i++)e.putBoolean(keys[i],i>=3);
      e.apply();
      r.example("Je vais ","a"," Paris.","à",1,false,true);
      r.example("Le patient a une ","voie"," rauque.","voix",2,true,false);
      r.example("Douleur ","thoracik","…","thoracique",3,false,false);
      r.example("Suspicion de ","phlébite"," !","phlébites",0,false,false);
      r.example("👋\n« Je vais ","a"," Paris »\n","à",0,false,false);
      r.swipe();r.guard();r.learn();
      out.putInt("retap_editor_checks",r.checks);
      out.putString("retap_editor","PASS");
    }finally{
      test.runOnMainSync(r.k::onWindowHidden);
      SharedPreferences.Editor restore=p.edit();
      for(String key:keys)if(saved.get(key) instanceof Boolean v)restore.putBoolean(key,v);else restore.remove(key);
      // The isolated runner can be killed immediately on finish(). Do not leave
      // the disabled accent/grammar options behind for a later instrumentation.
      if(!restore.commit())throw new AssertionError("Restauration des options");
    }
  }
}
