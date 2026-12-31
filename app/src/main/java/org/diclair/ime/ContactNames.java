package org.diclair.ime;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.CancellationSignal;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** One replaceable, memory-only snapshot of StructuredName rows. No identity or account data. */
final class ContactNames {
  private ContactNames(){}
  private static final String OPT="contacts";
  private static final String[] COLUMNS={StructuredName.GIVEN_NAME,StructuredName.FAMILY_NAME,
      StructuredName.DISPLAY_NAME};
  private static final ExecutorService IO=Executors.newSingleThreadExecutor();
  private static volatile Context app;
  private static volatile boolean active,loading;
  private static volatile long revision;
  private static volatile Snapshot snapshot=new Snapshot(new Builder());
  private static CancellationSignal pending;
  private static boolean observed;

  static final class Snapshot {
    final List<String> names;
    final Set<String> first;
    Snapshot(Builder b){
      names=Collections.unmodifiableList(new ArrayList<>(b.all.values()));
      first=Collections.unmodifiableSet(new LinkedHashSet<>(b.given.values()));
    }
  }
  private static SharedPreferences prefs(Context c){return c.getSharedPreferences("azerty",0);}
  private static boolean allowed(Context c){
    return c!=null&&prefs(c).getBoolean(OPT,false)
        &&c.checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED;
  }
  private static void main(Runnable task){
    if(Looper.myLooper()==Looper.getMainLooper())task.run();
    else Models.MAIN.post(task);
  }
  static boolean enabled(Context c){
    boolean result=allowed(c);
    if(!result&&active)main(()->{if(active&&!allowed(app))disable();});
    return result;
  }
  static long revision(){return revision;}
  static boolean loading(){return loading;}
  static List<String> current(Context c){
    return enabled(c)&&active?snapshot.names:Collections.emptyList();
  }
  static Set<String> given(Context c){
    return enabled(c)&&active?snapshot.first:Collections.emptySet();
  }

  private static final SharedPreferences.OnSharedPreferenceChangeListener PREFS=(p,key)->{
    if((key==null||OPT.equals(key))&&app!=null)refresh(app);
  };
  private static final Runnable LOAD=ContactNames::load;
  private static final ContentObserver WATCH=new ContentObserver(Models.MAIN){
    @Override public void onChange(boolean self){
      if(!active)return;
      if(!allowed(app)){disable();return;}
      schedule(250);
    }
  };
  static void start(Context context){
    Context c=context.getApplicationContext();
    main(()->{
      if(app!=null)shutdown();
      app=c;
      prefs(c).registerOnSharedPreferenceChangeListener(PREFS);
      refresh(c);
    });
  }
  static void stop(){main(ContactNames::shutdown);}
  private static void shutdown(){
    if(app!=null)prefs(app).unregisterOnSharedPreferenceChangeListener(PREFS);
    disable();app=null;
  }
  private static void cancel(){
    Models.MAIN.removeCallbacks(LOAD);
    if(pending!=null){pending.cancel();pending=null;}
  }
  private static void disable(){
    active=false;
    cancel();
    if(observed&&app!=null){
      try{app.getContentResolver().unregisterContentObserver(WATCH);}
      catch(RuntimeException ignored){}
    }
    observed=false;loading=false;
    snapshot=new Snapshot(new Builder());
    NameSuggestions.clear();
    revision++;
  }
  static void refresh(Context context){
    Context c=context.getApplicationContext();
    main(()->{
      if(app!=c)return; // A stopped keyboard must not rehydrate a private index.
      if(!allowed(c)){disable();return;}
      if(!active){active=true;revision++;}
      if(!observed){
        try{
          c.getContentResolver().registerContentObserver(ContactsContract.Data.CONTENT_URI,true,WATCH);
          observed=true;
        }catch(SecurityException denied){disable();return;}
        catch(RuntimeException unavailable){/* A later refresh will retry registration. */}
      }
      schedule(0);
    });
  }
  private static void schedule(long delay){
    cancel();
    loading=true;
    Models.MAIN.postDelayed(LOAD,delay);
  }
  private static void load(){
    Context c=app;
    if(!active||!allowed(c)){disable();return;}
    CancellationSignal signal=new CancellationSignal();
    pending=signal;
    IO.execute(()->{
      Snapshot result=null;
      try{
        signal.throwIfCanceled();
        if(allowed(c)){
          try(Cursor rows=c.getContentResolver().query(ContactsContract.Data.CONTENT_URI,COLUMNS,
              ContactsContract.Data.MIMETYPE+"=?",new String[]{StructuredName.CONTENT_ITEM_TYPE},
              null,signal)){
            if(rows!=null)result=read(rows,signal);
          }
          signal.throwIfCanceled();
          if(result!=null&&allowed(c))NameSuggestions.prepare(result.names,result.first);
        }
      }catch(RuntimeException unavailable){result=null;}
      Snapshot ready=result;
      Models.MAIN.post(()->{
        if(signal!=pending||signal.isCanceled()||c!=app||!active){
          if(!active)NameSuggestions.clear();
          return;
        }
        pending=null;
        if(!allowed(c)){disable();return;}
        if(ready==null)NameSuggestions.clear();
        snapshot=ready!=null?ready:new Snapshot(new Builder());
        loading=false;revision++;
      });
    });
  }

