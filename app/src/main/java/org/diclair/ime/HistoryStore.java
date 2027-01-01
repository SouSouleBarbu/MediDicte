package org.diclair.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Private, per-device counts, independent of the typing journal and its export. */
final class HistoryStore {
  private HistoryStore(){}
  private static final ExecutorService IO=Executors.newSingleThreadExecutor();
  private static final AtomicBoolean importing=new AtomicBoolean();
  private static final AtomicInteger generation=new AtomicInteger();
  // Changing the next-word order must not cancel an in-flight profile load or dictation.
  private static final AtomicInteger nextGeneration=new AtomicInteger();
  private static volatile HistoryProfile active=HistoryProfile.empty();
  private static boolean prepared;
  static boolean busy(){return importing.get();}
  static HistoryProfile current(){return active;}
  static int epoch(){return generation.get();}
  static final class State{
    final int messages,size;final boolean enabled;
    State(int m,int n,boolean on){messages=m;size=n;enabled=on;}
  }
  private static SharedPreferences prefs(Context c){return c.getSharedPreferences("history-import-v1",0);}
  private static String key(int source){return source==0?"gmail":source==1?"whatsapp":"sms";}
  private static AtomicFile file(Context c,int source){
    return new AtomicFile(new File(c.getNoBackupFilesDir(),"style-"+key(source)+"-1.bin"));
  }
  static State state(Context c,int source){
    SharedPreferences p=prefs(c);String k=key(source);
    int n=p.getInt(k+"Size",0);
    return new State(p.getInt(k+"Messages",0),n,n>0&&p.getBoolean(k,false));
  }
  static synchronized void prepare(Context c){
    if(prepared)return;
    prepared=true;
    reload(c.getApplicationContext());
  }
  private static HistoryProfile read(Context c,int source){
    if(!state(c,source).enabled)return HistoryProfile.empty();
    try(InputStream in=file(c,source).openRead()){return HistoryProfile.read(in);}
    catch(IOException|RuntimeException e){return HistoryProfile.empty();}
  }
  private static synchronized void reload(Context app){
    int ticket=generation.incrementAndGet();
    active=HistoryProfile.empty();
    if(!state(app,0).enabled&&!state(app,1).enabled&&!state(app,2).enabled)return;
    IO.execute(()->{
      if(generation.get()!=ticket)return;
      try{PharmaLexicon.medicines(app);}catch(RuntimeException|OutOfMemoryError e){return;}
      HistoryProfile p=HistoryProfile.combine(HistoryProfile.combine(read(app,0),read(app,1)),read(app,2));
      synchronized(HistoryStore.class){
        if(generation.get()==ticket)active=p;
      }
    });
  }
  static NextMode mode(Context c){
    SharedPreferences p=prefs(c);
    String saved=p.getString("nextMode",null);
    // Keep an existing preference unchanged until a mode is explicitly selected.
    if(saved==null)return p.getBoolean("nextFirst",false)?NextMode.PRIORITY:NextMode.PRUDENT;
    if(NextMode.ADAPTIVE.name().equals(saved))return NextMode.ADAPTIVE;
    if(NextMode.PRIORITY.name().equals(saved))return NextMode.PRIORITY;
    return NextMode.PRUDENT;
  }
  static Set<String> medicalApps(Context c){
    // SharedPreferences can return its backing set. Neither the picker nor the
    // prediction worker may mutate it.
    return Collections.unmodifiableSet(prefs(c).getStringSet("medicalApps",NextRoute.MEDICAL));
  }
  static synchronized void medicalApps(Context c,Set<String> selected){
    if(selected==null)return;
    Set<String> clean=new HashSet<>();
    for(String id:selected){
      if(id==null||id.isEmpty()||id.equals(c.getPackageName())||NextRoute.messaging(id)
          ||NextRoute.BROWSERS.containsKey(id))continue;
      clean.add(id);
    }
    if(clean.equals(medicalApps(c)))return;
    SharedPreferences.Editor change=prefs(c).edit();
    if(clean.equals(NextRoute.MEDICAL))change.remove("medicalApps");
    else change.putStringSet("medicalApps",clean);
    change.apply();
    nextGeneration.incrementAndGet();
  }

  static String medicalBrowser(Context c){
    String name=prefs(c).getString("medicalBrowser","");
    return NextRoute.BROWSERS.containsKey(name)?name:"";
  }
  static synchronized void medicalBrowser(Context c,String name){
    if(name==null||(!name.isEmpty()&&!NextRoute.BROWSERS.containsKey(name)))return;
    if(name.equals(medicalBrowser(c)))return;
    prefs(c).edit().putString("medicalBrowser",name).apply();
    nextGeneration.incrementAndGet();
  }

