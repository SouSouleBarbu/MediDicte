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

/** Voluntary, offline read-aloud exercises. No microphone or transcription is started on entry. */
public final class VoiceCalibrationActivity extends VoiceExerciseBase {
  static final String STORE="voice-calibration-v1";
  private Review review;
  @Override String progressStore(){return STORE;}
  @Override boolean canRecord(){return review==null&&index()<SIZE*2;}
  @Override String processTake(Engine e,short[] samples,int n) throws Exception{return e.transcribe(samples,n);}
  private static final class Review {
    final int index;
    final String raw,personal,pair;
    Review(int index,String raw,String personal,String pair){
      this.index=index;this.raw=raw;this.personal=personal;this.pair=pair;
    }
  }

  @Override protected void onPause(){
    if(current!=null)cancelTake("Prise interrompue. Recommence quand tu es prêt.");
    if(review!=null){
      boolean scored=review.index>=SIZE;
      review=null;
      note=scored?"La mesure est comptée.":"Essai non confirmé. Tu peux reprendre la phrase.";
      render();
    }
    super.onPause();
  }

  @Override void render(){
    body.removeAllViews();
    LinearLayout header=row(this);
    addLogo(header,true);space(header,10);
    flex(header,label(this,"Ma voix",24,INK,true),WRAP_CONTENT,1);
    Button back=btn(this,"Retour",false,v->finish());
    header.addView(back,WRAP_CONTENT,dp(this,48));
    body.addView(header,MATCH_PARENT,WRAP_CONTENT);
    space(body,14);

    int pos=review!=null?review.index:index();
    boolean exercise=pos<SIZE,done=pos>=2*SIZE;
    boolean enabled=VoiceLearning.enabled(this);
    if(!note.isEmpty()){
      TextView feedback=label(this,note,14,INK,true);
      feedback.setBackground(bg(this,PALE,14));pad(feedback,12,10);
      feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
      body.addView(feedback,MATCH_PARENT,WRAP_CONTENT);
      space(body,12);
    }
    if(!done){
      int seq=pos%SIZE;
      LinearLayout top=row(this);
      String stage=exercise?"1 · Entraînement":"2 · Mesure";
      flex(top,label(this,stage,18,JADE,true),WRAP_CONTENT,1);
      top.addView(label(this,(seq+1)+" / "+SIZE,15,INK,true));
      body.addView(top,MATCH_PARENT,WRAP_CONTENT);
      ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
      bar.setProgressTintList(ColorStateList.valueOf(JADE));
      bar.setProgressBackgroundTintList(ColorStateList.valueOf(PALE));
      bar.setMax(SIZE);
      bar.setProgress(Math.max(0,index()-(exercise?0:SIZE)));
      full(body,bar,18);
      space(body,6);
      if(!enabled){
        explain(body,"Apprentissage désactivé. Active-le dans Commandes de dictée pour personnaliser le texte.");
        space(body,10);
      }
      LinearLayout phrase=card();
      TextView domain=label(this,medical(seq)?"Français médical":"Français courant",14,JADE,true);
      domain.setBackground(bg(this,PALE,11));pad(domain,10,5);
      phrase.addView(domain,WRAP_CONTENT,WRAP_CONTENT);
      space(phrase,12);
      String expected=prompt(!exercise,seq);
      phrase.addView(label(this,expected,22,INK,true),MATCH_PARENT,WRAP_CONTENT);
      space(phrase,14);
      if(review!=null)reviewPanel(phrase,exercise,expected,enabled);
      else if(current!=null)capturePanel(phrase);
      else {
        status=label(this,"Micro coupé · "+LIMIT+" s maximum",14,MUTED,true);
        phrase.addView(status);
        action(phrase,"Enregistrer",true,v->startTake());
        if(exercise){
          space(phrase,10);
          explain(phrase,"Lis la phrase telle quelle à ton rythme, puis touche Terminer. Une correction est apprise uniquement si tu la confirmes.");
        }else{
          space(phrase,10);
          explain(phrase,"Lis une fois la phrase. La première prise audible compte, même en cas d’erreur. Cette série ne sert jamais à apprendre.");
        }
      }
      if(current==null&&review==null&&exercise){
        explain(body,"Deux séries de "+SIZE+" phrases fictives, moitié courantes et moitié médicales. La mesure compare la même prise avant et après correction personnelle.");
        action(body,"Mesurer directement",false,v->skipPractice());
        space(body,14);
      }
    }else{
      body.addView(label(this,"Mesure terminée",22,JADE,true));
      space(body,12);
    }
    if(current==null){
      if(index()>SIZE){
        summary(false);summary(true);
        explain(body,"Les deux scores portent sur la même transcription. Le taux d’erreur compte les mots remplacés, oubliés ou ajoutés, divisé par le nombre de mots à lire. Plus il est bas, mieux c’est. Les accents comptent, la casse et la ponctuation courante sont ignorées.");
        space(body,12);
      }
      explain(body,"Tout reste sur ce téléphone. Aucun fichier audio. Seuls les compteurs et les corrections confirmées sont conservés. La personnalisation agit sur le texte après reconnaissance.");
      if(index()>0||review!=null){
        action(body,"Effacer la progression",false,v->resetProgress());
      }
    }
    scroll.scrollTo(0,0);
  }

