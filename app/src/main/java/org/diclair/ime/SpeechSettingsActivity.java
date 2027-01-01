package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

public final class SpeechSettingsActivity extends Activity {
  private LinearLayout body;
  private ScrollView scroll;
  private TextView current;
  private TextView refusalCount;
  private Button clearRefusals;
  private boolean pack;
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    try{pack=java.util.Arrays.asList(getAssets().list("pharma")).contains("private.tsv");}catch(Exception ignored){}
    scroll=new ScrollView(this);scroll.setBackgroundColor(PAPER);
    scroll.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
        i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
    body=col(this);pad(body,18,16);scroll.addView(body,MATCH_PARENT,WRAP_CONTENT);setContentView(scroll);
    render();
  }
  private void note(String s){body.addView(label(this,s,14,MUTED,false));space(body,8);}
  private void title(String s){space(body,14);body.addView(label(this,s,19,INK,true));space(body,6);}
  private void action(String name,boolean active,Runnable onClick){
    Button b=btn(this,name,active,v->onClick.run());b.setMinHeight(dp(this,48));body.addView(b,MATCH_PARENT,WRAP_CONTENT);space(body,6);
  }
  private void preset(int index){
    SpeechConfig.preset(index).save(this);render();scroll.scrollTo(0,0);
  }
  private void setting(String key,int value){
    getSharedPreferences(SpeechConfig.STORE,0).edit().putInt("profile",-1).putInt(key,value).apply();
    current.setText("Personnalisé");
  }
  private void choose(String title,String key,int value,int[] values,String[] options){
    int selected=0;for(int i=0;i<values.length;i++)if(value==values[i])selected=i;
    int index=selected;
    action(title+"  ·  "+options[index],false,()->new AlertDialog.Builder(this).setTitle(title)
      .setSingleChoiceItems(options,index,(d,n)->{
        int pos=scroll.getScrollY();setting(key,values[n]);d.dismiss();render();scroll.post(()->scroll.scrollTo(0,pos));
      }).setNegativeButton("Annuler",null).show());
  }
  private void flag(String key,int mask,int bit,String name,boolean available){
    Switch control=new Switch(this);
    control.setText(name);control.setSwitchPadding(dp(this,10));control.setTextColor(available?INK:MUTED);
    control.setTextSize(15);control.setMinHeight(dp(this,50));control.setEnabled(available);
    control.setChecked(available&&(mask&bit)!=0);
    control.setOnCheckedChangeListener((v,on)->{
      int now=getSharedPreferences(SpeechConfig.STORE,0).getInt(key,0);
      setting(key,on?now|bit:now&~bit);
    });
    body.addView(control,MATCH_PARENT,WRAP_CONTENT);
  }
  @Override protected void onResume(){
    super.onResume();
    refreshRefusals();
  }
  private void refreshRefusals(){
    if(refusalCount==null||clearRefusals==null)return;
    int n=SpeechFeedback.count(this);
    refusalCount.setText(n==0?"Aucun refus mémorisé.":n==1?"1 refus mémorisé.":n+" refus mémorisés.");
    clearRefusals.setEnabled(n>0);
    clearRefusals.setAlpha(n>0?1f:0.5f);
  }
  private void automaticCorrections(){
    title("Correction de la dictée");
    Switch control=new Switch(this);
    control.setText("Corriger automatiquement");control.setTextSize(15);control.setTextColor(INK);
    control.setSwitchPadding(dp(this,10));control.setMinHeight(dp(this,50));
    control.setChecked(SpeechFeedback.enabled(this));
    control.setOnCheckedChangeListener((v,on)->SpeechFeedback.setEnabled(this,on));
    body.addView(control,MATCH_PARENT,WRAP_CONTENT);
    note("Si la confiance est très élevée, le clavier corrige discrètement. Si elle est élevée, il corrige et affiche un avis. Si elle est faible, il propose la correction sans modifier le texte.");
    note("Dans les deux cas automatiques, « Annuler » rétablit le texte initial. Le clavier ne fera plus ce remplacement automatiquement sur ce téléphone tant que tu gardes ce refus.");
    refusalCount=label(this,"",14,JADE,true);body.addView(refusalCount);space(body,8);
    clearRefusals=btn(this,"Réinitialiser les refus",false,v->
        new AlertDialog.Builder(this).setTitle("Oublier les refus de dictée ?")
          .setMessage("Les corrections annulées pourront de nouveau être appliquées automatiquement. Tes autres apprentissages et réglages seront conservés.")
          .setNegativeButton("Annuler",null)
          .setPositiveButton("Oublier les refus",(dialog,which)->{
            SpeechFeedback.clear(this);refreshRefusals();
          }).show());
    clearRefusals.setMinHeight(dp(this,48));body.addView(clearRefusals,MATCH_PARENT,WRAP_CONTENT);
    refreshRefusals();
  }
  private void render(){
    SpeechConfig s=SpeechConfig.read(this);
    body.removeAllViews();
    LinearLayout nav=row(this);flex(nav,label(this,"Reconnaissance vocale",23,INK,true),WRAP_CONTENT,1);
    nav.addView(btn(this,"Retour",false,v->finish()));body.addView(nav);
    space(body,12);
    current=label(this,s.profile<0?"Personnalisé":SpeechConfig.PROFILES[s.profile],18,JADE,true);body.addView(current);
    note("Tout fonctionne hors ligne. Les changements s’appliquent à la prochaine dictée.");
    action("Comparer sur ma voix",true,()->startActivity(new Intent(this,SpeechTrialActivity.class)));
    action("Observations longues",false,()->startActivity(new Intent(this,ObservationTrialActivity.class)));
    automaticCorrections();
    title("Profils");
    note("Choisir un profil remplace les réglages ci-dessous. Le choix de correction automatique, tes mots, ton apprentissage et les commandes de dictée sont conservés. Le contexte audio reste désactivé tant que tu ne le choisis pas.");
    for(int i=1;i<=3;i++){int index=i;action(SpeechConfig.PROFILES[i],false,()->preset(index));}
    action("Revenir au moteur 0.6.8",false,()->preset(0));
    title("Décodage");
    note("Rapide conserve une hypothèse. Équilibré adapte la recherche à l’incertitude. Précision maximale explore cinq hypothèses et peut ralentir la dictée. Un profil plus coûteux ne garantit pas un meilleur résultat.");
    choose("Recherche","beam",s.beam,new int[]{1,0,3,5},new String[]{"Greedy · 1","Adaptative","Beam 3","Beam 5"});
    choose("Renforcement","strength",s.strength,new int[]{0,1,2,3},new String[]{"Désactivé","Léger","Modéré","Fort"});
    note("Le renforcement agit sur les listes cochées. Une intensité élevée peut dégrader le français courant.");
    for(int i=0;i<SpeechConfig.FLAGS.length;i++){
      int bit=SpeechConfig.FLAGS[i];
      if(bit==SpeechConfig.DRUG)title("Vérifications");
      flag("mask",s.mask,bit,SpeechConfig.NAMES[i],pack||bit!=SpeechConfig.PLUMED&&bit!=SpeechConfig.TERMS);
    }
    note("Les changements sensibles détectés nécessitent un choix à l’écran. Vérifie les noms, doses, négations et côtés avant de valider.");
    title("Contexte entre deux dictées");
    choose("Son conservé","seconds",s.seconds,new int[]{0,2,5,10},new String[]{"Aucun","2 secondes","5 secondes","10 secondes"});
    choose("Expiration","expiry",s.expiry,new int[]{15,45,90},new String[]{"15 secondes","45 secondes","90 secondes"});
    note("Pour un mot isolé dans le même champ. Le son reste en mémoire vive. Le clavier l’efface en quittant le champ, à la fermeture ou au verrouillage. Utilise « Nouveau patient » avant de changer de dossier dans un même champ.");
    title("Après la transcription");
    for(int i=0;i<PostProcess.FLAGS.length;i++)flag("post",s.post,PostProcess.FLAGS[i],PostProcess.LABELS[i],true);
    space(body,10);
    action("Commandes et mise en page",false,()->startActivity(new Intent(this,DictationHelpActivity.class)));
    title("Sources locales");
    note(pack?"Pack privé installé · Plumed, Parakeet Web, UltiMed et données françaises. Les licences du pack sont distinctes de celle du modèle vocal.":"Version standard · le pack Plumed est absent.");
    action("Voir les sources et licences",false,()->{
      StringBuilder t=new StringBuilder("MédiDicte · UltiMed v2.1\n");
      for(String file:new String[]{"NOTICE.txt","pharma/NOTICE.txt","pharma/NOTICE-private.txt","pharma/LICENSE.txt"}){
        try(java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open(file),"UTF-8"))){
          String line;while((line=in.readLine())!=null)t.append(line).append('\n');
        }catch(Exception ignored){}
      }
      new AlertDialog.Builder(this).setTitle("Sources et licences").setMessage(t.toString()).setPositiveButton("Fermer",null).show();
    });
  }
}
