package org.diclair.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.inputmethod.EditorInfo;
import android.text.InputType;

/** UI thread only. Keep the two thumbs, rotations and inset settings separate. */
final class TouchStore {
  static final String FILE="touch_adapt_v1";
  private static int revision;
  private final SharedPreferences data;
  private int loaded=-1,pending;
  private String layout;
  private TouchAdapt left,right;

  TouchStore(Context c){data=c.getSharedPreferences(FILE,Context.MODE_PRIVATE);}
  static void reset(Context c){
    revision++;
    c.getSharedPreferences(FILE,Context.MODE_PRIVATE).edit().clear().apply();
  }
  static boolean allowed(EditorInfo field){
    return field!=null&&CorrectionBook.allowed(field.inputType,field.imeOptions)&&
        (field.inputType&InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0;
  }
  void select(Context context,boolean wide){
    boolean landscape=context.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
    String key=landscape?(wide?"LW":"LN"):(wide?"PW":"PN");
    if(key.equals(layout)&&loaded==revision)return;
    flush();
    loaded=revision;layout=key;
    left=read("left");right=read("right");
  }
  private TouchAdapt read(String name){return TouchAdapt.decode(data.getString(layout+name,null));}

  void tap(boolean firstHalf,float dx,float dy){
    if(loaded==revision&&(firstHalf?left:right).tap(dx,dy)&&++pending>=8)flush();
  }
  void flush(){
    if(pending>0&&loaded==revision){
      data.edit().putString(layout+"left",left.encode()).putString(layout+"right",right.encode()).apply();
    }
    pending=0;
  }
  // Blend over the two central columns to avoid a hard boundary between thumbs.
  private float interpolate(float column,float a,float b){
    if((column<5?left:right).size()<TouchAdapt.MIN_SAMPLES)return 0;
    return a+(b-a)*Math.max(0,Math.min(1,(column-4)*.5f));
  }
  float offsetX(float column){
    return interpolate(column,left.dx(TouchAdapt.TAP_LIMIT),right.dx(TouchAdapt.TAP_LIMIT));
  }
  float offsetY(float column){
    return interpolate(column,left.dy(TouchAdapt.TAP_LIMIT),right.dy(TouchAdapt.TAP_LIMIT));
  }

  static final class Gesture {
    final TouchAdapt.Ends ends;
    final String key;
    final int epoch;
    private boolean used;
    Gesture(String key,float[] coords,SwipeModel.Profile profile){
      this.key=key;epoch=revision;ends=new TouchAdapt.Ends(coords,profile);
    }
  }
  Gesture adapt(float[] coords,SwipeModel.Profile profile){
    if(coords==null||coords.length<9||coords.length%3!=0||loaded!=revision)return null;
    for(int i=0;i<3;i++)if(!Float.isFinite(coords[i])||!Float.isFinite(coords[coords.length-1-i]))return null;
    String key=layout+profile.name();
    Gesture gesture=new Gesture(key,coords,profile);
    TouchAdapt.decode(data.getString(key,null)).adjust(coords);
    return gesture;
  }
  void confirm(Gesture gesture,String word){
    if(gesture==null||gesture.used||gesture.epoch!=revision||word==null)return;
    gesture.used=true;
    TouchAdapt profile=TouchAdapt.decode(data.getString(gesture.key,null));
    if(profile.confirm(gesture.ends,word))data.edit().putString(gesture.key,profile.encode()).apply();
  }
}