  private void reviewPanel(LinearLayout phrase,boolean exercise,String expected,boolean enabled){
    Review r=review;
    explain(phrase,"Transcription brute");
    phrase.addView(label(this,r.raw.isEmpty()?"Aucun mot reconnu":r.raw,16,INK,false));
    space(phrase,10);
    explain(phrase,"Avec personnalisation");
    phrase.addView(label(this,r.personal.isEmpty()?"Aucun mot reconnu":r.personal,16,JADE,true));
    space(phrase,12);
    if(exercise){
      if(!r.pair.isEmpty()&&enabled){
        phrase.addView(label(this,r.pair,20,INK,true));
        space(phrase,6);
        explain(phrase,"Confirme seulement si tu as lu la phrase affichée sans erreur. Cette correction pourra revenir dans le même contexte.");
        action(phrase,"Confirmer la correction",true,v->advance(r,true));
        action(phrase,"Passer sans apprendre",false,v->advance(r,false));
      }else{
        String verdict=new Score(expected,r.raw,r.personal).personalErrors==0
            ?"Phrase reconnue.":"Aucune correction automatique proposée.";
        explain(phrase,verdict);
        action(phrase,"Continuer",true,v->advance(r,false));
      }
      action(phrase,"Refaire la prise",false,v->{
        if(review==r){review=null;note="";render();}
      });
    }else{
      explain(phrase,"Prise comptée. Aucune correction apprise.");
      action(phrase,index()==SIZE*2?"Voir le bilan":"Phrase suivante",true,v->advance(r,false));
    }
  }

  private void summary(boolean medical){
    String key=medical?"med":"gen";
    int count=progress.getInt(key+"Count",0);
    if(count==0)return;
    int words=progress.getInt(key+"Words",0);
    LinearLayout box=card();
    box.addView(label(this,medical?"Français médical":"Français courant",17,INK,true));
    space(box,8);
    LinearLayout head=row(this);
    flex(head,label(this,"",13,MUTED,true),WRAP_CONTENT,1.3f);
    flex(head,label(this,"Brut",13,MUTED,true),WRAP_CONTENT,1);
    flex(head,label(this,"Adapté",13,MUTED,true),WRAP_CONTENT,1);
    box.addView(head);
    int before=progress.getInt(key+"Raw",0),after=progress.getInt(key+"Personal",0);
    metric(box,"Erreurs",percent(before,words),percent(after,words));
    metric(box,"Phrases exactes",progress.getInt(key+"RawExact",0)+"/"+count,
        progress.getInt(key+"PersonalExact",0)+"/"+count);
  }
  private void metric(LinearLayout box,String title,String before,String after){
    LinearLayout line=row(this);
    pad(line,0,6);
    flex(line,label(this,title,14,MUTED,false),WRAP_CONTENT,1.3f);
    flex(line,label(this,before,15,INK,true),WRAP_CONTENT,1);
    flex(line,label(this,after,15,JADE,true),WRAP_CONTENT,1);
    box.addView(line);
  }

  private void resetProgress(){
    new AlertDialog.Builder(this).setTitle("Effacer la progression ?")
        .setMessage("Les compteurs et les scores de Ma voix seront remis à zéro. Les corrections déjà apprises restent disponibles. Pour les effacer, ouvre Commandes de dictée.")
        .setPositiveButton("Effacer",(d,i)->{
          progress.edit().clear().apply();
          review=null;note="";render();
        }).setNegativeButton("Annuler",null).show();
  }
  private void skipPractice(){
    new AlertDialog.Builder(this).setTitle("Passer à la mesure ?")
        .setMessage("La mesure utilise "+SIZE+" autres phrases. Pour refaire les exercices ensuite, tu devras effacer la progression.")
        .setPositiveButton("Mesurer",(d,i)->{
          progress.edit().putInt("index",SIZE).apply();note="";render();
        }).setNegativeButton("Annuler",null).show();
  }

  private void advance(Review r,boolean train){
    if(review!=r)return;
    note="";
    if(r.index<SIZE){
      if(train&&!r.pair.isEmpty()&&VoiceLearning.enabled(this)){
        boolean learned=VoiceLearning.confirm(this,r.raw,prompt(false,r.index));
        note=learned?"Correction confirmée.":"Correction non enregistrée.";
      }
      progress.edit().putInt("index",r.index+1).apply();
    }
    review=null;render();
  }

  // This method runs only after inference. The expected prompt never enters the decoder
  // or the adaptation step. A measured utterance cannot reach the confirmation path.
  void reviewTranscript(String raw){
    int step=index();
    if(step>=SIZE*2||review!=null||current!=null)return;
    String adapted=VoiceLearning.adapt(this,raw);
    boolean train=step<SIZE;
    String expected=prompt(!train,step%SIZE);
    Score score=new Score(expected,raw,adapted);
    String pair=train&&score.personalErrors>0?VoiceLearning.candidate(raw,expected):"";
    review=new Review(step,raw,adapted,pair);
    if(!train){
      String key=medical(step%SIZE)?"med":"gen";
      SharedPreferences.Editor edit=progress.edit().putInt("index",step+1);
      add(edit,key+"Count",1);add(edit,key+"Words",score.words);
      add(edit,key+"Raw",score.rawErrors);add(edit,key+"Personal",score.personalErrors);
      add(edit,key+"RawExact",score.rawErrors==0?1:0);
      add(edit,key+"PersonalExact",score.personalErrors==0?1:0);
      edit.apply();
    }
    note="";render();
  }

  private void add(SharedPreferences.Editor editor,String key,int amount){
    editor.putInt(key,progress.getInt(key,0)+amount);
  }

}
