package org.diclair.ime;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

/** Opt-in test, just the empty demonstration field of the foreground signed app.
 * No keys pressed, voice actions, settings changes, text logging or clipboard access. */
final class LiveOpeningCheck {
  private static final String APP="org.diclair.ime";
  private static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
  private static boolean ours(AccessibilityNodeInfo n){return n!=null&&APP.contentEquals(n.getPackageName()==null?"":n.getPackageName());}
  private static AccessibilityNodeInfo find(AccessibilityNodeInfo n,String kind){
    if(!ours(n)||!n.isVisibleToUser())return null;
    if("input".equals(kind)&&"android.widget.EditText".equals(String.valueOf(n.getClassName()))
        &&("Essaie une phrase fictive…".equals(String.valueOf(n.getHintText()))
           ||"Essaie une phrase fictive…".equals(String.valueOf(n.getText())))
        &&(n.getText()==null||n.getText().length()==0||n.isShowingHintText()||"Essaie une phrase fictive…".equals(String.valueOf(n.getText()))))return n;
    if("page".equals(kind)&&n.isScrollable()&&"android.widget.ScrollView".equals(String.valueOf(n.getClassName())))return n;
    if("grid".equals(kind)&&"Clavier français AZERTY, glissement et dictée".equals(String.valueOf(n.getContentDescription())))return n;
    if("speech".equals(kind)&&("Micro coupé".equals(String.valueOf(n.getText()))||"Nouvelle dictée".equals(String.valueOf(n.getText()))))return n;
    for(int i=0;i<n.getChildCount();i++){
      AccessibilityNodeInfo child=find(n.getChild(i),kind);if(child!=null)return child;
    }
    return null;
  }
  private static AccessibilityNodeInfo demo(UiAutomation ui){
    for(int attempt=0;attempt<14;attempt++){
      AccessibilityNodeInfo root=ui.getRootInActiveWindow();
      require(ours(root),"MédiDicte doit être au premier plan");
      AccessibilityNodeInfo sample=find(root,"input");
      if(sample!=null)return sample;
      AccessibilityNodeInfo scroll=find(root,"page");
      require(scroll!=null&&scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD),"champ démo indisponible");
      SystemClock.sleep(430);
    }
    throw new AssertionError("champ démo");
  }
  private static int panel(UiAutomation ui){
    for(AccessibilityWindowInfo w:ui.getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD){
      AccessibilityNodeInfo root=w.getRoot();
      if(!ours(root))continue;
      if(find(root,"grid")!=null)return 1;
      if(find(root,"speech")!=null)return 2;
      return 3;
    }
    return 0;
  }
  static void run(Instrumentation test,Bundle out){
    require("org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()),"package");
    UiAutomation ui=test.getUiAutomation();
    AccessibilityServiceInfo settings=ui.getServiceInfo();
    settings.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
    ui.setServiceInfo(settings);
    SystemClock.sleep(500);
    for(int i=0;i<5;i++){
      AccessibilityNodeInfo sample=demo(ui);
      require(sample.performAction(AccessibilityNodeInfo.ACTION_CLICK),"appui sur le champ");
      SystemClock.sleep(670);
      int current=panel(ui);
      for(int wait=0;current!=1&&current!=2&&wait<12;wait++){SystemClock.sleep(160);current=panel(ui);}
      out.putInt("panel"+i,current);
      require(current==1,"grille AZERTY non trouvée");
      require(ours(ui.getRootInActiveWindow()),"fenêtre différente");
      require(ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK),"fermeture clavier");
      SystemClock.sleep(600);
      require(panel(ui)==0,"clavier toujours affiché");
      out.putInt("open_close",i+1);
    }
    out.putString("demo_azerty","PASS");
  }
}
