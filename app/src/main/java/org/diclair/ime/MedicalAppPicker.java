package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.provider.Telephony;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Only the explicitly selected package names are saved. Labels live in this dialog. */
final class MedicalAppPicker {
  private MedicalAppPicker() {}

  private static final Pattern MARKS=Pattern.compile("\\p{M}+");
  private static final Pattern BREAKS=Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Z}]+");

  private static String key(String value){
    return MARKS.matcher(Normalizer.normalize(value,Normalizer.Form.NFD))
        .replaceAll("").toLowerCase(Locale.FRENCH).trim();
  }

  private static final class App {
    final String pkg,name,search;
    boolean duplicate;
    App(String pkg,String name){
      this.pkg=pkg;
      this.name=name;
      search=key(name);
    }
  }

  private static List<App> load(Context app,Set<String> initial){
    PackageManager pm=app.getPackageManager();
    String sms=null;
    try{sms=Telephony.Sms.getDefaultSmsPackage(app);}catch(RuntimeException unavailable){}
    Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    List<App> result=new ArrayList<>();
    Set<String> seen=new HashSet<>();
    HashMap<String,App> byName=new HashMap<>();
    for(ResolveInfo info:pm.queryIntentActivities(intent,0)){
      if(Thread.currentThread().isInterrupted())return null;
      ActivityInfo activity=info.activityInfo;
      if(activity==null||!activity.exported||activity.applicationInfo==null)continue;
      int flags=activity.applicationInfo.flags;
      if((flags&ApplicationInfo.FLAG_INSTALLED)==0||(flags&ApplicationInfo.FLAG_SUSPENDED)!=0)continue;
      String pkg=activity.packageName;
      if(pkg==null||pkg.equals(app.getPackageName())||pkg.equals(sms)
          ||NextRoute.BROWSERS.containsKey(pkg)||NextRoute.messaging(pkg)||!seen.add(pkg))continue;
      // Use the launcher's label. A package can expose several launcher activities.
      String name;
      try{
        CharSequence label=info.loadLabel(pm);
        name=label==null?"":BREAKS.matcher(label).replaceAll(" ").trim();
      }catch(RuntimeException disappeared){
        continue;
      }
      App item=new App(pkg,name.isEmpty()?pkg:name);
      App other=byName.put(item.search,item);
      if(other!=null)item.duplicate=other.duplicate=true;
      result.add(item);
    }
    Collator order=Collator.getInstance(Locale.FRENCH);
    result.sort((a,b)->{
      int section=Boolean.compare(initial.contains(b.pkg),initial.contains(a.pkg));
      if(section!=0)return section;
      int names=order.compare(a.name,b.name);
      return names!=0?names:a.pkg.compareTo(b.pkg);
    });
    return result;
  }

  static void show(Activity owner,Runnable onSaved){
    if(owner.isFinishing()||owner.isDestroyed())return;
    // Keep unavailable packages, including work-profile apps and removed defaults.
    Set<String> initial=new HashSet<>(HistoryStore.medicalApps(owner));
    Set<String> selected=new HashSet<>(initial);
    LinearLayout body=col(owner);
    pad(body,20,6);
    body.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    body.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
    EditText search=new EditText(owner);
    search.setSingleLine(true);
    search.setHint("Rechercher une application");
    search.setHintTextColor(MUTED);
    search.setTextColor(INK);
    search.setTextSize(16);
    search.setMinHeight(dp(owner,48));
    search.setSaveEnabled(false);
    search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    search.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    body.addView(search,MATCH_PARENT,WRAP_CONTENT);
    TextView status=label(owner,"Chargement des applications…",14,MUTED,false);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    pad(status,4,8);
    body.addView(status,MATCH_PARENT,WRAP_CONTENT);
    ListView list=new ListView(owner);
    list.setSaveEnabled(false);
    list.setItemsCanFocus(true);
    body.addView(list,new LinearLayout.LayoutParams(MATCH_PARENT,dp(owner,320),1));

    AlertDialog dialog=new AlertDialog.Builder(owner)
        .setTitle("Applications médicales")
        .setView(body)
        .setNegativeButton("Annuler",null)
        .setPositiveButton("Enregistrer",(d,i)->{
          HistoryStore.medicalApps(owner,new HashSet<>(selected));
          onSaved.run();
        }).create();
    dialog.setOwnerActivity(owner);
    if(dialog.getWindow()!=null){
      dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
      dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
          |WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }
    dialog.show();
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
    Context app=owner.getApplicationContext();
    Thread worker=new Thread(()->{
      List<App> apps;
      try{
        apps=load(app,initial);
      }catch(RuntimeException failure){
        apps=null;
      }
      if(Thread.currentThread().isInterrupted())return;
      List<App> loaded=apps;
      owner.runOnUiThread(()->{
        if(owner.isFinishing()||owner.isDestroyed()||!dialog.isShowing())return;
        if(loaded==null||loaded.isEmpty()){
          status.setText(loaded==null?"Impossible de charger les applications.":"Aucune application disponible.");
          return;
        }
        Choices choices=new Choices(loaded,selected,status);
        list.setAdapter(choices);
        choices.filter(search.getText().toString());
        search.addTextChangedListener(new TextWatcher(){
          @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
          @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
          @Override public void afterTextChanged(Editable s){
            choices.filter(s.toString());
            list.setSelection(0);
          }
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
      });
    },"medical-app-labels");
    dialog.setOnDismissListener(d->worker.interrupt());
    worker.start();
  }

  private static final class Choices extends BaseAdapter {
    private final List<App> all,visible=new ArrayList<>();
    private final Set<String> selected;
    private final TextView status;

    Choices(List<App> apps,Set<String> selected,TextView status){
      this.all=apps;
      this.selected=selected;
      this.status=status;
    }
    void filter(String query){
      String term=key(query);
      visible.clear();
      for(App app:all)if(app.search.contains(term))visible.add(app);
      notifyDataSetChanged();
      describe();
    }
    private void describe(){
      int checked=0;
      for(App app:all)if(selected.contains(app.pkg))checked++;
      if(visible.isEmpty())status.setText("Aucun résultat");
      else status.setText("Sélection · "+checked+" sur "+all.size());
    }
    @Override public int getCount(){return visible.size();}
    @Override public App getItem(int position){return visible.get(position);}
    @Override public long getItemId(int position){return position;}
    @Override public View getView(int position,View recycled,ViewGroup parent){
      CheckBox box;
      if(recycled==null){
        Context c=parent.getContext();
        box=new CheckBox(c);
        box.setTextColor(INK);
        box.setTextSize(16);
        box.setButtonTintList(ColorStateList.valueOf(JADE));
        box.setMinHeight(dp(c,52));
        box.setSaveEnabled(false);
        pad(box,8,8);
      }else box=(CheckBox)recycled;
      App item=getItem(position);
      box.setText(item.duplicate?item.name+"\n"+item.pkg:item.name);
      box.setChecked(selected.contains(item.pkg));
      box.setOnClickListener(v->{
        if(box.isChecked())selected.add(item.pkg);
        else selected.remove(item.pkg);
        describe();
      });
      return box;
    }
  }
}
