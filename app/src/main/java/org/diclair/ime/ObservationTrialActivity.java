package org.diclair.ime;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.ObservationArchive.*;
import static org.diclair.ime.Ui.*;

/** Explicit, foreground-only long readings. No microphone on entry or permission grant. */
public final class ObservationTrialActivity extends Activity {
  static final String STORE="observation-series-1";
  private static final int MIC=711;
  private static final Handler MAIN=new Handler(Looper.getMainLooper());
  // One pending take can survive a rotation or a storage error without retaining the Activity.
  private static WeakReference<ObservationTrialActivity> visible=new WeakReference<>(null);
  private static Take active;
  private SharedPreferences prefs;
  private final List<Reading> texts=new ArrayList<>();
  private LinearLayout title,body,controls;
  private ScrollView scroll;
  private TextView status;
  private String note="";
  private int index;

  static final class Reading {
    final String title,domain,prompt;
    Reading(JSONObject obj)throws JSONException{
      title=obj.getString("title");
      domain=obj.getString("domain");
      JSONArray a=obj.getJSONArray("paragraphs");
      if(a.length()!=3||(!domain.equals("courant")&&!domain.equals("medical")))throw new JSONException("Texte invalide");
      prompt=a.getString(0)+"\n\n"+a.getString(1)+"\n\n"+a.getString(2);
    }
  }

  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    prefs=getSharedPreferences(STORE,MODE_PRIVATE);
    try(BufferedReader in=new BufferedReader(new InputStreamReader(getAssets().open("observations.json"),StandardCharsets.UTF_8))){
      StringBuilder json=new StringBuilder();String line;
      while((line=in.readLine())!=null)json.append(line);
      JSONArray data=new JSONArray(json.toString());
      if(data.length()!=8)throw new JSONException("Série incomplète");
      for(int i=0;i<data.length();i++)texts.add(new Reading(data.getJSONObject(i)));
    }catch(IOException|JSONException e){
      texts.clear();note="Impossible de charger les textes de lecture.";
    }
    index=prefs.getInt("position",0);
    if(index<0||index>=texts.size())index=0;
    LinearLayout root=col(this),inside=col(this);
    root.setBackgroundColor(PAPER);
    root.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
          i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
      return i;
    });
    pad(inside,15,10);root.addView(inside,MATCH_PARENT,MATCH_PARENT);
    title=row(this);inside.addView(title,MATCH_PARENT,WRAP_CONTENT);space(inside,8);
    scroll=new ScrollView(this);scroll.setBackground(bg(this,WHITE,18));scroll.setVerticalScrollBarEnabled(true);
    body=col(this);pad(body,16,14);scroll.addView(body,MATCH_PARENT,WRAP_CONTENT);
    inside.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
    controls=col(this);inside.addView(controls,MATCH_PARENT,WRAP_CONTENT);
    setContentView(root);
    render();
  }

  @Override protected void onResume(){
    super.onResume();visible=new WeakReference<>(this);render();
  }
  @Override protected void onPause(){
    if(visible.get()==this){
      visible.clear();
      if(active!=null)active.end("interrupted");
    }
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    super.onPause();
  }
  private boolean done(int i){return prefs.getBoolean("done"+i,false);}
  private int next(){
    for(int k=1;k<=texts.size();k++){
      int j=(index+k)%texts.size();
      if(!done(j))return j;
    }
    return -1;
  }
  private void select(int i){
    if(active!=null||i<0||i>=texts.size())return;
    index=i;prefs.edit().putInt("position",i).apply();note="";render();
    scroll.post(()->scroll.scrollTo(0,0));
  }
  private void choose(){
    if(active!=null)return;
    String[] entries=new String[texts.size()];
    for(int i=0;i<entries.length;i++)
      entries[i]=(done(i)?"✓ ":"")+(i+1)+". "+texts.get(i).title+" · "+prefs.getInt("tries"+i,0);
    new AlertDialog.Builder(this).setTitle("Textes et nombre de prises")
        .setItems(entries,(d,i)->select(i)).setNegativeButton("Retour",null).show();
  }
  private void render(){
    title.removeAllViews();controls.removeAllViews();body.removeAllViews();
    int total=0;
    for(int i=0;i<texts.size();i++)if(done(i))total++;
    flex(title,label(this,"Lectures · "+total+" / "+texts.size(),19,INK,true),WRAP_CONTENT,1);
    Take t=active;
    if(t==null){
      if(!texts.isEmpty())title.addView(btn(this,"Textes",false,v->choose()));
      space(title,6);title.addView(btn(this,"Retour",false,v->finish()));
    }
    if(texts.isEmpty()){body.addView(label(this,note,16,RED,true));return;}
    if(t!=null)index=t.index;
    Reading r=texts.get(index);
    body.addView(label(this,(r.domain.equals("medical")?"Observation fictive":"Français courant")+
        "   ·   "+(index+1)+" / "+texts.size(),14,JADE,true));
    space(body,5);body.addView(label(this,r.title,21,INK,true));
    space(body,10);
    TextView text=label(this,r.prompt,19,INK,false);text.setLineSpacing(dp(this,3),1.08f);
    body.addView(text,MATCH_PARENT,WRAP_CONTENT);
    space(controls,9);
    status=label(this,"",14,INK,true);controls.addView(status,MATCH_PARENT,WRAP_CONTENT);
    space(controls,8);LinearLayout buttons=row(this);controls.addView(buttons,MATCH_PARENT,WRAP_CONTENT);
    if(t==null){
      getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      String msg=note;
      if(msg.isEmpty()&&done(index))msg="✓ Lecture terminée. Une reprise conserve les prises précédentes.";
      if(msg.isEmpty())msg="Lis les trois paragraphes sans le titre. Durée maximale de 2 min. Le téléphone conserve le son et le texte en clair, y compris les prises interrompues. Annuler efface la prise en cours.";
      status.setText(msg);
      if(done(index)){
        int j=next();
        flex(buttons,btn(this,j<0?"Bilan":"Suivant",true,v->{if(j<0)choose();else select(j);}),50,1);
        space(buttons,8);
      }
      flex(buttons,btn(this,done(index)?"Réenregistrer":"Enregistrer",!done(index),v->start()),50,1.3f);
    }else if(t.failed){
      getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      status.setTextColor(RED);
      status.setText("Sauvegarde impossible. La prise reste en mémoire tant que l’application est ouverte. Libère de l’espace et réessaie.");
      flex(buttons,btn(this,"Réessayer",true,v->{
        if(active!=t||!t.failed)return;
        t.failed=false;render();new Thread(t::store,"Observation-écriture").start();
      }),50,1);
      space(buttons,8);
      flex(buttons,btn(this,"Abandonner",false,v->new AlertDialog.Builder(this)
          .setTitle("Abandonner la prise non sauvegardée ?").setNegativeButton("Retour",null)
          .setPositiveButton("Abandonner",(d,w)->{if(active==t&&t.failed)t.finish("Prise abandonnée.");}).show()),50,1);
    }else if(t.reason!=null){
      status.setText(t.reason.equals("cancel")?"Annulation…":"Sauvegarde sur le téléphone…");
    }else{
      status.setTextColor(RED);status.setText("Ouverture du micro…");
      Button stop=btn(this,"Terminer",true,v->{t.end("finished");render();});
      tint(stop,RED,WHITE);flex(buttons,stop,50,1);
      space(buttons,8);flex(buttons,btn(this,"Annuler",false,v->{t.end("cancel");render();}),50,1);
    }
  }
  private void start(){
    if(active!=null||visible.get()!=this||texts.isEmpty())return;
    if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
      requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);return;
    }
    if(getExternalFilesDir(null)==null){note="Stockage indisponible. Réessaie avant de lire.";render();return;}
    String session=prefs.getString("session",null);
    if(session==null){session=UUID.randomUUID().toString();prefs.edit().putString("session",session).apply();}
    Take t=new Take(getApplicationContext(),session,index,prefs.getInt("tries"+index,0)+1,texts.get(index));
    active=t;note="";
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    render();scroll.scrollTo(0,0);
    new Thread(t,"Observation-micro").start();
  }
  @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
    super.onRequestPermissionsResult(code,permissions,grants);
    if(code!=MIC)return;
    note=grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED?
        "Micro autorisé. Touche Enregistrer pour commencer. L’audio sera conservé sur le téléphone.":
        "Autorise le micro pour faire cet exercice.";
    render();
  }
  private static final class Take implements Runnable {
    final Context app;
    final String session;
    final int index,attempt;
    final Reading reading;
    final short[] pcm=new short[RATE*LIMIT];
    volatile String reason;
    int n;
    boolean failed;
    Take(Context app,String session,int index,int attempt,Reading reading){
      this.app=app;this.session=session;this.index=index;this.attempt=attempt;this.reading=reading;
    }
    synchronized void end(String why){if(reason==null)reason=why;}
    @Override public void run(){
      AudioRecord mic=null;
      try{
        int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException();
        mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,
            AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(32768,2*min));
        if(reason==null)mic.startRecording();
        int last=-1;
        while(reason==null&&n<pcm.length){
          if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
          int seconds=n/RATE;
          if(seconds!=last){
            last=seconds;
            MAIN.post(()->{
              ObservationTrialActivity a=visible.get();
              if(a!=null&&active==this&&reason==null)
                a.status.setText("●  Micro actif   ·   "+seconds+" / "+LIMIT+" s");
            });
          }
          int k=mic.read(pcm,n,Math.min(800,pcm.length-n));
          if(k<=0)throw new IllegalStateException();
          n+=k;
        }
        end("limit");
      }catch(RuntimeException e){end("interrupted");}
      finally{if(mic!=null)mic.release();}
      if("cancel".equals(reason)){finish("Prise annulée.");return;}
      if(!Engine.audible(pcm,n)){
        finish(reason.equals("interrupted")?"Micro interrompu. Réessaie.":"Aucune voix détectée. Réessaie.");return;
      }
      MAIN.post(()->{ObservationTrialActivity a=visible.get();if(a!=null&&active==this)a.render();});
      store();
    }
    void store(){
      try{
        File ext=app.getExternalFilesDir(null);
        if(ext==null)throw new IOException();
        ObservationArchive.save(new File(ext,"ObservationTrials"),session,index+1,attempt,
            reading.title,reading.domain,reading.prompt,pcm,n,reason);
      }catch(IOException|RuntimeException e){
        MAIN.post(()->{failed=true;ObservationTrialActivity a=visible.get();if(a!=null&&active==this)a.render();});
        return;
      }
      SharedPreferences.Editor edit=app.getSharedPreferences(STORE,MODE_PRIVATE).edit().putInt("tries"+index,attempt);
      if(reason.equals("finished"))edit.putBoolean("done"+index,true);
      edit.apply();
      String msg=reason.equals("finished")?"✓ Prise "+attempt+" sauvegardée sur ce téléphone.":
          (reason.equals("limit")?"Limite de 2 min atteinte. ":"Lecture interrompue. ")+"Extrait conservé. Reprends le texte.";
      finish(msg);
    }
    void finish(String message){
      Arrays.fill(pcm,(short)0);
      MAIN.post(()->{
        if(active!=this)return;
        active=null;
        ObservationTrialActivity a=visible.get();
        if(a!=null){a.note=message;a.render();}
      });
    }
  }
}
