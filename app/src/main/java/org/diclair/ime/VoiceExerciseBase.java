package org.diclair.ime;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.util.Arrays;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;
import static org.diclair.ime.VoiceCalibration.*;

/** Common opt-in recorder for both offline exercises. */
abstract class VoiceExerciseBase extends Activity {
  abstract String progressStore();
  abstract boolean canRecord();
  abstract void render();
  abstract String processTake(Engine engine,short[] pcm,int n) throws Exception;
  abstract void reviewTranscript(String text);
  static final int REQUEST_MIC=681;
  static final int LIMIT=12;
  LinearLayout body;
  ScrollView scroll;
  SharedPreferences progress;
  Take current;
  TextView status;
  String note="";
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    progress=getSharedPreferences(progressStore(),MODE_PRIVATE);
    Models.ensureBundle(this);
    scroll=new ScrollView(this);
    scroll.setBackgroundColor(PAPER);
    scroll.setFillViewport(true);
    scroll.setOnApplyWindowInsetsListener((v,insets)->{
      v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
          insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
      return insets;
    });
    body=col(this);
    pad(body,18,16);
    scroll.addView(body,MATCH_PARENT,WRAP_CONTENT);
    setContentView(scroll);
    render();
  }

  @Override protected void onDestroy(){
    if(current!=null){current.aborted=true;current=null;}
    super.onDestroy();
  }

  int index(){return progress.getInt("index",0);}

  LinearLayout card(){
    LinearLayout box=col(this);
    pad(box,16,14);
    box.setBackground(bg(this,WHITE,20));
    body.addView(box,MATCH_PARENT,WRAP_CONTENT);
    space(body,12);
    return box;
  }
  Button action(LinearLayout box,String s,boolean strong,View.OnClickListener onClick){
    Button b=btn(this,s,strong,onClick);
    b.setMinHeight(dp(this,50));
    space(box,9);
    box.addView(b,MATCH_PARENT,WRAP_CONTENT);
    return b;
  }
  void explain(LinearLayout box,String text){
    box.addView(label(this,text,14,MUTED,false),MATCH_PARENT,WRAP_CONTENT);
  }
  void capturePanel(LinearLayout phrase){
    status=label(this,current.stop?"Traitement sur le téléphone…":"Ouverture du micro…",15,RED,true);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    phrase.addView(status);
    if(!current.stop){
      Button stop=action(phrase,"Terminer",true,v->{
        if(current!=null){current.stop=true;onStopRequested();render();}
      });
      tint(stop,RED,WHITE);
    }
    action(phrase,"Annuler la prise",false,v->cancelTake("Prise annulée."));
  }

  void startTake(){
    if(current!=null||!canRecord())return;
    if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
      requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MIC);
      return;
    }
    if(!Models.ready(this)){
      note="Le modèle vocal doit être prêt. Vérifie sa préparation sur l’accueil.";
      render();return;
    }
    note="";
    Take t=new Take();
    current=t;
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    render();
    new Thread(t,"MediDicte-exercice").start();
  }
  @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
    super.onRequestPermissionsResult(code,permissions,grants);
    if(code!=REQUEST_MIC)return;
    note=grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED?
        "Micro autorisé. Touche Enregistrer quand tu es prêt.":"Autorise le micro pour lire les phrases à voix haute.";
    render();
  }
  void cancelTake(String reason){
    if(current==null)return;
    current.aborted=true;
    current=null;
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    note=reason;render();
  }

  void onStopRequested(){}
  // Only the explicit comparison exercise can prepare an archive. The calibration
  // recorder and the keyboard never enable this hook.
  java.io.File stageTake(String data,short[] pcm,int n)throws java.io.IOException{return null;}
  void acceptTake(String data,java.io.File pending)throws java.io.IOException{reviewTranscript(data);}
  final class Take implements Runnable {
    volatile boolean stop,aborted;
    java.io.File pending;
    @Override public void run(){
      short[] pcm=new short[Engine.RATE*LIMIT];
      int n=0;
      AudioRecord mic=null;
      boolean transferred=false;
      try{
        if(aborted||stop){complete(null,"Prise trop courte. Réessaie.");return;}
        int minimum=AudioRecord.getMinBufferSize(Engine.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(minimum<=0)throw new IllegalStateException();
        mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,Engine.RATE,
            AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(32768,minimum*2));
        if(aborted)return;
        mic.startRecording();
        if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
        int lastSecond=-1;
        while(!aborted&&!stop&&n<pcm.length){
          int second=n/Engine.RATE;
          if(second!=lastSecond){
            lastSecond=second;
            Models.MAIN.post(()->{
              if(current==this&&!stop)status.setText("●  Micro actif · "+second+" s / "+LIMIT+" s");
            });
          }
          int read=mic.read(pcm,n,Math.min(800,pcm.length-n));
          if(read<=0)throw new IllegalStateException();
          n+=read;
        }
        mic.release();mic=null;
        if(aborted)return;
        if(!Engine.audible(pcm,n)){complete(null,"Aucune voix détectée. Réessaie.");return;}
        Models.MAIN.post(()->{
          if(current==this){stop=true;render();}
        });
        int count=n;
        Models.WORKER.execute(()->{
          try{
            if(!aborted){
              String data=processTake(Models.engine(getApplicationContext()),pcm,count);
              if(!aborted){
                try{pending=stageTake(data,pcm,count);}
                catch(java.io.IOException|SecurityException ex){
                  complete(null,"Enregistrement non sauvegardé. Vérifie le stockage et reprends cette phrase.");return;
                }
                complete(data,null);
              }
            }
          }catch(Exception|LinkageError|OutOfMemoryError error){
            complete(null,"Transcription indisponible. Réessaie.");
          }finally{Arrays.fill(pcm,(short)0);}
        });
        transferred=true;
      }catch(RuntimeException e){
        complete(null,"Micro indisponible. Vérifie l’autorisation puis réessaie.");
      }finally{
        if(mic!=null)mic.release();
        if(!transferred)Arrays.fill(pcm,(short)0);
      }
    }
    void complete(String transcript,String failure){
      Models.MAIN.post(()->{
        if(current!=this||aborted||isDestroyed()||isFinishing()){
          if(pending!=null)pending.delete();
          return;
        }
        current=null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(failure!=null){note=failure;render();}
        else try{acceptTake(transcript,pending);}
        catch(java.io.IOException|SecurityException ex){
          if(pending!=null)pending.delete();
          note="Impossible de sauvegarder cette prise. La phrase reste à faire.";render();
        }
      });
    }
  }
}
