package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.TextView;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Time a fresh dispatch to an actual, attached TextView, not an offscreen bitmap.
 * Uses packaged PCM in the application-under-test only. The recording path and
 * the keyboard are never started. No Activity launch may block instrumentation.
 */
final class AdvancedLatencyCheck {
  private static final String TOKEN="org.diclair.ime.verification.latency";
  private static final String[] KEYS={"latency_068","latency_fast","latency_balanced","latency_max"};
  private static final String[] TITLES={"0.6.8","Rapide","Équilibré","Précision maximale"};
  private static final class Frame {
    final CountDownLatch ready=new CountDownLatch(1);
    volatile long timestamp;
  }
  private static final class Display extends TextView {
    final Rect bounds=new Rect();
    Frame pending;
    Display(Activity a){
      super(a);
      setBackgroundColor(Ui.PAPER);
      setTextColor(Ui.INK);
      setTextSize(20);
      setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
      int margin=Ui.dp(a,24);
      setPadding(margin,margin,margin,margin);
      setOnTouchListener((v,e)->true);
    }
    void show(String text,Frame frame){
      pending=frame;
      setText(text);
      invalidate();
    }
    @Override public void onWindowFocusChanged(boolean focused){
      super.onWindowFocusChanged(focused);
      if(focused&&pending!=null)invalidate();
    }
    @Override protected void onDraw(Canvas canvas){
      super.onDraw(canvas);
      long time=SystemClock.elapsedRealtimeNanos();
      Frame frame=pending;
      if(frame!=null&&isAttachedToWindow()&&getWindowVisibility()==VISIBLE&&hasWindowFocus()&&isShown()
          &&getWidth()>0&&getHeight()>0&&getGlobalVisibleRect(bounds)){
        pending=null;
        frame.timestamp=time;
        frame.ready.countDown();
      }
    }
  }

  private static final class Launch implements Application.ActivityLifecycleCallbacks {
    final String token=Long.toString(SystemClock.elapsedRealtimeNanos());
    final AtomicBoolean closed=new AtomicBoolean();
    final Frame first=new Frame();
    volatile Activity activity;
    volatile Display label;
    @Override public void onActivityPostCreated(Activity a,Bundle b){
      if(!(a instanceof SpeechSettingsActivity)||!token.equals(a.getIntent().getStringExtra(TOKEN)))return;
      activity=a;
      if(closed.get()){a.finishAndRemoveTask();return;}
      a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      Display panel=new Display(a);
      label=panel;
      a.setContentView(panel);
      panel.show("MédiDicte · Test d’affichage\n\nVoix de synthèse · Micro coupé",first);
    }
    @Override public void onActivityCreated(Activity a,Bundle b){}
    @Override public void onActivityStarted(Activity a){}
    @Override public void onActivityResumed(Activity a){}
    @Override public void onActivityPaused(Activity a){}
    @Override public void onActivityStopped(Activity a){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
    @Override public void onActivityDestroyed(Activity a){}
  }

  private static boolean unlocked(Context c){
    PowerManager power=c.getSystemService(PowerManager.class);
    KeyguardManager keyguard=c.getSystemService(KeyguardManager.class);
    return power!=null&&power.isInteractive()&&keyguard!=null&&!keyguard.isKeyguardLocked();
  }
  private static int ms(long from,long to){
    return (int)((to-from+500000L)/1000000L);
  }
  private static void unavailable(Bundle out,String reason){
    out.putString("advanced_latency","UNAVAILABLE");
    out.putString("advanced_latency_reason",reason);
  }
  static void run(Instrumentation test,Bundle out,Engine e)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))
      throw new AssertionError("Copie de test requise");
    if(Looper.myLooper()==Looper.getMainLooper()||!unlocked(c)){
      unavailable(out,"screen_unavailable");return;
    }
    Application app=(Application)c.getApplicationContext();
    Launch window=new Launch();
    Bundle results=new Bundle();
    app.registerActivityLifecycleCallbacks(window);
    try{
      Intent intent=new Intent(c,SpeechSettingsActivity.class)
          .putExtra(TOKEN,window.token)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK|
              Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_NO_HISTORY|Intent.FLAG_ACTIVITY_NO_ANIMATION);
      try{c.startActivity(intent);}
      catch(RuntimeException denied){unavailable(out,"activity_unavailable");return;}
      if(!window.first.ready.await(4,TimeUnit.SECONDS)||window.label==null){
        unavailable(out,"first_draw_unavailable");return;
      }
      for(int profile=0;profile<KEYS.length;profile++){
        SpeechConfig config=SpeechConfig.preset(profile);
        int[] values=new int[6];
        for(int i=0;i<3;i++){
          if(!unlocked(c)){unavailable(out,"screen_interrupted");return;}
          short[] pcm=VoiceSpellingCheck.read(test,"audit"+(i+1));
          Segments.Part audio=new Segments.Part(pcm,0,pcm.length);
          Frame drawn=new Frame();
          String heading="MédiDicte · "+TITLES[profile]+"\n\nVoix de synthèse · "+(i+1)+" / 3\n\n";
          long start=SystemClock.elapsedRealtimeNanos(),posted;
          try{
            SpeechPipeline.Result decoded=SpeechPipeline.decode(c,e,audio,config,false,null);
            String transcript=PostProcess.apply(decoded.text,config.post);
            if(transcript.isEmpty()){unavailable(out,"empty_transcript");return;}
            posted=SystemClock.elapsedRealtimeNanos();
            window.label.post(()->{
              if(!window.closed.get()&&!window.activity.isFinishing()&&!window.activity.isDestroyed())
                window.label.show(heading+transcript,drawn);
            });
          }finally{audio.erase();}
          if(!drawn.ready.await(2500,TimeUnit.MILLISECONDS)||drawn.timestamp<posted||!unlocked(c)){
            unavailable(out,"draw_interrupted");return;
          }
          values[i]=ms(start,drawn.timestamp);values[i+3]=ms(posted,drawn.timestamp);
        }
        StringBuilder text=new StringBuilder();
        for(int x:values){if(text.length()!=0)text.append(',');text.append(x);}
        results.putString(KEYS[profile],text.toString());
      }
      results.putString("advanced_latency","PASS");
      out.putAll(results);
    }finally{
      window.closed.set(true);
      test.runOnMainSync(()->{
        try{
          Activity a=window.activity;
          if(a!=null&&!a.isFinishing()&&!a.isDestroyed())a.finishAndRemoveTask();
        }finally{app.unregisterActivityLifecycleCallbacks(window);}
      });
      test.waitForIdleSync();
    }
  }
}
