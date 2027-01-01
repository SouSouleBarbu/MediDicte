package org.diclair.ime;

import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.FutureTask;

final class OpeningCheck {
  private static Field field(String name)throws Exception{
    Field f=DictationService.class.getDeclaredField(name);f.setAccessible(true);return f;
  }
  private static void voice(KeyboardCheck k)throws Exception{
    // Same visible panel as the mic action. No recording or audio permission.
    Method m=DictationService.class.getDeclaredMethod("displayBoard",boolean.class);
    m.setAccessible(true);m.invoke(k,false);
    field("opened").setBoolean(k,true);
    if(field("onBoard").getBoolean(k))throw new AssertionError("manual panel");
  }
  private static boolean board(KeyboardCheck k,EditorMode mode)throws Exception{
    Typing t=(Typing)field("typing").get(k);
    return field("onBoard").getBoolean(k)&&t.board.layout==mode&&
        t.board.getVisibility()==View.VISIBLE&&((View)field("panel").get(k)).getVisibility()==View.GONE;
  }
  private static void result(Bundle out,String name,boolean pass){
    out.putString("opening_"+name,pass?"PASS":"FAIL");
  }
  private static void normal(KeyboardCheck k){
    k.onWindowHidden();k.info.inputType=InputType.TYPE_CLASS_TEXT;
    k.onStartInput(k.info,false);k.onStartInputView(k.info,false);k.onWindowShown();
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(app.getPackageName()))throw new AssertionError("package");
    FutureTask<Void> task=new FutureTask<>(()->{
      KeyboardCheck k=new KeyboardCheck(app);
      try{
        k.denyTestMic=true;k.startVoiceForTest=false;
        normal(k);
        result(out,"fresh",board(k,EditorMode.TEXT));
        voice(k);
        k.onStartInput(k.info,true);k.onStartInputView(k.info,true);
        result(out,"restart",board(k,EditorMode.TEXT));
        for(int order=0;order<3;order++){
          normal(k);voice(k);k.onFinishInputView(false);k.onWindowHidden();
          if(order==0)k.onWindowShown();
          if(order!=2)k.onStartInput(k.info,true);
          if(order==2)k.onWindowShown();
          k.onStartInputView(k.info,true);
          if(order==1)k.onWindowShown();
          result(out,"order"+order,board(k,EditorMode.TEXT));
        }
        normal(k);voice(k);
        k.onFinishInputView(false);k.onStartInputView(k.info,true);
        result(out,"view",board(k,EditorMode.TEXT));
        normal(k);voice(k);
        ((BroadcastReceiver)field("screenOff").get(k)).onReceive(app,new Intent(Intent.ACTION_SCREEN_OFF));
        result(out,"locked",board(k,EditorMode.TEXT));
        normal(k);k.info.inputType=InputType.TYPE_NULL;
        k.onStartInput(k.info,false);k.onStartInputView(k.info,false);
        boolean safe=k.typingConnection()==null;
        k.info.inputType=InputType.TYPE_CLASS_TEXT;k.onStartInput(k.info,true);k.onStartInputView(k.info,true);
        result(out,"transient",safe&&board(k,EditorMode.TEXT));
        normal(k);voice(k);
        k.onStartInput(k.info,false);k.onStartInputView(k.info,false);
        result(out,"new_field",board(k,EditorMode.TEXT));
        k.startVoiceForTest=true;normal(k);
        result(out,"optin",!field("onBoard").getBoolean(k));
        k.toBoard();k.onStartInput(k.info,true);k.onStartInputView(k.info,true);
        result(out,"after_commit",board(k,EditorMode.TEXT));
        k.info.inputType=InputType.TYPE_CLASS_PHONE;
        k.onStartInput(k.info,true);k.onStartInputView(k.info,true);
        result(out,"phone",board(k,EditorMode.PHONE));
        k.info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        k.onStartInput(k.info,true);k.onStartInputView(k.info,true);
        result(out,"email",board(k,EditorMode.EMAIL));
        k.info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
        k.onStartInput(k.info,true);k.onStartInputView(k.info,true);
        result(out,"password",board(k,EditorMode.PASSWORD));
        result(out,"no_audio",field("target").get(k)==null);
        if(Models.ready(app)){
          // KeyboardCheck.microphone() is a PCM stub, never the Android microphone.
          k.startVoiceForTest=false;k.denyTestMic=false;
          Field pcm=KeyboardCheck.class.getDeclaredField("recording");pcm.setAccessible(true);
          pcm.set(k,new short[16000]);k.stopPressed.countDown();
          normal(k);
          k.toVoice();
          k.onWindowShown();k.onStartInputView(k.info,true);
          result(out,"manual",!field("onBoard").getBoolean(k)&&field("target").get(k)==k.editor
              &&field("phase").get(k)==DictationService.Phase.RECORD);
          k.onFinishInputView(false);k.onWindowHidden();
          k.onWindowShown();k.onStartInput(k.info,true);k.onStartInputView(k.info,true);
          result(out,"no_restart",board(k,EditorMode.TEXT)&&field("target").get(k)==null);
        }
      }finally{k.onWindowHidden();}
      return null;
    });
    test.runOnMainSync(task);task.get();
    for(String name:out.keySet())if(name.startsWith("opening_")&&!"PASS".equals(out.getString(name)))
      throw new AssertionError("opening failed");
  }
}
