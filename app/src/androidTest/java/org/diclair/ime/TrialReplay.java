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

/** Explicit offline replay on the test package, after its model has been prepared.
 * Per-take and grouped counts: words chars then (word errors, char errors, exact, review)
 * for reference, balanced, maximum. No personal vocabulary and no candidate acceptance.
 */
final class TrialReplay {
  private static final int LIMIT=12*Engine.RATE;
  private static final String[] GROUP={"courant","medical"};
  private static void check(boolean ok)throws IOException{if(!ok)throw new IOException();}
  private static byte[] read(InputStream in,int max)throws IOException{
    ByteArrayOutputStream data=new ByteArrayOutputStream();
    byte[] buf=new byte[4096];
    for(int n;(n=in.read(buf))!=-1;){
      check(n>0&&data.size()+n<=max);
      data.write(buf,0,n);
    }
    return data.toByteArray();
  }
  private static short[] samples(byte[] raw,int n)throws IOException{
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
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    check("org.diclair.ime.verification".equals(c.getPackageName())&&Models.ready(c));
    File root=c.getExternalFilesDir(null);
    check(root!=null);
    File dir=new File(root,"ReplayTrials");
    check(dir.isDirectory()&&dir.getCanonicalFile().equals(new File(root.getCanonicalFile(),"ReplayTrials")));
    File[] files=dir.listFiles((d,name)->name.endsWith(".zip"));
    check(files!=null&&files.length>0&&files.length<=20);
    Arrays.sort(files);
    int[][] totals=new int[2][14];
    int[] count=new int[2];
    SpeechConfig balanced=SpeechConfig.preset(2),maximum=SpeechConfig.preset(3);
    try(Engine engine=new Engine(Models.dir(c))){
      Engine.Options[] options={null,SpeechPipeline.options(c,balanced,Collections.emptyMap()),
          SpeechPipeline.options(c,maximum,Collections.emptyMap())};
      for(File path:files){
        check(path.isFile()&&path.length()<=512000&&path.getCanonicalFile().equals(new File(dir.getCanonicalFile(),path.getName())));
        String id=UUID.fromString(path.getName().substring(0,path.getName().length()-4)).toString();
        check(path.getName().equals(id+".zip"));
        byte[] wav=null,meta=null;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(new FileInputStream(path)))){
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
        try{result=engine.transcribeMany(pcm,pcm.length,options);}
        finally{Arrays.fill(pcm,(short)0);}
        check(result[0].equals(options[1].greedy)&&result[0].equals(options[2].greedy));
        result[1]=PostProcess.apply(result[1],balanced.post);
        result[2]=PostProcess.apply(result[2],maximum.post);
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
    out.putString("voice_replay","PASS");
  }
}
