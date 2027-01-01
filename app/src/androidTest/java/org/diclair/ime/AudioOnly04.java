package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.json.*;

/** Test copy only. Audio-only input. No reference, previous transcript or domain. */
final class AudioOnly04 {
 static final String PKG="org.diclair.ime.verification";
 static void check(boolean b)throws IOException{if(!b)throw new IOException();}
 static void save(File root,String name,JSONArray rows)throws Exception{
   try(FileOutputStream dst=new FileOutputStream(new File(root,name))){
    dst.write(rows.toString().getBytes(StandardCharsets.UTF_8));dst.getFD().sync();
   }
 }
 static void run(Instrumentation test,Bundle out)throws Exception{
  Context c=test.getTargetContext();check(PKG.equals(c.getPackageName()));
  File root=c.getExternalFilesDir(null);check(root!=null);
  if(!Models.ready(c))try(InputStream input=c.getAssets().open(Models.BUNDLE)){Models.install(c,input);}
  File dir=new File(root,"LocalRead");check(dir.getCanonicalFile().equals(new File(root.getCanonicalFile(),"LocalRead")));
  File[] files=dir.listFiles((d,n)->n.endsWith(".zip"));check(files!=null&&files.length==37);
  Arrays.sort(files);JSONArray rows=new JSONArray();
  try(Engine engine=new Engine(Models.dir(c))){
   for(File path:files){
    String id=UUID.fromString(path.getName().substring(0,path.getName().length()-4)).toString();
    check(path.isFile()&&path.getName().equals(id+".zip")&&path.length()<=4200000&&path.getCanonicalFile().equals(new File(dir.getCanonicalFile(),path.getName())));
    byte[] bytes;
    try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(TrialReplay.fixture(test,path,id,true)))){
     check(zip.getNextEntry().getName().equals("take.wav"));
     bytes=TrialReplay.read(zip,44+240*Engine.RATE);check(zip.getNextEntry()==null);
    }
    int n=(bytes.length-44)/2;
    short[] pcm=LongReplay03.samples(bytes,n);
    Arrays.fill(bytes,(byte)0);
    long t=System.nanoTime();String text;int seen=0;int count=0;
    try{
     if(n<=12*Engine.RATE){
      text=engine.transcribe(pcm,n);seen=n;count=1;
     }else{
      List<Segments.Part> parts=new ArrayList<>();
      try(Segments seg=new Segments(parts::add,true)){seg.accept(pcm,n);seg.finish();}
      List<String> texts=new ArrayList<>();
      for(Segments.Part part:parts)try{
       String value=Engine.audible(part.audio,part.audio.length)?engine.transcribe(part).trim():"";
       if(!value.isEmpty())texts.add(value);
       seen+=part.to-part.from; count++;
      }finally{part.erase();}
      text=String.join(" ",texts);
     }
    }finally{Arrays.fill(pcm,(short)0);}
    long elapsed=System.nanoTime()-t;
    check(seen==n&&text!=null&&!text.trim().isEmpty());
    rows.put(new JSONObject().put("id",id).put("n",seen).put("parts",count).put("transcript",text).put("ms",elapsed/1e6));
    if(rows.length()%5==0||rows.length()==37){Bundle tick=new Bundle();tick.putInt("decodes",rows.length());test.sendStatus(1,tick);}
   }
  }
  save(root,"AudioOnly04.json",rows);
  out.putString("audio04","PASS");
 }
}
