package org.diclair.ime;

import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.inputmethod.EditorInfo;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Listener owned by the IME service. Opening the panel never samples the clipboard. */
final class ClipHistory implements ClipboardManager.OnPrimaryClipChangedListener,
    SharedPreferences.OnSharedPreferenceChangeListener {
  static final String ENABLED="clipHistory";
  private static final String LAST="clipLastEvent";
  private static final ExecutorService IO=Executors.newSingleThreadExecutor();
  private final DictationService service;
  private final SharedPreferences prefs;
  private final ClipStore db;
  private ClipboardManager clipboard;
  private boolean listening,stopped;
  private long last;
  Runnable changed;
  boolean captureFailed;

  ClipHistory(DictationService context){
    service=context;
    prefs=context.getSharedPreferences("azerty",0);
    db=new ClipStore(context.getApplicationContext());
    last=prefs.getLong(LAST,0);
  }
  boolean enabled(){return prefs.getBoolean(ENABLED,false);}
  void enable(){prefs.edit().putBoolean(ENABLED,true).apply();}
  void start(){
    clipboard=service.getSystemService(ClipboardManager.class);
    prefs.registerOnSharedPreferenceChangeListener(this);
    subscribe();
  }
  void stop(){
    stopped=true;
    changed=null;
    prefs.unregisterOnSharedPreferenceChangeListener(this);
    subscribe();
    IO.execute(db::close);
  }
  private void subscribe(){
    boolean want=!stopped&&enabled();
    if(clipboard==null||want==listening)return;
    if(want)clipboard.addPrimaryClipChangedListener(this);
    else clipboard.removePrimaryClipChangedListener(this);
    listening=want;
  }
  @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){
    if(ENABLED.equals(key)){subscribe();notifyPanel();}
  }
  private void notifyPanel(){if(!stopped&&changed!=null)changed.run();}

  private boolean safeField(){
    // A focused editor can remain active while the keyboard itself is hidden.
    EditorInfo field=service.getCurrentInputEditorInfo();
    return field==null||(!EditorMode.detect(field).sensitive()
        &&(field.inputType==0||!EditorRules.protectedField(field.inputType))
        &&(field.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0);
  }
  static boolean sensitive(ClipDescription d){
    if(d==null)return true;
    PersistableBundle extras=d.getExtras();
    // Android 13 ClipDescription.EXTRA_IS_SENSITIVE, including the compat flag on 10–12.
    return extras!=null&&extras.getBoolean("android.content.extra.IS_SENSITIVE",false);
  }
  @Override public void onPrimaryClipChanged(){
    if(!listening||stopped||!enabled()||!service.deviceReady()||!safeField())return;
    try{
      ComponentName ime=ComponentName.unflattenFromString(Objects.toString(
          Settings.Secure.getString(service.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD),""));
      if(ime==null||!ime.getPackageName().equals(service.getPackageName()))return;
      ClipDescription info=clipboard.getPrimaryClipDescription();
      if(sensitive(info)||(info.getTimestamp()>0&&info.getTimestamp()==last))return;
      accept(clipboard.getPrimaryClip());
    }catch(RuntimeException ignored){
      captureFailed=true;notifyPanel();
    }
  }
  // Also used with synthetic clips during instrumentation. No URI resolution or persistence of spans.
  void accept(ClipData clip){
    if(stopped||!enabled()||clip==null||!service.deviceReady()||!safeField())return;
    ClipDescription description=clip.getDescription();
    if(sensitive(description))return;
    long stamp=description.getTimestamp();
    if(stamp>0&&stamp==last)return;
    ArrayList<String> items=new ArrayList<>();
    for(int i=0;i<clip.getItemCount();i++){
      ClipData.Item item=clip.getItemAt(i);
      if(item.getUri()!=null||item.getIntent()!=null)continue;
      CharSequence text=item.getText();
      if(text!=null&&text.length()>0&&!text.toString().trim().isEmpty())items.add(text.toString());
    }
    if(items.isEmpty())return;
    // A second OS callback can be triggered by text classification, even after manual deletion.
    if(stamp>0){last=stamp;prefs.edit().putLong(LAST,stamp).apply();}
    submit(()->{
      for(int i=items.size()-1;i>=0;i--)db.add(items.get(i));
      return true;
    },ok->{captureFailed=!ok;notifyPanel();},false);
  }

  private <T> void submit(Callable<T> work,Consumer<T> reply,T fallback){
    if(stopped)return;
    IO.execute(()->{
      T result;
      try{result=work.call();}catch(Exception failure){result=fallback;}
      T value=result;
      Models.MAIN.post(()->{if(!stopped)reply.accept(value);});
    });
  }
  void page(int offset,int limit,Consumer<List<ClipStore.Item>> result){
    submit(()->db.list(offset,limit),result,null);
  }
  void remove(long id,Consumer<Boolean> result){
    submit(()->{db.remove(id);return true;},result,false);
  }
  void clear(Consumer<Boolean> result){
    submit(()->{db.clear();return true;},result,false);
  }
}
