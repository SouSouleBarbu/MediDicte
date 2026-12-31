package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Runs with the test editor. Clipboard gestures are captured by a stub, never sent to Android. */
final class SentenceCaseCheck {
  private static void finger(Azerty board,int action,float x,float y,long t,int delta){
    MotionEvent e=MotionEvent.obtain(t,t+delta,action,x*board.sx,y*board.sy,0);
    try {board.onTouchEvent(e);}finally{e.recycle();}
  }
  private static void layout(View v){
    v.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    v.layout(0,0,1080,v.getMeasuredHeight());
  }
  private static void tap(Azerty v,String name){
    for(Azerty.Key key:v.keys)if(key.title.equalsIgnoreCase(name)){
      long t=SystemClock.uptimeMillis();
      float x=key.rect.centerX(),y=key.rect.centerY();
      finger(v,0,x,y,t,0);finger(v,1,x,y,t,60);return;
    }
    throw new AssertionError("Touche "+name);
  }
  private static void checkIcon(Instrumentation test){
    ArrayList<String> actions=new ArrayList<>();
    Azerty v=new Azerty(test.getTargetContext(),new Azerty.Host(){
      public void action(String value){actions.add(value);}
      public void glide(float[] data,int shift){throw new AssertionError("Geste sur la barre");}
    });
    layout(v);
    long t=SystemClock.uptimeMillis();
    finger(v,0,699,63,t,0);finger(v,1,699,63,t,70);
    finger(v,0,699,63,t,0);v.hold();finger(v,1,699,63,t,240);
    finger(v,0,699,63,t,0);finger(v,1,699,63,t,210);
    finger(v,0,699,63,t,0);finger(v,2,858,63,t,60);v.hold();finger(v,1,699,63,t,220);
    finger(v,0,699,63,t,0);finger(v,3,699,63,t,50);v.hold();
    if(!actions.equals(Arrays.asList("history","paste","paste")))throw new AssertionError("Presse-papiers "+actions);
  }
  private static void swipe(Azerty v,String word){
    long t=SystemClock.uptimeMillis();float px=0,py=0;
    for(int i=0;i<word.length();i++){
      for(Azerty.Key key:v.keys)if(key.title.equalsIgnoreCase(word.substring(i,i+1))){
        float x=key.rect.centerX(),y=key.rect.centerY();
        if(i==0)finger(v,0,x,y,t,0);
        else for(int j=1;j<=9;j++)finger(v,2,px+(x-px)*j/9,py+(y-py)*j/9,t,((i-1)*9+j)*11);
        px=x;py=y;break;
      }
    }
    finger(v,1,px,py,t,920);
  }
  static void run(Instrumentation test,Bundle out) throws Exception {
    AtomicReference<Throwable> error=new AtomicReference<>();
    for(boolean manual:new boolean[]{false,true}){
      AtomicReference<KeyboardCheck> holder=new AtomicReference<>();
      AtomicReference<Azerty> board=new AtomicReference<>();
      String left=manual?"Fin. ":"Fin.";
      test.runOnMainSync(()->{
        try{
          KeyboardCheck k=new KeyboardCheck(test.getTargetContext());holder.set(k);
          k.toBoard();k.onWindowShown();layout(k.root);
          Field f=DictationService.class.getDeclaredField("typing");f.setAccessible(true);
          Typing typing=(Typing)f.get(k);Azerty v=typing.board;board.set(v);
          typing.refreshCase();
          if(!manual){
            checkIcon(test);
            tap(v,"a");tap(v,"b");tap(v,".");tap(v,"space");tap(v,"c");
            if(!"Ab. C".contentEquals(k.editor.getEditable()))throw new AssertionError("Majuscule de phrase");
            tap(v,"del");
            if(v.shift!=1)throw new AssertionError("Majuscule après suppression");
            tap(v,"shift");typing.refreshCase();tap(v,"c");
            if(!"Ab. c".contentEquals(k.editor.getEditable()))throw new AssertionError("Majuscule désactivée");
            out.putString("caps_tap","PASS");out.putString("clipboard_gestures","PASS");
          }
          k.editor.getEditable().clear();k.editor.commitText(left,1);
          k.onUpdateSelection(0,0,left.length(),left.length(),-1,-1);
          if(manual)tap(v,"shift");
          swipe(v,"metformine");
        }catch(Throwable failure){error.set(failure);}
      });
      if(error.get()!=null)throw new Exception(error.get());
      CountDownLatch done=new CountDownLatch(1);
      Glide.prepare(test.getTargetContext(),done::countDown);
      if(!done.await(15,TimeUnit.SECONDS))throw new AssertionError("Décodage de contrôle expiré");
      test.runOnMainSync(()->{
        try{
          KeyboardCheck k=holder.get();Azerty v=board.get();
          if(v.suggestions.length==0||v.shift!=0||!("Fin. "+v.suggestions[0]).contentEquals(k.editor.getEditable()))
            throw new AssertionError("Insertion et casse du glissement");
          if(Character.isUpperCase(v.suggestions[0].charAt(0))==manual)
            throw new AssertionError("Casse incorrecte après glissement");
          k.onWindowHidden();
        }catch(Throwable failure){error.set(failure);}
      });
      if(error.get()!=null)throw new Exception(error.get());
    }
    out.putString("caps_swipe","PASS");
  }
}
