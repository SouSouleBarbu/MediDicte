package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.icu.lang.UCharacter;
import android.icu.lang.UProperty;
import android.icu.text.BreakIterator;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import java.lang.reflect.Field;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static android.text.InputType.*;

/** Off-screen keyboard, synthetic editor. Only the test keyboard is rendered. */
final class EmojiCheck {
  private static final String[] REQUIRED={"😘","👎","❌","❤️"};
  private static final String LEFT="Merci ",RIGHT=" à bientôt.";
  private final KeyboardCheck service;
  private final Azerty board;

  private EmojiCheck(KeyboardCheck service)throws Exception{
    this.service=service;
    Field field=DictationService.class.getDeclaredField("typing");
    field.setAccessible(true);
    board=((Typing)field.get(service)).board;
  }

  private static void check(boolean ok,String name){
    if(!ok)throw new AssertionError("emoji_"+name);
  }

  private void open(int type,String hint,int width){
    service.onWindowHidden();
    service.editor.getEditable().clear();
    Selection.setSelection(service.editor.getEditable(),0);
    service.info.inputType=type;
    service.info.hintText=hint;
    service.info.initialSelStart=service.info.initialSelEnd=0;
    service.onStartInput(service.info,false);
    service.onStartInputView(service.info,false);
    service.onWindowShown();
    service.root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    service.root.layout(0,0,width,service.root.getMeasuredHeight());
    check(board.getVisibility()==View.VISIBLE&&board.sx>0&&board.sy>0&&!board.learning,"board");
  }

  private Azerty.Key find(String title){
    for(Azerty.Key key:board.keys)if(title.equals(key.title))return key;
    return null;
  }

