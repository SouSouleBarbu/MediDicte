package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.JSONObject;
import static org.diclair.ime.AdvancedCheck.option;

/** Explicit offline replay on the test package, after its model has been prepared.
 * Per-take and grouped counts: words chars then (word errors, char errors, exact, review)
 * for reference, balanced, maximum. No personal vocabulary and no candidate acceptance.
 */
final class TrialReplay {
  private static final int LIMIT=12*Engine.RATE;
  private static final String[] GROUP={"courant","medical"};
  private static void check(boolean ok)throws IOException{if(!ok)throw new IOException();}
  static byte[] read(InputStream in,int max)throws IOException{
    ByteArrayOutputStream data=new ByteArrayOutputStream();
    byte[] buf=new byte[4096];
    for(int n;(n=in.read(buf))!=-1;){
      check(n>0&&data.size()+n<=max);
      data.write(buf,0,n);
    }
    return data.toByteArray();
  }
  static short[] samples(byte[] raw,int n)throws IOException{
    check(n>0&&n<=LIMIT&&raw.length==44+2*n);
    ByteBuffer b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
    check(b.getInt()==0x46464952&&b.getInt()==36+2*n&&b.getInt()==0x45564157);
    check(b.getInt()==0x20746d66&&b.getInt()==16&&b.getShort()==1&&b.getShort()==1);
    check(b.getInt()==Engine.RATE&&b.getInt()==2*Engine.RATE&&b.getShort()==2&&b.getShort()==16);
    check(b.getInt()==0x61746164&&b.getInt()==2*n);
    short[] pcm=new short[n];
    b.asShortBuffer().get(pcm);
    return pcm;
  }
  private static String counts(int[] v){
    StringBuilder s=new StringBuilder();
    for(int x:v){if(s.length()!=0)s.append(' ');s.append(x);}
    return s.toString();
  }
  // Some devices assign adb-created copies to the test shell. Use Android's
  // instrumentation pipe to read only our own verified, USB-staged ZIPs.
  static InputStream fixture(Instrumentation test,File path,String id,boolean variants)throws IOException{
    try{return new FileInputStream(path);}
    catch(FileNotFoundException ex){
      if(!variants||!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName())||
          !id.equals(UUID.fromString(id).toString())||!path.getName().equals(id+".zip"))throw ex;
      String staged="/sdcard/Android/data/org.diclair.ime.verification/files/LocalRead/"+id+".zip";
      android.os.ParcelFileDescriptor stream=test.getUiAutomation().executeShellCommand("cat "+staged);
      if(stream==null)throw ex;
      return new android.os.ParcelFileDescriptor.AutoCloseInputStream(stream);
    }
  }
  static void prepare(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    check("org.diclair.ime.verification".equals(c.getPackageName()));
    File root=c.getExternalFilesDir(null);check(root!=null);
    File input=new File(root,"LocalRead");
    check(input.isDirectory()||input.mkdirs());
    out.putString("input_prepared","PASS");
  }
  static void run(Instrumentation test,Bundle out,boolean variants)throws Exception{
    Context c=test.getTargetContext();
    check("org.diclair.ime.verification".equals(c.getPackageName()));
    if(!Models.ready(c)){
      try(InputStream input=c.getAssets().open(Models.BUNDLE)){Models.install(c,input);}
      check(Models.ready(c));
    }
    File root=c.getExternalFilesDir(null);
    check(root!=null);
    File dir=new File(root,variants?"LocalRead":"ReplayTrials");
    check(dir.isDirectory()&&dir.getCanonicalFile().equals(new File(root.getCanonicalFile(),variants?"LocalRead":"ReplayTrials")));
    File[] files=dir.listFiles((d,name)->name.endsWith(".zip"));
    check(files!=null&&files.length>0&&files.length<=20);
    Arrays.sort(files);
    int[][] totals=new int[2][14];
    int[] count=new int[2];
    SpeechConfig balanced=SpeechConfig.preset(2),maximum=SpeechConfig.preset(3);
    JSONObject measurements=new JSONObject();
    try(Engine engine=new Engine(Models.dir(c))){
      Engine.Options[] options={null,SpeechPipeline.options(c,balanced,Collections.emptyMap()),
          SpeechPipeline.options(c,maximum,Collections.emptyMap())};
      VariantCheck extended=variants?new VariantCheck(c):null;
      for(File path:files){
        check(path.isFile()&&path.length()<=512000&&path.getCanonicalFile().equals(new File(dir.getCanonicalFile(),path.getName())));
        String id=UUID.fromString(path.getName().substring(0,path.getName().length()-4)).toString();
        check(path.getName().equals(id+".zip"));
        byte[] wav=null,meta=null;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(fixture(test,path,id,variants)))){
          for(ZipEntry part;(part=zip.getNextEntry())!=null;){
            if("take.json".equals(part.getName())&&meta==null)meta=read(zip,32768);
            else if("take.wav".equals(part.getName())&&wav==null)wav=read(zip,44+2*LIMIT);
            else throw new IOException();
          }
        }
        check(meta!=null&&wav!=null);
        JSONObject data=new JSONObject(new String(meta,StandardCharsets.UTF_8));
        check(data.getInt("schema")==1&&id.equals(data.getString("id"))&&data.getInt("rate")==Engine.RATE);
        int i=data.getInt("index")-1;
        check(i>=0&&i<SpeechTrialActivity.PROMPTS.length&&GROUP[i%2].equals(data.getString("domain")));
        String prompt=SpeechTrialActivity.PROMPTS[i];
        check(prompt.equals(data.getString("prompt")));
        short[] pcm=samples(wav,data.getInt("samples"));
        Arrays.fill(wav,(byte)0);
        String[] result;
        JSONObject details=null;
        try{
          result=engine.transcribeMany(pcm,pcm.length,options);
          if(variants){
            details=AdvancedCheck.sample(c,engine,pcm,i+1,"lecture",extended.opts,extended.names,false);
            details.put("vitals",AdvancedCheck.vitals(c));
          }
        }
        finally{Arrays.fill(pcm,(short)0);}
        check(result[0].equals(options[1].greedy)&&result[0].equals(options[2].greedy));
        result[1]=PostProcess.apply(result[1],balanced.post);
        result[2]=PostProcess.apply(result[2],maximum.post);
        if(variants)measurements.put(id,details.put("ref",result[0]).put("equilibre",result[1]).put("maximum",result[2]));
        int[] row=new int[14];
        for(int p=0;p<3;p++){
          SpeechScore score=new SpeechScore(prompt,result[p]);
          row[0]=score.words;row[1]=score.chars;
          row[2+4*p]=score.we;row[3+4*p]=score.ce;
          row[4+4*p]=score.we==0?1:0;row[5+4*p]=p!=0&&options[p].review?1:0;
        }
        count[i%2]++;
        for(int j=0;j<row.length;j++)totals[i%2][j]+=row[j];
        Bundle status=new Bundle();
        status.putString("voice_take",id+" "+counts(row));
        test.sendStatus(1,status);
      }
    }
    for(int d=0;d<2;d++)out.putString("voice_"+GROUP[d],count[d]+" "+counts(totals[d]));
    if(variants){
      File file=new File(root,"TrialMeasurements.json");
      try(FileOutputStream dst=new FileOutputStream(file)){
        dst.write(measurements.toString().getBytes(StandardCharsets.UTF_8));
        dst.getFD().sync();
      }
      out.putString("voice_variants","PASS");
    }
    out.putString("voice_replay","PASS");
  }

  // The detailed comparison runs only on explicit request in the isolated test app.
  private static final class VariantCheck{
    final String[] names;
    final Engine.Options[] opts;
    VariantCheck(Context c){
    Map<String,Float> standard=PharmaLexicon.phrases(c),plumed=PharmaLexicon.plumed(c);
    Map<String,Float> both=new HashMap<>(standard);both.putAll(plumed);
    Map<String,Float> personal=new HashMap<>(),learned=new HashMap<>();
    for(String w:new String[]{"bisoprolol","dyspnée","terbinafine","ACFA","ionogramme","apixaban"})personal.put(w,1.8f);
    for(String w:new String[]{"grasse","épanchement","échographie","voix","dyspnée"})learned.put(w,1.25f);
    names=new String[]{"greedy","beam3","beam5","adaptive","bdpm","personal","learned","rescore","fast","balanced","plumed1","plumed2","plumed3","maximum"};
    opts=new Engine.Options[]{
      option(c,1,0,null,false),option(c,3,0,null,false),option(c,5,0,null,false),option(c,0,0,null,false),
      option(c,1,1,standard,false),option(c,1,1,personal,false),option(c,1,1,learned,false),option(c,1,0,null,true),
      option(c,1,1,Collections.emptyMap(),false),option(c,0,1,standard,true),
      option(c,1,1,plumed,false),option(c,1,2,plumed,false),option(c,1,3,plumed,false),option(c,5,2,both,true)};

    }
  }
}
