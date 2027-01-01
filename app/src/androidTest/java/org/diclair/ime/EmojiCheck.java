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
import java.util.ArrayList;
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
  private static final String RECENT="emojiRecent";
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

  private RectF panelKey(String token){
    check(board.mode==3,"panel");
    RectF r=board.emoji.bounds(token);
    check(r!=null&&!r.isEmpty(),"missing_panel_key");
    check(token.equals(board.emoji.hit(r.centerX(),r.centerY())),"collision");
    return new RectF(r);
  }

  private void touch(long down,long now,int action,float x,float y){
    MotionEvent event=MotionEvent.obtain(down,now,action,x*board.sx,y*board.sy,0);
    try{check(board.onTouchEvent(event),"touch");}finally{event.recycle();}
  }

  private void tap(String title){
    RectF r;
    if(board.mode==3)r=panelKey(title);
    else{
      Azerty.Key key=find(title);
      check(key!=null,"missing_key");
      r=key.rect;
    }
    int start=Selection.getSelectionStart(service.editor.getEditable());
    long time=SystemClock.uptimeMillis();
    touch(time,time,MotionEvent.ACTION_DOWN,r.centerX(),r.centerY());
    touch(time,time+40,MotionEvent.ACTION_UP,r.centerX(),r.centerY());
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
    check(board.mode==3&&board.emoji.offset()==0,"start");
    Set<String> titles=new LinkedHashSet<>();
    ArrayList<RectF> cells=new ArrayList<>();
    BreakIterator cluster=BreakIterator.getCharacterInstance(Locale.ROOT);
    Bitmap pixels=Bitmap.createBitmap(board.getWidth(),board.getHeight(),Bitmap.Config.ARGB_8888);
    try{
      board.draw(new Canvas(pixels));
      for(String title:EmojiPalette.initial()){
        RectF r=panelKey(title);
        check(r.left>=board.edge-.01f&&r.right<=1080-board.edge+.01f,"margin");
        check(emoji(title)&&titles.add(title),"duplicate");
        cluster.setText(title);
        check(cluster.next()==title.length(),"split");
        check(painted(pixels,r),"blank");
        int i=cells.size();
        if(i%9!=0)check(r.centerX()>cells.get(i-1).centerX()&&r.top==cells.get(i-1).top,"column");
        if(i>=9)check(r.top>cells.get(i-9).top,"row");
        cells.add(r);
      }
      check(titles.size()==27,"count");
      for(String title:REQUIRED)check(titles.contains(title)&&panelKey(title).top==cells.get(0).top,"first_row");
      for(int i=0;i<10;i++)cells.add(panelKey("section:"+i));
      for(String command:new String[]{"ABC","?123","space","del","return"})cells.add(panelKey(command));
      for(int i=0;i<cells.size();i++){
        RectF r=cells.get(i);
        check(r.left>=0&&r.right<=1080.01f&&r.top>=0&&r.bottom*board.sy<=board.getHeight()+.01f,"bounds");
        // Adjacent cells can differ by one float rounding unit.
        RectF inside=new RectF(r);inside.inset(.01f,.01f);
        for(int j=0;j<i;j++)check(!RectF.intersects(inside,cells.get(j)),"overlap");
      }
    }finally{pixels.recycle();}
    return titles;
  }

  private String flag(){
    tap("section:9");
    // Choose a flag composed of two regional indicators, not a single pennant.
    for(String token:EmojiCatalog.entries(8)){
      int cp=token.codePointAt(0);
      if(cp>=0x1f1e6&&cp<=0x1f1ff&&token.codePointCount(0,token.length())==2
          &&board.emoji.bounds(token)!=null)return token;
    }
    throw new AssertionError("emoji_no_flag");
  }

  private void scroll(Bundle out){
    RectF from=panelKey(EmojiPalette.initial()[22]);
    long t=SystemClock.uptimeMillis();
    int start=board.emoji.offset();
    touch(t,t,MotionEvent.ACTION_DOWN,from.centerX(),from.centerY());
    for(int i=1;i<=6;i++)
      touch(t,t+40L*i,MotionEvent.ACTION_MOVE,from.centerX(),from.centerY()-35*i);
    touch(t,t+300,MotionEvent.ACTION_UP,from.centerX(),from.centerY()-210);
    check(board.mode==3&&board.emoji.offset()>start,"drag");
    expect("","drag_text");
    tap("section:1");
    check(board.emoji.offset()>start,"faces");
    for(String glyph:EmojiCatalog.entries(0))if(board.letters.hasGlyph(glyph)){panelKey(glyph);break;}
    int faces=board.emoji.offset();
    String flag=flag();
    check(board.emoji.offset()>faces,"flags");
    tap(flag);expect(flag,"flag_insert");
    tap("del");expect("","flag_delete");
    tap("section:0");
    check(board.emoji.offset()==start,"recent_scroll");
    panelKey(EmojiPalette.initial()[0]);
    expect("","section_text");
    check(!board.prefs.contains(RECENT),"private_recent");
    out.putString("emoji_scroll","PASS");
    out.putString("emoji_categories","PASS");
    out.putString("emoji_flag","PASS");
  }

  private void searchAndVariants(Bundle out){
    tap("search");
    tap("del");expect("","empty_search_safe");
    for(char c:"pouce bas".toCharArray())tap(c==' '?"space":"key:"+c);
    expect("","query_stays_in_keyboard");
    tap("👎");expect("👎","search_insert");
    tap("clear");tap("del");expect("👎","query_delete_safe");
    tap("back");tap("del");expect("","search_restore");
    out.putString("emoji_search","PASS");
    RectF thumb=panelKey("👍");
    long down=SystemClock.uptimeMillis();
    touch(down,down,MotionEvent.ACTION_DOWN,thumb.centerX(),thumb.centerY());
    touch(down,down+Azerty.HOLD_MS+1,MotionEvent.ACTION_UP,thumb.centerX(),thumb.centerY());
    expect("","variant_hold");
    tap("👍🏽");expect("👍🏽","variant_commit");
    tap("del");expect("","variant_delete");
    check(!board.prefs.contains(RECENT),"variant_private");
    out.putString("emoji_variants","PASS");
  }

  private void recents(Bundle out){
    int flags=service.info.imeOptions;
    try{
      service.info.imeOptions=0;
      open(TYPE_CLASS_TEXT,null,1080);
      tap("smile");
      RectF first=panelKey(EmojiPalette.initial()[0]);
      String flag=flag();
      tap(flag);
      check(flag.contentEquals(service.editor.getEditable()),"recent_insert");
      tap("ABC");tap("smile");
      check(board.emoji.offset()==0&&flag.equals(board.emoji.hit(first.centerX(),first.centerY())),"recent_first");
      String stored=board.prefs.getString(RECENT,"");
      check(!stored.isEmpty(),"recent_saved");
      service.info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
      open(TYPE_CLASS_TEXT,null,1080);
      tap("smile");tap("❤️");
      check("❤️".contentEquals(service.editor.getEditable())&&stored.equals(board.prefs.getString(RECENT,"")),
          "recent_protected");
      out.putString("emoji_recents","PASS");
      out.putString("emoji_recent_private","PASS");
    }finally{service.info.imeOptions=flags;}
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
    scroll(out);
    searchAndVariants(out);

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
    recents(out);
  }

  private void protectedField(){
    check(board.mode!=3&&board.layout.sensitive()&&board.privateMode&&find("smile")==null&&
        board.suggestions.length==0&&service.editor.getEditable().length()==0,"sensitive");
    for(Azerty.Key key:board.keys)check(!emoji(key.title),"sensitive_grid");
  }

  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName())&&
        !Journal.prefs(app).getBoolean("on",false),"isolation");
    SharedPreferences prefs=app.getSharedPreferences("azerty",0);
    boolean saved=prefs.contains("wide"),wide=prefs.getBoolean("wide",false);
    String recent=prefs.getString(RECENT,null);
    CountDownLatch init=new CountDownLatch(1);
    Glide.prepare(app,init::countDown);
    check(init.await(15,TimeUnit.SECONDS)&&Glide.ready(),"glide_init");
    String prefix="traitement par ";
    FutureTask<EmojiCheck> task=new FutureTask<>(()->{
      prefs.edit().remove(RECENT).putBoolean("wide",false).apply();
      KeyboardCheck service=new KeyboardCheck(app);
      try{
        service.startVoiceForTest=false;service.denyTestMic=true;
        service.info.packageName="org.example.emoji";
        service.info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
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
      if(recent==null)restore.remove(RECENT);else restore.putString(RECENT,recent);
      check(restore.commit(),"restore");
    }
    out.putString("emoji","PASS");
  }
}
