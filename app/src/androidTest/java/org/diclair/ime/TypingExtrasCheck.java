package org.diclair.ime;

import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** End-to-end editing checks with synthetic traces and an isolated in-memory editor. */
final class TypingExtrasCheck {
  private static <T> T ui(Instrumentation test,Callable<T> action) throws Exception {
    FutureTask<T> task=new FutureTask<>(action);
    test.runOnMainSync(task);
    return task.get();
  }
  private static void waitForGlide(Instrumentation test) throws Exception {
    CountDownLatch done=new CountDownLatch(1);
    Glide.prepare(test.getTargetContext(),done::countDown);
    if(!done.await(15,TimeUnit.SECONDS)||!Glide.ready())throw new AssertionError("Moteur de glissement indisponible");
  }
  private static final class Fixture {
    final KeyboardCheck k;
    final Azerty v;
    int start,end;
    Fixture(Instrumentation test) throws Exception {
      k=new KeyboardCheck(test.getTargetContext());
      k.info.inputType=1;
      k.toBoard();k.onWindowShown();
      k.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
      k.root.layout(0,0,1080,k.root.getMeasuredHeight());
      Field f=DictationService.class.getDeclaredField("typing");f.setAccessible(true);
      Typing typing=(Typing)f.get(k);
      v=typing.board;
      typing.refreshCase();
    }
    // BaseInputConnection does not dispatch the host application's cursor callbacks.
    void selection(){
      int nextStart=Selection.getSelectionStart(k.editor.getEditable());
      int nextEnd=Selection.getSelectionEnd(k.editor.getEditable());
      if(start!=nextStart||end!=nextEnd){
        k.onUpdateSelection(start,end,nextStart,nextEnd,-1,-1);
        start=nextStart;end=nextEnd;
      }
    }
    void expect(String text){
      if(!text.contentEquals(k.editor.getEditable()))
        throw new AssertionError("Éditeur fictif attendu « "+text+" », obtenu « "+k.editor.getEditable()+" »");
    }
    Azerty.Key key(String name){
      for(Azerty.Key item:v.keys)if(item.title.equalsIgnoreCase(name))return item;
      throw new AssertionError("Touche "+name);
    }
    void finger(int action,float x,float y,long t,int delta){
      MotionEvent e=MotionEvent.obtain(t,t+delta,action,x*v.sx,y*v.sy,0);
      try{v.onTouchEvent(e);}finally{e.recycle();}
    }
    void tap(String name){
      Azerty.Key item=key(name);long t=SystemClock.uptimeMillis();
      float x=item.rect.centerX(),y=item.rect.centerY();
      finger(MotionEvent.ACTION_DOWN,x,y,t,0);finger(MotionEvent.ACTION_UP,x,y,t,50);
      selection();
    }
    void swipe(){
      String word="metformine";
      k.editor.commitText("traitement par ",1);selection();
      long t=SystemClock.uptimeMillis();float px=0,py=0;
      for(int i=0;i<word.length();i++){
        Azerty.Key item=key(word.substring(i,i+1));
        float x=item.rect.centerX(),y=item.rect.centerY();
        if(i==0)finger(MotionEvent.ACTION_DOWN,x,y,t,0);
        else for(int j=1;j<=9;j++)
          finger(MotionEvent.ACTION_MOVE,px+(x-px)*j/9,py+(y-py)*j/9,t,((i-1)*9+j)*11);
        px=x;py=y;
      }
      finger(MotionEvent.ACTION_UP,px,py,t,920);
    }
    void action(String value,String text){
      v.host.action(value);selection();expect(text);
    }
    void capture(Instrumentation test){capture(test,"typed_panel");}
    void capture(Instrumentation test,String key){
      Bitmap bitmap=Bitmap.createBitmap(k.root.getWidth(),k.root.getHeight(),Bitmap.Config.ARGB_8888);
      try{
        k.root.draw(new Canvas(bitmap));
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,data))throw new AssertionError("Capture des suggestions");
        Bundle status=new Bundle();
        status.putString(key,Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP));
        test.sendStatus(1,status);
      }finally{bitmap.recycle();}
    }
  }
  private static void spacing(Instrumentation test,boolean punctuation) throws Exception {
    Fixture f=ui(test,()->new Fixture(test));
    try {
      ui(test,()->{f.swipe();return null;});
      waitForGlide(test);
      ui(test,()->{
        f.selection();f.expect("traitement par metformine");
        if(punctuation){
          f.tap(".");f.expect("traitement par metformine.");
        }else{
          f.tap("a");f.expect("traitement par metformine a");
          f.tap("b");f.expect("traitement par metformine ab");
        }
        return null;
      });
    } finally {ui(test,()->{f.k.onWindowHidden();return null;});}
  }
  private static void typed(Instrumentation test,boolean accent) throws Exception {
    String phrase=accent?"Mal a":"Il a";
    String first=accent?"à":"a";
    Fixture f=ui(test,()->new Fixture(test));
    try {
      ui(test,()->{
        for(char c:phrase.toCharArray())f.tap(c==' '?"space":String.valueOf(c));
        f.expect(phrase);return null;
      });
      long deadline=SystemClock.uptimeMillis()+8000;
      for(;;){
        String[] suggestions=ui(test,()->f.v.suggestions.clone());
        if(suggestions.length>0&&first.equals(suggestions[0])&&(!accent||Arrays.asList(suggestions).contains("a")))break;
        if(SystemClock.uptimeMillis()>=deadline)
          throw new AssertionError("Suggestions pour « "+phrase+" » : "+Arrays.toString(suggestions));
        Thread.sleep(25);
      }
      ui(test,()->{
        f.expect(phrase);
        if(!first.equals(f.v.suggestions[0]))throw new AssertionError("Choix de frappe instable");
        if(accent){
          f.capture(test);
          f.action("choice0","Mal à");
          f.action("undo","Mal a");
          f.action("redo","Mal à");
        }
        return null;
      });
    } finally {ui(test,()->{f.k.onWindowHidden();return null;});}
  }
  private static void namesAndEditor(Instrumentation test)throws Exception{
    Fixture f=ui(test,()->new Fixture(test));
    try{
      ui(test,()->{
        for(char c:"bonjour sophie dupont ".toCharArray())f.tap(c==' '?"space":String.valueOf(c));
        f.expect("Bonjour Sophie Dupont ");
        f.v.host.action("grid");
        f.k.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        f.k.root.layout(0,0,1080,f.k.root.getMeasuredHeight());
        if(f.k.tools.getVisibility()!=View.VISIBLE||f.k.tools.getHeight()<450)throw new AssertionError("Édition");
        f.capture(test,"edit_panel");
        f.k.closeHistory();
        if(f.v.getVisibility()!=View.VISIBLE)throw new AssertionError("Retour au clavier");
        return null;
      });
    }finally{ui(test,()->{f.k.onWindowHidden();return null;});}
  }
  private static void dictionary(Instrumentation test)throws Exception{
    android.content.Context app=test.getTargetContext();
    if(!app.getPackageName().endsWith(".verification"))throw new AssertionError("Dictionnaire de test uniquement");
    PersonalWords.WORKER.submit(()->{
      try(ClipStore db=new ClipStore(app,true)){db.clear();db.add("ZiTestLibre");}
      try(ClipStore db=new ClipStore(app,true)){
        if(!"ZiTestLibre".equals(db.list(0,1).get(0).text))throw new AssertionError("Persistance du mot");
        db.clear();
      }
      return null;
    }).get(10,TimeUnit.SECONDS);
    CountDownLatch a=new CountDownLatch(1);
    PersonalWords.change(app,"ZiTestLibre",-1,items->{if(items!=null&&!items.isEmpty())a.countDown();});
    if(!a.await(6,TimeUnit.SECONDS))throw new AssertionError("Ajout d’un mot");
    Fixture f=ui(test,()->new Fixture(test));
    try{
      ui(test,()->{for(char c:"zite".toCharArray())f.tap(String.valueOf(c));return null;});
      long end=SystemClock.elapsedRealtime()+5000;
      while(SystemClock.elapsedRealtime()<end&&!ui(test,()->Arrays.asList(f.v.suggestions).contains("ZiTestLibre")))Thread.sleep(35);
      ui(test,()->{f.action("choice0","ZiTestLibre");return null;});
    }finally{
      ui(test,()->{f.k.onWindowHidden();return null;});
      long id=PersonalWords.WORKER.submit(()->{
        try(ClipStore db=new ClipStore(app,true)){return db.list(0,1).get(0).id;}
      }).get(6,TimeUnit.SECONDS);
      CountDownLatch b=new CountDownLatch(1);
      PersonalWords.change(app,null,id,items->{if(items!=null&&items.isEmpty())b.countDown();});
      if(!b.await(6,TimeUnit.SECONDS))throw new AssertionError("Suppression d’un mot");
    }
  }
  static void run(Instrumentation test,Bundle out) throws Exception {
    waitForGlide(test);
    spacing(test,false);spacing(test,true);out.putString("swipe_to_tap_spacing","PASS");
    // Older suggestion-only path remains available when automatic accents are off.
    android.content.SharedPreferences prefs=test.getTargetContext().getSharedPreferences("azerty",0);
    boolean present=prefs.contains("autoAccents"),previous=prefs.getBoolean("autoAccents",true);
    try{
      prefs.edit().putBoolean("autoAccents",false).apply();
      typed(test,false);typed(test,true);out.putString("typed_context","PASS");
    }finally{
      if(present)prefs.edit().putBoolean("autoAccents",previous).apply();
      else prefs.edit().remove("autoAccents").apply();
    }
    out.putString("typed_undo_redo","PASS");
    namesAndEditor(test);out.putString("name_case_editor","PASS");
    dictionary(test);out.putString("personal_words","PASS");
  }
}
