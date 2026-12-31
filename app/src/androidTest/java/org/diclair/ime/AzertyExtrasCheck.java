package org.diclair.ime;

import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/** Touch routing only. The fake host cannot read an editor, the clipboard or the microphone. */
final class AzertyExtrasCheck implements Azerty.Host {
  private final ArrayList<String> actions=new ArrayList<>();
  private final Azerty board;
  private float x,y;
  private long start;
  private AzertyExtrasCheck(Instrumentation test){
    board=new Azerty(test.getTargetContext(),this);
    board.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    board.layout(0,0,1080,board.getMeasuredHeight());
  }
  @Override public void action(String value){actions.add(value);}
  @Override public void glide(float[] data,int shift){throw new AssertionError("Glissement inattendu");}
  private void expect(String... expected){
    if(!actions.equals(Arrays.asList(expected)))throw new AssertionError(Arrays.toString(expected)+" / "+actions);
    actions.clear();
  }
  private void finger(int type,float px,float py,int dt){
    MotionEvent event=MotionEvent.obtain(start,start+dt,type,px*board.sx,py*board.sy,0);
    try {board.onTouchEvent(event);}finally{event.recycle();}
  }
  private void down(float px,float py){
    start=SystemClock.uptimeMillis();x=px;y=py;finger(MotionEvent.ACTION_DOWN,x,y,0);
  }
  private void down(String title){
    for(Azerty.Key k:board.keys)if(k.title.equalsIgnoreCase(title)){
      down(k.rect.centerX(),k.rect.centerY());return;
    }
    throw new AssertionError("Touche "+title);
  }
  private void up(int dt){finger(MotionEvent.ACTION_UP,x,y,dt);}
  private void size(int width,int height){
    board.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
    board.layout(0,0,width,height);
  }
  private void capturePunctuation(Instrumentation test){
    Bitmap bitmap=Bitmap.createBitmap(board.getWidth(),board.getHeight(),Bitmap.Config.ARGB_8888);
    try {
      board.draw(new Canvas(bitmap));
      ByteArrayOutputStream bytes=new ByteArrayOutputStream();
      if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes))throw new AssertionError("Capture ponctuation");
      Bundle status=new Bundle();
      status.putString("punctuation_panel",Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP));
      test.sendStatus(1,status);
    } finally {bitmap.recycle();}
  }
  private void punctuation(Instrumentation test){
    final String signs="&%+·\"_"+";/-:'@"+"()#!,?";
    int width=board.getWidth(),height=board.getHeight();
    try {
      for(boolean portrait:new boolean[]{true,false}){
        // Same usable board sizes as the Pixel, excluding Android navigation controls.
        size(portrait?1080:2251,portrait?939:529);
        down(".");up(199);expect(".");
        down(".");up(200);expect(",");
        down(".");board.hold();
        if(!board.held||board.popupIndex!=16||!signs.equals(board.popup))
          throw new AssertionError("Ordre des 18 signes ou sélection initiale");
        if(portrait)capturePunctuation(test);
        if(board.popW<=0||board.popH<=0||board.popX<0||board.popY<0
            ||(board.popX+6*board.popW)*board.sx>board.getWidth()+.01f
            ||(board.popY+3*board.popH)*board.sy>board.getHeight()+.01f)
          throw new AssertionError("Grille de ponctuation hors écran");
        up(230);expect(",");
        for(int i=0;i<signs.length();i++){
          down(".");board.hold();
          float cx=board.popX+(i%6+.5f)*board.popW;
          float cy=board.popY+(i/6+.5f)*board.popH;
          finger(MotionEvent.ACTION_MOVE,cx,cy,230);
          if(board.popupIndex!=i)throw new AssertionError("Sélection ponctuation "+i);
          finger(MotionEvent.ACTION_UP,cx,cy,255);
          expect(signs.substring(i,i+1));
        }
        down(".");board.hold();
        finger(MotionEvent.ACTION_MOVE,board.popX+board.popW*.5f,board.popY+board.popH*.5f,230);
        finger(MotionEvent.ACTION_CANCEL,x,y,245);expect();
        if(board.held||!board.popup.isEmpty())throw new AssertionError("Annulation de la grille");
        down("e");board.hold();up(220);expect("é");
        down("o");board.hold();up(220);expect("ô");
        down(".");up(50);expect(".");
      }
    } finally {size(width,height);}
  }
  private void accents(){
    if(Azerty.HOLD_MS!=200)throw new AssertionError("Délai");
    for(boolean upper:new boolean[]{false,true}){
      board.updateCase(upper);
      for(String[] pair:new String[][]{{"a","àâäæ%"},{"e","éèêë|"},{"i","îï>"},
          {"o","ôœö{"},{"u","ùûü<"},{"c","ç'"},{"y","ÿ]"},{"m","/µ"},{"t","["},{"d","€"}}){
        String variants=upper&&!pair[0].equals("m")?pair[1].toUpperCase(Locale.FRANCE):pair[1];
        for(int j=0;j<variants.length();j++){
          down(pair[0]);board.hold();
          if(!board.held||board.popX<5||board.popX+board.popW*board.popup.length()>1075)
            throw new AssertionError("Fenêtre des variantes");
          if(j==0)up(220);
          else {
            int index=board.popupDefault==0?j:variants.length()-j-1;
            float cx=board.popX+(index+.5f)*board.popW,cy=board.popY+50;
            finger(MotionEvent.ACTION_MOVE,cx,cy,230);finger(MotionEvent.ACTION_UP,cx,cy,260);
          }
          expect(variants.substring(j,j+1));
        }
      }
    }
    board.updateCase(false);
    down("e");up(195);expect("e");
    down("e");up(200);expect("é");
    down("e");board.hold();finger(MotionEvent.ACTION_MOVE,x+board.popW,y,230);up(260);expect("é");
    down("i");board.hold();finger(MotionEvent.ACTION_CANCEL,x,y,250);expect();
  }
  private void delete(){
    if(Azerty.DELETE_HOLD_MS!=400)throw new AssertionError("Délai effacement");
    float step=board.pitch;
    down("del");expect();up(70);expect("del");
    down("del");board.hold();board.hold();up(500);expect("del","del");
    down("del");finger(MotionEvent.ACTION_MOVE,x-step,y,80);expect("deleteWords:1");
    board.hold();expect();
    finger(MotionEvent.ACTION_MOVE,x-3*step,y,125);
    finger(MotionEvent.ACTION_UP,x-3*step,y,150);expect("deleteWords:3","deleteCommit");
    down("del");finger(MotionEvent.ACTION_MOVE,x-2*step,y,60);up(125);
    expect("deleteWords:2","deleteWords:0","deleteCommit");
    down("del");finger(MotionEvent.ACTION_MOVE,x-step,y,80);
    finger(MotionEvent.ACTION_CANCEL,x-step,y,100);board.hold();expect("deleteWords:1","deleteCancel");
    down("del");finger(MotionEvent.ACTION_CANCEL,x,y,70);expect();
    down("del");finger(MotionEvent.ACTION_UP,x-step,y,110);expect("deleteWords:1","deleteCommit");
  }
  private void toolbar(){
    down(59,63);up(40);down("space");board.hold();up(240);expect("grid","picker");
    board.setChoices(new String[]{"un","deux","trois"},true);
    for(int px:new int[]{59,256,528,800,1008}){down(px,63);up(45);}
    expect("grid","choice0","choice1","choice2","undo");
    down(256,63);board.setChoices(new String[]{"abc"},false);up(50);expect();
    down(528,63);up(40);expect("choice0");
  }
  static void run(Instrumentation test,Bundle out) throws Exception {
    AtomicReference<Throwable> error=new AtomicReference<>();
    test.runOnMainSync(()->{
      try{
        AzertyExtrasCheck check=new AzertyExtrasCheck(test);
        check.accents();out.putString("accents_first","PASS");
        check.punctuation(test);out.putString("punctuation_grid","PASS");
        check.delete();out.putString("swipe_delete","PASS");
        check.toolbar();out.putString("suggestion_toolbar","PASS");
      }catch(Throwable failure){error.set(failure);}
    });
    if(error.get()!=null)throw new Exception(error.get());
  }
}
