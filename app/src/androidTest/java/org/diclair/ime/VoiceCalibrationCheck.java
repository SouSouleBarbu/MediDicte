package org.diclair.ime;

import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Binder;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.FutureTask;

import static org.diclair.ime.VoiceCalibration.*;

/** Off-screen test using scripted hypotheses. No microphone permission or personal voice data. */
final class VoiceCalibrationCheck {
  private VoiceCalibrationCheck(){}
  private static void require(boolean ok,String name){if(!ok)throw new AssertionError(name);}
  private static TextView find(View v,String label){
    if(v instanceof TextView text&&label.contentEquals(text.getText()))return text;
    if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
      TextView item=find(group.getChildAt(i),label);
      if(item!=null)return item;
    }
    return null;
  }
  private static View panel(VoiceCalibrationActivity a){return a.findViewById(android.R.id.content);}
  private static void tap(VoiceCalibrationActivity a,String label){
    TextView action=find(panel(a),label);
    require(action!=null&&action.isEnabled()&&action.performClick(),label);
  }
  private static VoiceCalibrationActivity create(Instrumentation test)throws Exception{
    Context c=test.getTargetContext();
    Intent intent=new Intent(c,VoiceCalibrationActivity.class);
    ActivityInfo info=c.getPackageManager().getActivityInfo(intent.getComponent(),0);
    require(!info.exported,"Écran de calibration exposé");
    VoiceCalibrationActivity a=(VoiceCalibrationActivity)test.newActivity(VoiceCalibrationActivity.class,
        c,new Binder(),(Application)c.getApplicationContext(),intent,info,"Ma voix",null,null,null);
    a.setTheme(info.getThemeResource());
    test.callActivityOnCreate(a,null);
    return a;
  }
  private static void capture(Instrumentation test,View v,String key){
    android.util.DisplayMetrics metrics=v.getResources().getDisplayMetrics();
    v.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(metrics.heightPixels,View.MeasureSpec.EXACTLY));
    v.layout(0,0,metrics.widthPixels,metrics.heightPixels);
    Bitmap image=Bitmap.createBitmap(v.getWidth(),Math.min(v.getHeight(),Ui.dp(v.getContext(),770)),Bitmap.Config.ARGB_8888);
    image.eraseColor(Ui.PAPER);
    v.draw(new Canvas(image));
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    image.compress(Bitmap.CompressFormat.PNG,100,bytes);
    image.recycle();
    Bundle data=new Bundle();
    data.putString(key,android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP));
    test.sendStatus(1,data);
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    require("org.diclair.ime.verification".equals(c.getPackageName()),"Copie de test requise");
    SharedPreferences p=c.getSharedPreferences(VoiceCalibrationActivity.STORE,Context.MODE_PRIVATE);
    Map<String,?> snapshot=new HashMap<>(p.getAll());
    for(Object value:snapshot.values())require(value instanceof Integer,"Données inhabituelles dans la copie isolée");
    FutureTask<Void> task=new FutureTask<>(()->{
      p.edit().clear().apply();
      VoiceCalibrationActivity screen=create(test);
      try{
        require(find(panel(screen),"Enregistrer")!=null,"Démarrage involontaire");
        require(find(panel(screen),prompt(false,0))!=null,"Première phrase");
        capture(test,panel(screen),"calibrationScreen");
        screen.reviewTranscript(prompt(false,0));
        require(p.getAll().isEmpty(),"Pas de progression avant confirmation");
        tap(screen,"Continuer");
        require(p.getInt("index",-1)==1,"Sauvegarde de la progression");
      }finally{test.callActivityOnDestroy(screen);}
      screen=create(test);
      try{
        require(find(panel(screen),prompt(false,1))!=null,"Reprise de la progression");
        String raw="La toux est grâce.";
        String before=VoiceLearning.adapt(c,raw);
        screen.reviewTranscript(raw);
        String pair=VoiceLearning.candidate(raw,prompt(false,1));
        if(VoiceLearning.enabled(c)&&before.equals(raw)){
          require("grâce → grasse".equals(pair)&&find(panel(screen),pair)!=null,"Paire absente avant confirmation");
          capture(test,panel(screen),"calibrationPair");
          tap(screen,"Passer sans apprendre");
        }else tap(screen,"Continuer");
        require(VoiceLearning.adapt(c,raw).equals(before),"Apprentissage sans confirmation");
      }finally{test.callActivityOnDestroy(screen);}
      p.edit().putInt("index",SIZE).apply();
      screen=create(test);
      try{
        String raw="Aujourd’hui, la toux est grâce.";
        String before=VoiceLearning.adapt(c,raw);
        for(int i=0;i<SIZE;i++){
          screen.reviewTranscript(i==1?raw:prompt(true,i));
          require(p.getInt("index",-1)==SIZE+i+1,"Première prise non comptée");
          require(find(panel(screen),"Confirmer la correction")==null,"Fuite de la cible");
          screen.reviewTranscript("Doublon.");
          require(p.getInt("index",-1)==SIZE+i+1,"Prise comptée deux fois");
          tap(screen,i==SIZE-1?"Voir le bilan":"Phrase suivante");
        }
        require(find(panel(screen),"Mesure terminée")!=null,"Bilan absent");
        require(p.getInt("genCount",-1)==8&&p.getInt("medCount",-1)==8,"Nombre de mesures");
        require(p.getInt("genRaw",-1)==0&&p.getInt("medRaw",-1)==1,"Mauvais nombre d’erreurs");
        require(VoiceLearning.adapt(c,raw).equals(before),"Apprentissage pendant la mesure");
        for(Object value:p.getAll().values())require(value instanceof Integer,"Texte conservé dans la progression");
        out.putInt("calibration_prompts",SIZE*2);
        out.putString("calibration_measurement","PASS");
        out.putString("voice_calibration","PASS");
      }finally{test.callActivityOnDestroy(screen);}
      return null;
    });
    try{test.runOnMainSync(task);task.get();}
    finally{
      SharedPreferences.Editor restore=p.edit().clear();
      for(Map.Entry<String,?> e:snapshot.entrySet())restore.putInt(e.getKey(),(Integer)e.getValue());
      require(restore.commit(),"Restauration du test de calibration");
    }
  }
}