  private static final Pattern SPACES=Pattern.compile("[\\p{Zs}\\t]+");
  private static final Pattern VALID=Pattern.compile("\\p{L}[\\p{L}\\p{M}]*(?:[ '’‐‑-]\\p{L}[\\p{L}\\p{M}]*)*");
  private static final Pattern PARTS=Pattern.compile("[ '’‐‑-]");
  private static final Set<String> PARTICLES=new HashSet<>(Arrays.asList(
      "de","des","du","van","von","der","den","del","da","das","do","dos","di","zu","zur"));
  private static String key(String s){
    return s.replace('’','\'').replace('‑','-').replace('‐','-').toLowerCase(Locale.FRANCE);
  }
  private static String clean(String raw){
    if(raw==null||raw.length()>128||raw.indexOf('\n')>=0||raw.indexOf('\r')>=0)return "";
    String s=SPACES.matcher(Normalizer.normalize(raw,Normalizer.Form.NFC)).replaceAll(" ").trim();
    return VALID.matcher(s).matches()?proper(s):"";
  }

  /** Preserve deliberate inner capitals (McKenzie, LeGoff), even in a hyphenated name. */
  static String proper(String text){
    if(text==null||text.isEmpty())return "";
    String s=SPACES.matcher(Normalizer.normalize(text,Normalizer.Form.NFC)).replaceAll(" ").trim();
    StringBuilder result=new StringBuilder();
    String previous="";
    int start=0;
    for(int i=0;i<=s.length();i++){
      if(i!=s.length()&&" '’‐‑-".indexOf(s.charAt(i))<0)continue;
      if(i>start){
        String part=s.substring(start,i);
        String lower=part.toLowerCase(Locale.FRANCE);
        boolean particle=(s.length()>part.length()&&PARTICLES.contains(lower))
            ||(("la".equals(lower)||"le".equals(lower))&&"de".equals(previous))
            ||("d".equals(part)&&i<s.length()&&"'’".indexOf(s.charAt(i))>=0);
        if(particle)result.append(lower);
        else{
          if(part.equals(part.toUpperCase(Locale.FRANCE)))part=lower;
          int first=part.codePointAt(0);
          result.appendCodePoint(Character.toTitleCase(first));
          int rest=Character.charCount(first);
          if(lower.startsWith("mc")&&part.length()>3&&part.equals(lower)){
            int third=part.codePointAt(2);
            result.append('c').appendCodePoint(Character.toTitleCase(third));
            rest=2+Character.charCount(third);
          }
          result.append(part,rest,part.length());
        }
        previous=lower;
      }
      if(i<s.length())result.append(s.charAt(i));
      start=i+1;
    }
    return result.toString();
  }

  private static final class Builder {
    final LinkedHashMap<String,String> all=new LinkedHashMap<>(),given=new LinkedHashMap<>();
    void put(String s,boolean first){
      if(s.isEmpty()||s.codePointCount(0,s.length())<2)return;
      String k=key(s);
      all.putIfAbsent(k,s);
      if(first)given.putIfAbsent(k,s);
    }
    void parts(String name,boolean first){
      if(name.isEmpty())return;
      put(name,first);
      for(String part:PARTS.split(name)){
        String k=key(part);
        if(!PARTICLES.contains(k)&&!k.equals("la")&&!k.equals("le"))put(part,first);
      }
    }
    void add(String givenName,String surname,String display){
      String g=clean(givenName),f=clean(surname);
      parts(g,true);
      parts(f,false);
      if(!g.isEmpty()&&!f.isEmpty()&&!key(g).equals(key(f)))put(g+" "+f,false);
      // Only a missing structured name allows a display fallback. Never guess a first name.
      if((givenName==null||givenName.trim().isEmpty())&&(surname==null||surname.trim().isEmpty()))
        parts(clean(display),false);
    }
  }

  /** MatrixCursor in the isolated check. The caller owns and closes the cursor. */
  static Snapshot read(Cursor rows,CancellationSignal signal){
    Builder b=new Builder();
    while(rows.moveToNext()){
      signal.throwIfCanceled();
      String g=rows.getString(0),f=rows.getString(1);
      b.add(g,f,(g==null||g.trim().isEmpty())&&(f==null||f.trim().isEmpty())?rows.getString(2):null);
    }
    signal.throwIfCanceled();
    return new Snapshot(b);
  }
}
