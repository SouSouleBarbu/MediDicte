package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.FutureTask;

/** Off-screen controls using only scripted text on the isolated APK. */
final class AdvancedUiCheck {
  private static void require(boolean ok,String message){
    if(!ok)throw new AssertionError(message);
  }
  private static <A extends Activity>A create(Instrumentation test,Class<A> type)throws Exception{
    Context c=test.getTargetContext();
    Intent intent=new Intent(c,type);
    ActivityInfo info=c.getPackageManager().getActivityInfo(intent.getComponent(),0);
    require(!info.exported,"Écran avancé exposé");
    A a=type.cast(test.newActivity(type,c,new Binder(),(Application)c.getApplicationContext(),
        intent,info,"Reconnaissance vocale",null,null,null));
    a.setTheme(info.getThemeResource());
    test.callActivityOnCreate(a,null);
    return a;
  }
  private static <T extends TextView>T find(View root,String label,Class<T> type){
    if(type.isInstance(root)&&label.contentEquals(type.cast(root).getText()))return type.cast(root);
    if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
      T child=find(group.getChildAt(i),label,type);
      if(child!=null)return child;
    }
    return null;
  }
  private static View panel(Activity a){return a.findViewById(android.R.id.content);}
  private static void click(Activity screen,String label){
    require(!"Enregistrer".equals(label),"Interdiction de démarrer le micro");
    Button b=find(panel(screen),label,Button.class);
    require(b!=null&&b.isEnabled()&&b.performClick(),label);
  }
  private static void capture(Instrumentation test,Activity a,String key){
    View v=panel(a);
    android.util.DisplayMetrics m=v.getResources().getDisplayMetrics();
    v.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(m.heightPixels,View.MeasureSpec.EXACTLY));
    v.layout(0,0,m.widthPixels,m.heightPixels);
    Bitmap image=Bitmap.createBitmap(v.getWidth(),Math.min(v.getHeight(),Ui.dp(a,780)),Bitmap.Config.ARGB_8888);
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    try{
      image.eraseColor(Ui.PAPER);
      v.draw(new Canvas(image));
      require(image.compress(Bitmap.CompressFormat.PNG,100,bytes),"Capture");
    }finally{image.recycle();}
    Bundle b=new Bundle();
    b.putString(key,android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP));
    test.sendStatus(1,b);
  }
  private static int toggles(SpeechSettingsActivity a,String[] names,int[] bits,boolean post){
    int checked=0;
    for(int i=0;i<names.length;i++){
      Switch sw=find(panel(a),names[i],Switch.class);
      require(sw!=null,names[i]);
      if(!sw.isEnabled()){
        require(!post&&(bits[i]==SpeechConfig.PLUMED||bits[i]==SpeechConfig.TERMS),"Interrupteur bloqué");
        continue;
      }
      SpeechConfig previous=SpeechConfig.read(a);
      boolean before=sw.isChecked();
      sw.performClick();
      SpeechConfig next=SpeechConfig.read(a);
      int targetMask=post?previous.mask:previous.mask^bits[i];
      int targetPost=post?previous.post^bits[i]:previous.post;
      require(sw.isChecked()!=before&&next.profile<0&&next.mask==targetMask&&next.post==targetPost&&
          next.beam==previous.beam&&next.strength==previous.strength&&next.seconds==previous.seconds&&
          next.expiry==previous.expiry,"Options indépendantes · "+names[i]);
      sw.performClick();
      SpeechConfig restored=SpeechConfig.read(a);
      require(restored.mask==previous.mask&&restored.post==previous.post,"Retour · "+names[i]);
      checked++;
    }
    return checked;
  }
  private static void settings(Instrumentation test,Bundle out)throws Exception{
    SpeechSettingsActivity a=create(test,SpeechSettingsActivity.class);
    try{
      require(SpeechConfig.read(a).nativeOnly(),"Moteur historique par défaut");
      Switch control=find(panel(a),"Corriger automatiquement",Switch.class);
      require(control!=null&&control.isChecked()&&SpeechFeedback.enabled(a),"Option par défaut");
      control.performClick();
      require(!SpeechFeedback.enabled(a)&&SpeechConfig.read(a).nativeOnly(),"Désactivation indépendante");
      for(int i=1;i<=3;i++){
        click(a,SpeechConfig.PROFILES[i]);
        SpeechConfig now=SpeechConfig.read(a),expected=SpeechConfig.preset(i);
        require(now.profile==i&&now.beam==expected.beam&&now.strength==expected.strength&&
            now.post==expected.post&&now.mask==expected.mask&&now.expiry==expected.expiry&&now.seconds==0,
            "Profil · "+i);
        if(i==2)capture(test,a,"advancedScreen");
      }
      int flags=toggles(a,SpeechConfig.NAMES,SpeechConfig.FLAGS,false)
          +toggles(a,PostProcess.LABELS,PostProcess.FLAGS,true);
      require(flags>=20,"Options non testées");
      out.putInt("advanced_toggles",flags);
      click(a,"Revenir au moteur 0.6.8");
      require(SpeechConfig.read(a).nativeOnly()&&SpeechConfig.read(a).profile==0,"Retour au moteur initial");
      require(!SpeechFeedback.enabled(a),"Persistance du choix");
      find(panel(a),"Corriger automatiquement",Switch.class).performClick();
      require(SpeechFeedback.enabled(a),"Réactivation de la correction");
      out.putString("auto_settings","PASS");
      out.putString("advanced_profiles","PASS");
    }finally{test.callActivityOnDestroy(a);}
  }
  private static void trial(Instrumentation test,Bundle out,SharedPreferences p)throws Exception{
    SpeechTrialActivity a=create(test,SpeechTrialActivity.class);
    try{
      String[] prompts=SpeechTrialActivity.PROMPTS;
      require(a.current==null&&a.canRecord()&&find(panel(a),"Enregistrer",Button.class)!=null,"Micro au repos");
      CheckBox keep=find(panel(a),"Conserver mes prises pour les prochains tests",CheckBox.class);
      require(keep!=null&&!keep.isChecked()&&a.stageTake("vide",new short[2],2)==null,"Aucune archive par défaut");
      keep.performClick();
      a.prepareSession();
      String data0=prompts[0]+"\u001f"+prompts[0]+"\u001f0";
      short[] synthetic=new short[16000];
      for(int j=0;j<synthetic.length;j++)synthetic[j]=(short)(2500*Math.sin(j*0.06));
      java.io.File tmp=a.stageTake(data0,synthetic,synthetic.length);
      require(tmp!=null&&tmp.isFile()&&a.index()==0,"Prise en attente");
      java.io.File stored=new java.io.File(tmp.getParentFile().getParentFile(),tmp.getName());
      require(!stored.exists(),"Non publiée");
      a.acceptTake(data0,tmp);
      require(!tmp.exists()&&stored.isFile()&&p.getInt("kept",0)==1&&a.index()==1,"Prise archivée");
      try(java.util.zip.ZipFile z=new java.util.zip.ZipFile(stored)){
        require(z.getEntry("take.wav").getSize()==32044&&z.getEntry("take.json").getSize()>100,"Fichiers audio et texte");
      }
      out.putString("trial_archive","PASS");
      click(a,"Phrase suivante");
      p.edit().clear().apply();a.prepareSession();a.render();
      capture(test,a,"trialScreen");
      a.reviewTranscript("incomplet");
      require(p.getAll().isEmpty(),"Saisie incomplète");
      for(int i=0;i<prompts.length;i++){
        String expected=prompts[i];
        require(find(panel(a),expected,TextView.class)!=null&&a.current==null,"Phrase attendue");
        String raw=i==0?expected.replace("train","pain"):expected;
        String data=raw+'\u001f'+expected+'\u001f'+(i==1?"1":"0");
        a.reviewTranscript(data);
        require(p.getInt("index",-1)==i+1&&!a.canRecord()&&a.current==null,"Aucune prise réelle");
        a.reviewTranscript(data);
        require(p.getInt("index",-1)==i+1,"Double validation");
        click(a,i==prompts.length-1?"Voir le bilan":"Phrase suivante");
      }
      require(!a.canRecord()&&a.current==null&&p.getInt("c0we",-1)==1&&p.getInt("c1we",-1)==0&&
          p.getInt("c0ce",0)>0&&p.getInt("c1ce",-1)==0&&p.getInt("masked",0)==1&&
          p.getInt("m0exact",-1)==5&&p.getInt("m1exact",-1)==5,"Bilan des mots et caractères");
      for(Object v:p.getAll().values())require(v instanceof Integer,"Texte stocké dans les scores");
      out.putInt("trial_prompts",prompts.length);
      out.putString("trial_ui","PASS");
    }finally{test.callActivityOnDestroy(a);}
  }
  private static void restore(SharedPreferences p,Map<String,?> snapshot){
    SharedPreferences.Editor edit=p.edit().clear();
    for(Map.Entry<String,?> e:snapshot.entrySet()){
      if(e.getValue() instanceof Boolean b)edit.putBoolean(e.getKey(),b);
      else edit.putInt(e.getKey(),(Integer)e.getValue());
    }
    require(edit.commit()&&p.getAll().equals(snapshot),"Restauration des scores et options");
  }
  private static void checkLongArchive(Context c,Bundle out)throws Exception{
    StringBuilder data=new StringBuilder();
    try(java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(c.getAssets().open("observations.json"),"UTF-8"))){
      String s;while((s=in.readLine())!=null)data.append(s);
    }
    org.json.JSONArray series=new org.json.JSONArray(data.toString());
    require(series.length()==8,"Nombre d’observations");
    String session=UUID.randomUUID().toString();
    java.io.File folder=new java.io.File(c.getCacheDir(),"long-check-"+session);
    for(int i=0;i<8;i++){
      ObservationTrialActivity.Reading r=new ObservationTrialActivity.Reading(series.getJSONObject(i));
      require((i<6?"medical":"courant").equals(r.domain)&&r.prompt.trim().split("\\s+").length>=90,"Observation courte");
      int n=i==0?16000*120:16000;
      short[] synthetic=new short[n];
      for(int j=0;j<n;j++)synthetic[j]=(short)(j*31);
      String reason=i==0?"limit":i==7?"interrupted":"finished";
      java.io.File f=ObservationArchive.save(folder,session,i+1,1,r.title,r.domain,r.prompt,synthetic,n,reason);
      try(java.util.zip.ZipFile z=new java.util.zip.ZipFile(f)){
        byte[] raw=TrialReplay.read(z.getInputStream(z.getEntry("take.wav")),44+2*n);
        require(raw.length==44+2*n,"Longueur du signal");
        java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        require(b.getInt(24)==16000&&b.getInt(40)==2*n,"En-tête WAV");
        for(int j=0;j<n;j++)if(b.getShort(44+j*2)!=synthetic[j])throw new AssertionError("Signal différent");
        org.json.JSONObject meta=new org.json.JSONObject(new String(TrialReplay.read(z.getInputStream(z.getEntry("take.json")),12000),"UTF-8"));
        require(meta.getString("prompt").equals(r.prompt)&&meta.getBoolean("complete")==reason.equals("finished")&&meta.getInt("index")==i+1,"Métadonnées");
      }
    }
    out.putString("observation_archive","PASS");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    require("org.diclair.ime.verification".equals(c.getPackageName()),"Copie de test requise");
    SharedPreferences prefs=c.getSharedPreferences(SpeechConfig.STORE,0);
    SharedPreferences scores=c.getSharedPreferences(SpeechTrialActivity.STORE,0);
    Map<String,?> oldPrefs=new HashMap<>(prefs.getAll()),oldScores=new HashMap<>(scores.getAll());
    for(Map.Entry<String,?> entry:oldPrefs.entrySet())require(entry.getValue() instanceof Integer||
        (entry.getKey().equals("automaticSpeechCorrections")&&entry.getValue() instanceof Boolean),"Paramètre inattendu");
    for(Object value:oldScores.values())require(value instanceof Integer,"Score inattendu");
    FutureTask<Void> task=new FutureTask<>(()->{
      prefs.edit().clear().apply();
      scores.edit().clear().apply();
      settings(test,out);
      trial(test,out,scores);
      ObservationTrialActivity screen=create(test,ObservationTrialActivity.class);
      try{
        require(find(panel(screen),"Enregistrer",Button.class)!=null,"Enregistreur inactif");
        require(find(panel(screen),"Textes",Button.class)!=null,"Liste des textes");
        require(find(panel(screen),"Terminer",Button.class)==null,"Micro déjà actif");
        capture(test,screen,"observationScreen");
        out.putString("observation_ui","PASS");
      }finally{test.callActivityOnDestroy(screen);}
      return null;
    });
    try{test.runOnMainSync(task);task.get();}
    finally{
      try{restore(prefs,oldPrefs);}finally{restore(scores,oldScores);}
    }
    checkLongArchive(c,out);
    out.putString("advanced_ui","PASS");
  }
}
