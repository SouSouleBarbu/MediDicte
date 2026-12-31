package org.diclair.ime;

import android.content.Context;
import android.os.*;
import java.util.concurrent.*;
import java.util.*;
import java.util.regex.*;
import java.io.*;
import java.text.Normalizer;

final class Glide {
  private static final ExecutorService worker = Executors.newSingleThreadExecutor();
  private static final Handler ui = new Handler(Looper.getMainLooper());
  private static final Pattern WORD = Pattern.compile("[a-zàâäçéèêëîïœôöûùüÿæ]+(?:'[a-zàâäçéèêëîïœôöûùüÿæ]+)*");
  private static native boolean load(String folder);
  private static native String recognize(float[] points,String a,String b,String voice,boolean calibrated);
  private static volatile boolean ready;
  static boolean ready(){return ready;}
  private static boolean init(Context context) {
    if(ready)return true;
    try {
      System.loadLibrary("mediglide");
      File home=new File(context.getNoBackupFilesDir(),"azerty-"+BuildConfig.VERSION_CODE);
      if(!home.isDirectory()&&!home.mkdirs())return false;
      for(String name:new String[]{"clinical.txt","drugs.txt","grams.tsv","lex.tsv","tuned.bin"}){
        File file=new File(home,name);
        File tmp=new File(home,name+".tmp");
        try(InputStream in=context.getAssets().open("glide/"+name);OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))){
          byte[] buf=new byte[65536];for(int n;(n=in.read(buf))>0;)out.write(buf,0,n);
        }
        if(!tmp.renameTo(file))return false;
      }
      ready=load(home.getPath());
    } catch (Exception|LinkageError|OutOfMemoryError problem) {return false;}
    return ready;
  }
  static void prepare(Context c, Runnable callback){
    Context app=c.getApplicationContext();
    worker.execute(()->{init(app);ui.post(callback);});
  }
  static String normalized(String s){
    return Normalizer.normalize(s.toLowerCase(Locale.FRANCE).replace('’','\''),Normalizer.Form.NFC);
  }
  static String[] context(String s){
    int cut=Math.max(s.lastIndexOf('\n'),Math.max(s.lastIndexOf('.'),Math.max(s.lastIndexOf('?'),s.lastIndexOf('!'))));
    Matcher m=WORD.matcher(normalized(s.substring(cut+1)));
    String a="-",b="-";while(m.find()){a=b;b=m.group();}
    return new String[]{a,b};
  }
  static String memory(String transcript){
    Matcher m=WORD.matcher(normalized(transcript.substring(Math.max(0,transcript.length()-3000))));
    StringBuilder result=new StringBuilder(" ");
    while(m.find())if(m.group().length()>=5)result.append(m.group()).append(' ');
    return result.toString();
  }
  interface Callback {void done(String[] choices,boolean warning);}
  static void run(Context c,float[] points,String[] prompt,String spoken,boolean calibrated,Callback callback) {
    Context app=c.getApplicationContext();
    worker.execute(()->{
      String output=null;
      try{if(init(app))output=recognize(points,prompt[0],prompt[1],spoken,calibrated);}
      catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
      finally{Arrays.fill(points,0);}
      String[] parts=output==null?new String[0]:output.split("\t");
      String[] choices=parts.length<2?new String[0]:Arrays.copyOfRange(parts,1,parts.length);
      ui.post(()->callback.done(choices,parts.length>0&&parts[0].equals("1")));
    });
  }
}
