package org.diclair.ime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Offline swipe recognizer. Only consumes the supplied in-memory hints. */
final class Glide {
  private static final ExecutorService worker = Executors.newSingleThreadExecutor();
  private static final Handler ui = new Handler(Looper.getMainLooper());
  private static native boolean load(String folder);
  private static native String candidates(double[] calibrated,boolean reference);

  private static volatile SwipeModel model;
  static boolean ready(){return model!=null;}

  private static synchronized SwipeModel init(Context app) throws IOException {
    if(model!=null) return model;
    System.loadLibrary("mediglide");
    File home=new File(app.getNoBackupFilesDir(),"azerty-"+BuildConfig.VERSION_CODE);
    if(!home.isDirectory()&&!home.mkdirs())throw new IOException("Répertoire indisponible");
    byte[] buf=new byte[65536];
    for(String name:new String[]{"lex.tsv","libre.bin","model100.bin","substances.txt","clinical.txt","grams.bin"}){
      File file=new File(home,name);
      File tmp=new File(home,name+".tmp");
      // Both decoder slots in the native API use the same synthetic reference network.
      String asset=name.equals("model100.bin")?"libre.bin":name;
      try(InputStream in=app.getAssets().open("glide/"+asset);OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))){
        for(int n;(n=in.read(buf))>0;)out.write(buf,0,n);
      }
      if(!tmp.renameTo(file))throw new IOException("Copie du modèle impossible");
    }
    if(!load(home.getPath()))throw new IOException("Moteur de glissement indisponible");
    ContactGlide.prepare(new File(home,"lex.tsv"));
    model=new SwipeModel(home, Glide::candidates);
    return model;
  }

  static void prepare(Context c,Runnable callback) {
    Context app=c.getApplicationContext();
    worker.execute(()->{
      try { init(app); }
      catch(IOException|RuntimeException|LinkageError|OutOfMemoryError ignored) { /* ready() stays false */ }
      ui.post(callback);
    });
  }

  static SwipeModel.Profile profile(boolean calibrated) {
    return SwipeModel.Profile.NONE;
  }

  // Serialise test replays with the worker because the two native decoders reuse scratch arrays.
  static synchronized SwipeModel.Pool pool(Context app,float[] points,SwipeModel.Profile profile) throws IOException {
    return init(app).pool(points,profile);
  }
  static SwipeModel.Result rank(SwipeModel.Pool p,SwipeContext.Hint hint){
    return model.rank(p,hint);
  }

  /** For the instrumentation runner only. Inputs are uncalibrated x,y,time triples on the canonical board. */
  static String[] replay(Context c,float[] points,boolean pixel) throws IOException {
    return rank(pool(c.getApplicationContext(),points,pixel? SwipeModel.Profile.PIXEL:SwipeModel.Profile.SAMSUNG),null).words;
  }

  interface Callback {void done(String[] choices,boolean warning,String[] spokenMatches,String contact,String ruleSource);}

  static void run(Context c,float[] points,boolean calibrated,SwipeContext.Hint hint,boolean captureMatches,boolean contacts,WordRules rules,Callback callback) {
    Context app=c.getApplicationContext();
    worker.execute(()->{
      SwipeModel.Result result;
      String[] matches=new String[0];
      String extra="",ruleSource="";
      try {
        SwipeModel.Pool p=pool(app,points,profile(calibrated));
        result=rank(p,hint);
        ruleSource=ContactGlide.ruleSource(points,rules.swipeWords,result.words);
        if(contacts)try{
          extra=ContactGlide.candidate(points,ContactNames.current(app),result.words);
        }catch(RuntimeException ignored){extra="";}
        if(captureMatches)matches=TraceContext.matches(hint,p.words);
      }
      catch(IOException|RuntimeException|LinkageError|OutOfMemoryError ignored) {
        result=new SwipeModel.Result(new String[0],false);
      } finally { Arrays.fill(points,0); }
      SwipeModel.Result safe=result;
      String[] matched=matches;
      String optional=extra,source=ruleSource;
      ui.post(()->callback.done(safe.words,safe.warning,matched,optional,source));
    });
  }
}
