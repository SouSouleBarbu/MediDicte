package org.diclair.ime;

import android.app.Instrumentation;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.io.ByteArrayOutputStream;

/** Private test package only. Feeds ClipData directly and never registers a system listener. */
final class ClipPanelCheck {
  private final Instrumentation test;
  private KeyboardCheck k;
  private int gridHeight;
  private static final String ONE="Bonjour, je te rappelle demain.";
  private static final String TWO="mL · texte fictif\n  Ligne 2.";
  private static final String THREE="Rendez-vous de contrôle";
  ClipPanelCheck(Instrumentation t){test=t;}
  private void ui(Runnable r)throws Exception{
    AtomicReference<Throwable> failed=new AtomicReference<>();
    test.runOnMainSync(()->{try{r.run();}catch(Throwable e){failed.set(e);}});
    if(failed.get()!=null)throw new Exception(failed.get());
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    new ClipPanelCheck(test).check(out);
  }
  private static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
  private static View find(View v,String needle){
    if(v.getVisibility()!=View.VISIBLE)return null;
    if(v instanceof TextView t&&needle.equals(t.getText().toString()))return v;
    if(needle.equals(v.getContentDescription()))return v;
    if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
      View f=find(g.getChildAt(i),needle);if(f!=null)return f;
    }
    return null;
  }
  private void waitFor(String name)throws Exception{
    long end=SystemClock.elapsedRealtime()+8000;
    while(SystemClock.elapsedRealtime()<end){
      AtomicBoolean found=new AtomicBoolean();
      ui(()->found.set(find(k.clips,name)!=null));
      if(found.get())return;
      SystemClock.sleep(30);
    }
    throw new AssertionError("Panneau non prêt pour "+name);
  }
  private void tap(String name)throws Exception{
    waitFor(name);
    ui(()->require(find(k.clips,name).performClick(),"Action du panneau"));
  }
  private void layout(){
    k.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    k.root.layout(0,0,1080,k.root.getMeasuredHeight());
  }
  private void capture(){
    layout();
    require(k.root.getHeight()==gridHeight,"Hauteur du presse-papiers");
    Bitmap bmp=Bitmap.createBitmap(k.root.getWidth(),gridHeight,Bitmap.Config.ARGB_8888);
    k.root.draw(new Canvas(bmp));
    ByteArrayOutputStream png=new ByteArrayOutputStream();
    bmp.compress(Bitmap.CompressFormat.PNG,100,png);bmp.recycle();
    Bundle status=new Bundle();
    status.putString("clip_panel",android.util.Base64.encodeToString(png.toByteArray(),android.util.Base64.NO_WRAP));
    test.sendStatus(1,status);
  }
  private void add(String text){k.clipHistory.accept(ClipData.newPlainText("Essai",text));}
  private void check(Bundle out)throws Exception{
    SharedPreferences prefs=test.getTargetContext().getSharedPreferences("azerty",0);
    prefs.edit().remove(ClipHistory.ENABLED).remove("clipLastEvent").commit();
    try{
      ui(()->{
        k=new KeyboardCheck(test.getTargetContext());k.toBoard();k.onWindowShown();layout();
        gridHeight=k.root.getHeight();
        add("Inactif");k.openHistory();
      });
      tap("Activer l’historique");
      waitFor("Aucune copie enregistrée");
      ui(()->{
        k.closeHistory();
        ClipData hidden=ClipData.newPlainText("Secret","Secret");
        PersistableBundle flag=new PersistableBundle();
        flag.putBoolean("android.content.extra.IS_SENSITIVE",true);
        hidden.getDescription().setExtras(flag);k.clipHistory.accept(hidden);
        k.info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
        add("Mot de passe");k.openHistory();require(!k.clips.showing(),"Accès privé");
        k.info.inputType=1;k.info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        add("Éditeur privé");k.info.imeOptions=0;
        add(ONE);add(TWO);add(THREE);
        k.openHistory();
      });
      waitFor("Coller "+TWO);
      ui(()->{
        require(find(k.clips,"Coller Secret")==null&&find(k.clips,"Coller Mot de passe")==null&&
            find(k.clips,"Coller Éditeur privé")==null,"Texte privé conservé");
        capture();
      });
      tap("Coller "+TWO);
      ui(()->{
        require(TWO.contentEquals(k.editor.getEditable())&&k.pastedInField&&!k.clips.showing(),"Collage exact");
        k.openHistory();
      });
      tap("Supprimer cette copie");tap("Annuler");
      tap("Supprimer cette copie");tap("Supprimer");waitFor("Coller "+ONE);
      ui(()->require(find(k.clips,"Coller "+THREE)==null,"Suppression unitaire"));
      tap("Vider");tap("Supprimer");waitFor("Aucune copie enregistrée");
      ui(()->{
        k.onWindowHidden();
        require(!k.clips.showing()&&find(k.clips,"Coller "+ONE)==null,"Panneau fermé");
      });
      out.putString("clipboard_panel","PASS");
      out.putString("clipboard_private","PASS");
    }finally{
      prefs.edit().remove(ClipHistory.ENABLED).remove("clipLastEvent").commit();
      if(k!=null)ui(()->{k.closeHistory();k.clipHistory.stop();});
    }
  }
}