  // Owned by one input session, never shared across editor restarts. Called on the prediction worker.
  static final class EditorRoute {
    private boolean resolved;
    private String smsApp;
    NextMode resolve(Context app,String owner){
      NextMode setting=mode(app);
      if(setting!=NextMode.ADAPTIVE||owner.isEmpty())return setting;
      String browser=medicalBrowser(app);
      if(NextRoute.messaging(owner))return NextMode.PRIORITY;
      if(!resolved){
        try{smsApp=android.provider.Telephony.Sms.getDefaultSmsPackage(app);}
        catch(RuntimeException unavailable){smsApp=null;}
        resolved=true;
      }
      return NextRoute.choose(setting,owner,smsApp,browser,medicalApps(app));
    }
  }
  static int modeEpoch(){return nextGeneration.get();}
  static synchronized void mode(Context c,NextMode value){
    if(value==null||mode(c)==value)return;
    prefs(c).edit().putString("nextMode",value.name())
        .putBoolean("nextFirst",value==NextMode.PRIORITY).apply();
    nextGeneration.incrementAndGet();
  }
  static boolean priority(Context c){return mode(c)==NextMode.PRIORITY;}
  static void priority(Context c,boolean on){mode(c,on?NextMode.PRIORITY:NextMode.PRUDENT);}
  static synchronized void enable(Context c,int source,boolean on){
    if(busy()||state(c,source).size==0)return;
    prefs(c).edit().putBoolean(key(source),on).apply();
    reload(c.getApplicationContext());
  }
  static synchronized void clear(Context c,int source){
    if(busy())return;
    Context app=c.getApplicationContext();String k=key(source);
    prefs(app).edit().remove(k).remove(k+"Messages").remove(k+"Size").apply();
    reload(app);
    IO.execute(()->file(app,source).delete());
  }
  static void startImport(Context c,int source,List<Uri> files,Set<String> identities,Consumer<String> done){
    Context app=c.getApplicationContext();
    if(!importing.compareAndSet(false,true)){Models.MAIN.post(()->done.accept("Un import est déjà en cours."));return;}
    List<Uri> inputs=new ArrayList<>(new LinkedHashSet<>(files));
    Set<String> own=new HashSet<>(identities);
    IO.execute(()->{
      String message;
      try{
        message=process(app,source,inputs,own);
      }catch(IOException|RuntimeException|OutOfMemoryError error){
        message="Import interrompu. Vérifie le format et la taille des fichiers. Profil précédent conservé.";
      }finally{own.clear();importing.set(false);}
      String result=message;
      Models.MAIN.post(()->done.accept(result));
    });
  }
  private static String process(Context app,int source,List<Uri> inputs,Set<String> own)throws IOException{
    if(inputs.size()>128||inputs.isEmpty())return "Sélectionne entre 1 et 128 fichiers.";
    HistoryProfile.Builder b=new HistoryProfile.Builder(HistoryProfile.vocabulary(app.getAssets().open("glide/lex.tsv")));
    int seen=0,accepted=0;
    for(Uri uri:inputs){
      if(!"content".equals(uri.getScheme()))throw new IOException();
      try(InputStream in=app.getContentResolver().openInputStream(uri)){
        if(in==null)throw new IOException();
        HistoryImport.Stats stats=HistoryImport.read(in,source,own,b::accept);
        if(stats.seen==0)throw new IOException();
        seen+=stats.seen;accepted+=stats.accepted;
      }
    }
    if(accepted==0)return "Aucun envoi identifié. Vérifie ton nom ou ton adresse. Profil précédent conservé.";
    HistoryProfile profile=b.finish();
    if(profile.size()==0)return "Trop peu de répétitions dans tes envois. Il faut trois messages distincts par mot. Profil précédent conservé.";
    return save(app,source,profile,seen);
  }
  private static String save(Context app,int source,HistoryProfile profile,int seen)throws IOException{
    AtomicFile output=file(app,source);
    FileOutputStream dest=null;
    try{
      dest=output.startWrite();profile.write(dest);dest.getFD().sync();
      output.finishWrite(dest);
    }catch(IOException|RuntimeException|OutOfMemoryError e){if(dest!=null)output.failWrite(dest);throw e;}
    String k=key(source);
    prefs(app).edit().putInt(k+"Messages",profile.messages).putInt(k+"Size",profile.size()).putBoolean(k,true).apply();
    reload(app);
    return (source==0?"Gmail":source==1?"WhatsApp":"SMS/MMS")+" · "+profile.messages+
        " messages retenus"+(seen>0?" sur "+seen+" examinés":"")+". "+profile.size()+" mots récurrents.";
  }
  // An optional one-shot transfer from the desktop to app-specific storage.
  // Never loaded by the IME. The settings screen asks before replacing each source.
  private static File staged(Context c,int source){
    File dir=c.getExternalFilesDir(null);
    return dir==null?null:new File(dir,"Style-"+key(source)+".mdstyle");
  }
  static boolean hasTransfer(Context c,int source){
    File f=staged(c,source);
    return f!=null&&f.isFile()&&f.length()>12&&f.length()<=32*1024*1024;
  }
  static void loadTransfer(Context c,int source,Consumer<String> done){
    Context app=c.getApplicationContext();
    if(!importing.compareAndSet(false,true)){done.accept("Un import est en cours.");return;}
    IO.execute(()->{
      String message;
      try{
        File input=staged(app,source);
        if(!hasTransfer(app,source)||input==null||!input.getCanonicalFile().equals(input.getAbsoluteFile()))throw new IOException();
        HistoryProfile profile;
        try(InputStream in=new FileInputStream(input)){profile=HistoryProfile.read(in);}
        profile.validate(HistoryProfile.vocabulary(app.getAssets().open("glide/lex.tsv")));
        message=save(app,source,profile,-1);
        if(!input.delete())message+=" Copie de transfert encore présente.";
      }catch(IOException|RuntimeException|OutOfMemoryError problem){
        message="Profil illisible. Import interrompu.";
      }finally{importing.set(false);}
      String result=message;
      Models.MAIN.post(()->done.accept(result));
    });

  }
}