  private void tap(String title){
    Azerty.Key key=find(title);
    check(key!=null,"missing_key");
    int start=Selection.getSelectionStart(service.editor.getEditable());
    long time=SystemClock.uptimeMillis();
    for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
      MotionEvent event=MotionEvent.obtain(time,time+40L*action,action,
          key.rect.centerX()*board.sx,key.rect.centerY()*board.sy,0);
      try{
        check(board.onTouchEvent(event),"touch");
        if(action==MotionEvent.ACTION_DOWN)check(board.pressed==key,"target");
      }finally{event.recycle();}
    }
    // The test BaseInputConnection does not dispatch cursor notifications.
    int end=Selection.getSelectionStart(service.editor.getEditable());
    if(end!=start)service.onUpdateSelection(start,start,end,end,-1,-1);
  }

  private void expect(String middle,String name){
    int cursor=LEFT.length()+middle.length();
    check((LEFT+middle+RIGHT).contentEquals(service.editor.getEditable())&&
        Selection.getSelectionStart(service.editor.getEditable())==cursor&&
        Selection.getSelectionEnd(service.editor.getEditable())==cursor,name);
  }

  private static boolean emoji(String title){
    return !title.isEmpty()&&title.codePointAt(0)>127&&
        UCharacter.hasBinaryProperty(title.codePointAt(0),UProperty.EMOJI);
  }

  // A compound key can be tappable but blank if the renderer treats it as an icon name.
  private boolean painted(Bitmap pixels,RectF rect){
    int cx=Math.round(rect.centerX()*board.sx),cy=Math.round(rect.centerY()*board.sy);
    int dx=(int)(rect.width()*board.sx*.34f),dy=(int)(rect.height()*board.sy*.30f);
    int background=pixels.getPixel(cx-dx,cy-dy);
    for(int y=cy-dy;y<=cy+dy;y+=2)for(int x=cx-dx;x<=cx+dx;x+=2)
      if(pixels.getPixel(x,y)!=background)return true;
    return false;
  }

  private Set<String> grid(){
    Set<String> titles=new LinkedHashSet<>();
    BreakIterator cluster=BreakIterator.getCharacterInstance(Locale.ROOT);
    float first=Float.MAX_VALUE;
    Bitmap pixels=Bitmap.createBitmap(board.getWidth(),board.getHeight(),Bitmap.Config.ARGB_8888);
    try{
      board.draw(new Canvas(pixels));
      for(int i=0;i<board.keys.size();i++){
        Azerty.Key key=board.keys.get(i);
        RectF r=key.rect;
        check(!r.isEmpty()&&r.left>=board.edge&&r.right<=1080-board.edge&&
            r.top>=135&&r.bottom*board.sy<=board.getHeight(),"bounds");
        check(board.hit(r.centerX(),r.centerY())==key,"collision");
        for(int j=0;j<i;j++)check(!RectF.intersects(r,board.keys.get(j).rect),"overlap");
        if(!emoji(key.title))continue;
        first=Math.min(first,r.top);
        check(titles.add(key.title),"duplicate");
        cluster.setText(key.title);
        check(cluster.next()==key.title.length(),"split");
        check(painted(pixels,r),"blank");
      }
    }finally{pixels.recycle();}
    check(titles.size()==27,"count");
    for(String title:REQUIRED)check(titles.contains(title)&&find(title).rect.top==first,"first_row");
    return titles;
  }

  private void exercise(Instrumentation test,Bundle out)throws Exception{
    open(TYPE_CLASS_TEXT,null,1080);
    service.editor.commitText(LEFT+RIGHT,1);
    service.editor.setSelection(LEFT.length(),LEFT.length());
    service.onUpdateSelection(0,0,LEFT.length(),LEFT.length(),-1,-1);
    tap("smile");
    Set<String> titles=grid();
    service.capture(test,"emoji_grid");
    String middle="";
    for(String title:REQUIRED){
      tap(title);middle+=title;
      expect(middle,"insert");
    }
    tap("ABC");
    check(find("smile")!=null&&(find("a")!=null||find("A")!=null)&&find(REQUIRED[0])==null,"abc");
    tap("smile");
    check(grid().equals(titles),"reopen");
    expect(middle,"switch");
    for(int i=REQUIRED.length-1;i>=0;i--){
      tap("del");
      middle=middle.substring(0,middle.length()-REQUIRED[i].length());
      expect(middle,"delete_"+i);
    }
    board.host.action("undo");expect("😘","undo");
    board.host.action("redo");expect("","redo");
    tap("❤️");tap("del");
    board.host.action("undo");expect("❤️","undo_heart");
    board.host.action("redo");expect("","redo_heart");
    out.putString("emoji_undo_redo","PASS");
    int compounds=0;
    for(String title:titles){
      if(title.codePointCount(0,title.length())>1)compounds++;
      tap(title);expect(title,"roundtrip_insert");
      tap("del");expect("","roundtrip_delete");
    }
    check(compounds>=1,"heart_variant");
    out.putInt("emoji_keys",titles.size());
    out.putInt("emoji_compounds",compounds);
    out.putString("emoji_insert_delete","PASS");
    out.putString("emoji_abc","PASS");

    board.prefs.edit().putBoolean("wide",true).apply();
    for(int width:new int[]{720,2160}){
      open(TYPE_CLASS_TEXT,null,width);
      tap("smile");
      check(grid().equals(titles),"resize");
    }
    out.putString("emoji_geometry","PASS");
    // Switch directly from the open grid to a sensitive field.
    for(int type:new int[]{TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD,
        TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_WEB_PASSWORD,TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        TYPE_CLASS_NUMBER|TYPE_NUMBER_VARIATION_PASSWORD,TYPE_CLASS_TEXT}){
      open(type,type==TYPE_CLASS_TEXT?"Code de vérification":null,1080);
      protectedField();
      if(type==TYPE_CLASS_TEXT){tap("ABC");protectedField();}
      if(find("?123")!=null){tap("?123");protectedField();}
    }
    out.putString("emoji_sensitive","PASS");
  }

  private void protectedField(){
    check(board.layout.sensitive()&&board.privateMode&&find("smile")==null&&
        board.suggestions.length==0&&service.editor.getEditable().length()==0,"sensitive");
    for(Azerty.Key key:board.keys)check(!emoji(key.title),"sensitive_grid");
  }

  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName())&&
        !Journal.prefs(app).getBoolean("on",false),"isolation");
    SharedPreferences prefs=app.getSharedPreferences("azerty",0);
    boolean saved=prefs.contains("wide"),wide=prefs.getBoolean("wide",false);
    CountDownLatch init=new CountDownLatch(1);
    Glide.prepare(app,init::countDown);
    check(init.await(15,TimeUnit.SECONDS)&&Glide.ready(),"glide_init");
    String prefix="traitement par ";
    FutureTask<EmojiCheck> task=new FutureTask<>(()->{
      KeyboardCheck service=new KeyboardCheck(app);
      try{
        service.startVoiceForTest=false;service.denyTestMic=true;
        service.info.packageName="org.example.emoji";
        service.info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        prefs.edit().putBoolean("wide",false).apply();
        EmojiCheck trial=new EmojiCheck(service);
        trial.exercise(test,out);
        prefs.edit().putBoolean("wide",false).apply();
        trial.open(TYPE_CLASS_TEXT,null,1080);
        service.editor.commitText(prefix,1);
        service.onUpdateSelection(0,0,prefix.length(),prefix.length(),-1,-1);
        KeyboardCheck.traceMetformine(trial.board);
        // Keep both taps on this UI turn, before the queued glide result can run.
        trial.tap("smile");trial.tap("❤️");
        check(prefix.contentEquals(service.editor.getEditable()),"wait_for_glide");
        return trial;
      }catch(Throwable failure){service.onWindowHidden();throw failure;}
    });
    try{
      test.runOnMainSync(task);
      EmojiCheck trial=task.get();
      try{
        CountDownLatch read=new CountDownLatch(1);
        Glide.prepare(app,read::countDown);
        check(read.await(10,TimeUnit.SECONDS),"glide_timeout");
        FutureTask<Void> after=new FutureTask<>(()->{
          check((prefix+"metformine❤️").contentEquals(trial.service.editor.getEditable()),"glide_order");
          trial.tap("del");
          check((prefix+"metformine").contentEquals(trial.service.editor.getEditable()),"glide_delete");
          return null;
        });
        test.runOnMainSync(after);
        after.get();
        out.putString("emoji_after_swipe","PASS");
      }finally{test.runOnMainSync(trial.service::onWindowHidden);}
    }finally{
      SharedPreferences.Editor restore=prefs.edit();
      if(saved)restore.putBoolean("wide",wide);else restore.remove("wide");
      check(restore.commit(),"restore");
    }
    out.putString("emoji","PASS");
  }
}
