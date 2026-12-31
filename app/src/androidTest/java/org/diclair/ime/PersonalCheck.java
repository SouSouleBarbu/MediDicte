package org.diclair.ime;

import android.app.Instrumentation;
import android.content.*;
import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import java.lang.reflect.Field;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

final class PersonalCheck {
  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
  static <T>T ui(Instrumentation t,Callable<T> code)throws Exception{
    FutureTask<T> f=new FutureTask<>(code);t.runOnMainSync(f);return f.get();
  }
  static void waitIO()throws Exception{PersonalMemory.IO.submit(()->{}).get(10,TimeUnit.SECONDS);}
  static float[] fixture(Instrumentation t)throws Exception{
    if(!Arrays.asList(t.getContext().getAssets().list("")).contains("personalReplay"))return null;
    Set<String> ids=new HashSet<>();
    try(BufferedReader br=new BufferedReader(new InputStreamReader(t.getContext().getAssets().open("personalReplay/gold.tsv"),"UTF-8"))){
      for(String s;(s=br.readLine())!=null;)if(s.endsWith("\tcafé"))ids.add(s.split("\t")[0]);
    }
    try(BufferedReader br=new BufferedReader(new InputStreamReader(t.getContext().getAssets().open("personalReplay/gestures.tsv"),"UTF-8"))){
      for(String s;(s=br.readLine())!=null;){
        StringTokenizer st=new StringTokenizer(s);if(!ids.contains(st.nextToken()))continue;
        float[] p=new float[Integer.parseInt(st.nextToken())*3];
        for(int i=0;i<p.length;i++)p[i]=Float.parseFloat(st.nextToken());
        String[] result=Glide.replay(t.getTargetContext(),p,true);
        if(result.length>=2&&"cage".equals(result[0])&&"café".equals(result[1]))return p;
      }
    }
    return null;
  }
  static final class Editor {
    KeyboardCheck k;Typing typing;
    Editor(Context c,float[] p,int flags)throws Exception{
      k=new KeyboardCheck(c);k.info.imeOptions=flags;k.toBoard();k.onWindowShown();
      Field field=DictationService.class.getDeclaredField("typing");field.setAccessible(true);
      typing=(Typing)field.get(k);typing.glide(p.clone(),0);
    }
    void cursor(){
      int at=k.editor.getEditable().length();
      k.onUpdateSelection(0,0,at,at,-1,-1);
    }
  }
  static Editor opened(Instrumentation t,float[] p,int flags,String expect)throws Exception{
    Editor e=ui(t,()->new Editor(t.getTargetContext(),p,flags));
    CountDownLatch gate=new CountDownLatch(1);
    Glide.prepare(t.getTargetContext(),gate::countDown);
    check(gate.await(10,TimeUnit.SECONDS),"worker");
    ui(t,()->{e.cursor();check(expect.equalsIgnoreCase(e.k.editor.getEditable().toString()),"reclassement "+flags);return null;});
    return e;
  }
  static void finish(Instrumentation t,Editor e)throws Exception{
    ui(t,()->{e.typing.forget();e.k.onWindowHidden();return null;});
  }
  static void run(Instrumentation t,Bundle out)throws Exception{
    Context c=t.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))return;
    Journal j=Journal.get(c);SharedPreferences p=j.options;
    check(j.count()==0&&!p.getBoolean("on",false),"test isolé requis");
    try{
      p.edit().putBoolean("on",true).commit();PersonalMemory.setting(p,true);waitIO();
      float[] f=fixture(t);
      if(f!=null&&Glide.profile(true)==SwipeModel.Profile.PIXEL){
        Editor undo=opened(t,f,0,"cage");
        ui(t,()->{undo.typing.action("choice1");undo.typing.action("undo");undo.typing.forget();return null;});
        waitIO();check(PersonalMemory.read(p).size()==0,"annulation");
        Editor e=opened(t,f,0,"cage");
        ui(t,()->{e.typing.action("choice1");check("café".equalsIgnoreCase(e.k.editor.getEditable().toString()),"choix");e.typing.forget();return null;});
        waitIO();check(PersonalMemory.read(p).size()==1,"mémorisation");
        PersonalMemory.setting(p,false);waitIO();finish(t,opened(t,f,0,"cage"));
        PersonalMemory.setting(p,true);waitIO();finish(t,opened(t,f,0,"café"));
        finish(t,opened(t,f,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,"cage"));
        out.putString("perso_editor","PASS");
      }
      String[] words={"pulls","pouls"};
      float[] trace={157,203,0,672,193,10,1060,179,22};
      PersonalMemory.Sample stale=new PersonalMemory.Sample(trace,1,p);
      PersonalMemory.reset(p);waitIO();
      stale.choose(p,words,"pouls");waitIO();
      check(PersonalMemory.read(p).size()==0,"réinitialisation");
      PersonalMemory.Sample s=new PersonalMemory.Sample(trace,1,p);
      s.choose(p,words,"pouls");waitIO();
      check(PersonalMemory.read(p).size()==1&&"pouls".equals(s.order(p,words)[0]),"lecture");
      PersonalMemory.setting(p,false);check(s.order(p,words)==words,"pause");waitIO();
      out.putString("perso_storage","PASS");
    }finally{
      PersonalMemory.setting(p,false);PersonalMemory.reset(p);waitIO();
      p.edit().putBoolean("on",false).commit();
      Journal.IO.submit(()->{j.erase();return null;}).get(10,TimeUnit.SECONDS);
    }
  }
}
