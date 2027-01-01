package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.FutureTask;
import java.io.ByteArrayOutputStream;

/** Render the two app screens off-screen. Neither launches a task nor activates the IME. */
final class GuideScreenCheck {
  private GuideScreenCheck(){}
  private static TextView find(View view,String text){
    if(view instanceof TextView t&&text.contentEquals(t.getText()))return t;
    if(view instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
      TextView found=find(g.getChildAt(i),text);
      if(found!=null)return found;
    }
    return null;
  }
  private static Activity create(Instrumentation test,Class<? extends Activity> type)throws Exception{
    Context c=test.getTargetContext();
    Intent intent=new Intent(c,type);
    ActivityInfo info=c.getPackageManager().getActivityInfo(intent.getComponent(),0);
    Activity a=test.newActivity(type,c,new Binder(),(Application)c.getApplicationContext(),intent,info,"MédiDicte",null,null,null);
    a.setTheme(info.getThemeResource());
    test.callActivityOnCreate(a,null);
    return a;
  }
  private static void layout(View group){
    android.util.DisplayMetrics metrics=group.getResources().getDisplayMetrics();
    group.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(metrics.heightPixels,View.MeasureSpec.EXACTLY));
    group.layout(0,0,metrics.widthPixels,metrics.heightPixels);
  }
  private static void image(Instrumentation test,View v,String key){
    layout(v);
    Bitmap bitmap=Bitmap.createBitmap(v.getWidth(),Math.min(v.getHeight(),Ui.dp(v.getContext(),720)),Bitmap.Config.ARGB_8888);
    bitmap.eraseColor(Ui.PAPER);v.draw(new Canvas(bitmap));
    ByteArrayOutputStream data=new ByteArrayOutputStream();
    bitmap.compress(Bitmap.CompressFormat.PNG,100,data);bitmap.recycle();
    Bundle item=new Bundle();
    item.putString(key,android.util.Base64.encodeToString(data.toByteArray(),android.util.Base64.NO_WRAP));
    test.sendStatus(1,item);
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))throw new AssertionError("Copie de test requise");
    FutureTask<Void> task=new FutureTask<>(()->{
      Activity home=create(test,SetupActivity.class);
      try{
        View root=home.findViewById(android.R.id.content);
        layout(root);
        TextView link=find(root,"Commandes de dictée");
        if(link==null||!link.hasOnClickListeners()||link.getBottom()>root.getHeight()/2)throw new AssertionError("Accès à l’aide");
        out.putString("guide_home","PASS");
      }finally{test.callActivityOnDestroy(home);}
      Activity help=create(test,DictationHelpActivity.class);
      try{
        View root=help.findViewById(android.R.id.content);
        layout(root);
        for(VoiceGuide.Entry entry:VoiceGuide.ENTRIES){
          TextView phrase=find(root,"« "+entry.phrase+" »");
          TextView example=find(root,entry.example+"\n→ "+entry.result);
          if(phrase==null||example==null||example.getVisibility()!=View.GONE||
              !((View)phrase.getParent()).performClick()||example.getVisibility()!=View.VISIBLE)
            throw new AssertionError("Exemple "+entry.action);
          if(entry==VoiceGuide.ENTRIES.get(1))image(test,root,"guideScreen");
          ((View)phrase.getParent()).performClick();
        }
        for(String label:new String[]{"Correction vocale à la volée","Ponctuation","Fréquences","Mesures"})
          if(find(root,label)==null)throw new AssertionError(label);
        out.putString("guide_screen","PASS");
      }finally{test.callActivityOnDestroy(help);}
      return null;
    });
    test.runOnMainSync(task);task.get();
  }
}
