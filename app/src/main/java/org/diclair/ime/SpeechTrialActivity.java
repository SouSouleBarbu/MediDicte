package org.diclair.ime;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.widget.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

/** Only explicitly selected exercise takes may be archived locally. No vocabulary updates. */
public final class SpeechTrialActivity extends VoiceExerciseBase {
  static final String STORE="speech-comparison-069";
  static final String[] PROMPTS={
    "Le prochain train arrive demain matin.",
    "La patiente décrit une dyspnée à l’effort.",
    "Nous avons réservé une table pour ce soir.",
    "Il ne présente pas de douleur au genou gauche.",
    "Il a laissé le dossier sur le bureau.",
    "Le traitement comporte du bisoprolol.",
    "La pharmacie se trouve à droite du marché.",
    "L’ordonnance mentionne de la venlafaxine.",
    "La voix de mon frère est plus grave.",
    "Le bilan montre un épanchement pleural droit."
  };
  private String[] shown;
  private long stopTime;
  private boolean keep(){
    return progress.getInt("keep",getIntent().getBooleanExtra("archiveTrial",false)?1:0)==1;
  }
  private String session;
  @Override void startTake(){
    if(current!=null||!canRecord())return;
    prepareSession();
    super.startTake();
  }
  void prepareSession(){
    if(keep()){
      session=progress.getString("session",null);
      if(session==null)session=UUID.randomUUID().toString();
      progress.edit().putString("session",session).putInt("keep",1).apply();
    }else session=null;
  }
  @Override File stageTake(String data,short[] pcm,int n)throws IOException{
    if(session==null)return null;
    File root=getExternalFilesDir(null);
    if(root==null)throw new IOException();
    String[] t=data.split("\u001f",-1);
    int i=index();
    if(t.length!=3||i<0||i>=PROMPTS.length)throw new IOException();
    return VoiceTrialArchive.save(new File(root,"VoiceTrials/pending"),session,i+1,PROMPTS[i],t[0],t[1],t[2].equals("1"),pcm,n);
  }
  @Override void acceptTake(String data,File pending)throws IOException{
    if(!canRecord()||keep()!=(pending!=null))throw new IOException();
    if(pending!=null){
      File file=new File(pending.getParentFile().getParentFile(),pending.getName());
      if(file.exists())throw new IOException();
      Files.move(pending.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE);
    }
    reviewTranscript(data);
  }
  @Override String progressStore(){return STORE;}
  @Override boolean canRecord(){return shown==null&&index()<PROMPTS.length;}
  @Override void onStopRequested(){stopTime=SystemClock.elapsedRealtime();}
  @Override String processTake(Engine e,short[] pcm,int n)throws Exception{
    SpeechConfig cfg=SpeechConfig.preset(2);
    Engine.Options a=SpeechPipeline.options(getApplicationContext(),cfg,Collections.emptyMap());
    String[] results=e.transcribeMany(pcm,n,new Engine.Options[]{null,a});
    if(!results[0].equals(a.greedy))throw new IllegalStateException("Parité");
    String text=PostProcess.apply(results[1],cfg.post);
    return results[0]+"\u001f"+text+"\u001f"+(a.review?"1":"0");
  }
  private void plus(SharedPreferences.Editor editor,String key,int x){
    editor.putInt(key,progress.getInt(key,0)+x);
  }
  @Override void reviewTranscript(String data){
    int i=index();
    if(!canRecord()||current!=null)return;
    String[] t=data.split("\u001f",-1);if(t.length!=3)return;
    shown=t;
    String d=i%2==0?"c":"m";
    SharedPreferences.Editor ed=progress.edit().putInt("index",i+1);
    for(int j=0;j<2;j++){
      SpeechScore score=new SpeechScore(PROMPTS[i],t[j]);
      if(j==0){plus(ed,d+"w",score.words);plus(ed,d+"c",score.chars);}
      plus(ed,d+j+"we",score.we);plus(ed,d+j+"ce",score.ce);plus(ed,d+j+"exact",score.we==0?1:0);
    }
    if(keep())plus(ed,"kept",1);
    plus(ed,d+"asked",t[2].equals("1")?1:0);
    if(stopTime>0)plus(ed,d+"ms",(int)(SystemClock.elapsedRealtime()-stopTime));
    stopTime=0;ed.apply();render();
  }
  @Override protected void onPause(){
    if(current!=null)cancelTake("Prise annulée.");
    if(shown!=null){shown=null;render();}
    super.onPause();
  }
  @Override void render(){
    body.removeAllViews();
    LinearLayout nav=row(this);flex(nav,label(this,"Comparer ma voix",22,INK,true),WRAP_CONTENT,1);
    nav.addView(btn(this,"Retour",false,v->finish()));body.addView(nav);space(body,10);
    int i=index()-(shown==null?0:1);
    if(!note.isEmpty())explain(body,note);
    if(i<PROMPTS.length){
      LinearLayout box=card();
      box.addView(label(this,(i%2==0?"Français courant":"Français médical")+"   ·   "+(i+1)+" / "+PROMPTS.length,15,JADE,true));
      space(box,14);box.addView(label(this,PROMPTS[i],22,INK,true));space(box,10);
      if(shown!=null){
        if(keep())box.addView(label(this,"✓ Prise sauvegardée sur ce téléphone",15,JADE,true));
        for(int j=0;j<2;j++){
          explain(box,j==0?"Référence 0.6.8":"Équilibré");
          box.addView(label(this,shown[j].isEmpty()?"∅":shown[j],17,INK,true));space(box,6);
        }
        if(shown[2].equals("1"))explain(box,"Hypothèse sensible · l’original compte dans le score.");
        action(box,index()==PROMPTS.length?"Voir le bilan":"Phrase suivante",true,v->{shown=null;render();});
      }else if(current!=null)capturePanel(box);
      else{
        explain(box,"Micro coupé. Lis la phrase telle quelle après avoir touché Enregistrer, puis touche Terminer.");
        CheckBox save=new CheckBox(this);
        save.setText("Conserver mes prises pour les prochains tests");
        save.setTextColor(INK);save.setTextSize(15);save.setChecked(keep());
        save.setOnCheckedChangeListener((b,on)->{progress.edit().putInt("keep",on?1:0).apply();render();});
        box.addView(save,MATCH_PARENT,WRAP_CONTENT);
        if(keep())explain(box,"Audio et deux transcriptions conservés sur ce téléphone pour cet exercice uniquement. Copie USB possible. Aucun envoi en ligne.");
        action(box,"Enregistrer",true,v->{stopTime=0;startTake();});
      }
      explain(body,"Chaque moteur reçoit le même son. La première prise audible terminée compte. Aucun apprentissage pendant la comparaison.");
    }else{
      explain(body,"Comparaison terminée · 10 prises. Un taux d’erreur plus faible indique un meilleur résultat.");
    }
    if(current==null&&shown==null&&index()>0){
      int saved=progress.getInt("kept",0);
      if(saved>0)body.addView(label(this,"Audio conservé sur ce téléphone · "+saved+" / "+index(),15,JADE,true));
      for(String d:new String[]{"c","m"}){
        if(progress.getInt(d+"w",0)==0)continue;
        LinearLayout box=card();box.addView(label(this,d.equals("c")?"Courant":"Médical",17,JADE,true));
        for(int j=0;j<2;j++){
          String wer=VoiceCalibration.percent(progress.getInt(d+j+"we",0),progress.getInt(d+"w",0));
          String cer=VoiceCalibration.percent(progress.getInt(d+j+"ce",0),progress.getInt(d+"c",0));
          explain(box,(j==0?"0.6.8":"Équilibré")+" · mots "+wer+" · caractères "+cer);
        }
      }
      action(body,"Effacer ce bilan et recommencer",false,v->new AlertDialog.Builder(this).setTitle("Effacer les scores de cette comparaison ?")
          .setMessage("Les prises déjà sauvegardées resteront disponibles. Tu pourras commencer une nouvelle série.").setNegativeButton("Annuler",null).setPositiveButton("Effacer",(a,b)->{progress.edit().clear().apply();note="";render();}).show());
    }
    scroll.scrollTo(0,0);
  }
  // Aggregate counters only, restricted to an explicit diagnostic dump of this activity.
  @Override public void dump(String prefix,java.io.FileDescriptor fd,java.io.PrintWriter writer,String[] args){
    if(progress!=null){
      StringBuilder line=new StringBuilder("MEDIDICTE_TRIAL_069 ").append(index());
      for(String d:new String[]{"c","m"})for(String k:new String[]{"w","c","0we","0ce","1we","1ce","0exact","1exact","asked","ms"})
        line.append(' ').append(progress.getInt(d+k,0));
      writer.println(line);
    }
  }
}
