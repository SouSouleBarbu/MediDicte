package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.json.*;

/** Test APK only. One recording per target on one device. Predict before scoring. */
final class VoiceAblationCheck {
  static final int[] RATES={100,97,103,94,106,90,110};
  static void check(boolean ok)throws IOException{if(!ok)throw new IOException();}
  static final class Sample{
    String id,ref;
    int index;
    String[] decoded=new String[RATES.length];
    long[] elapsed=new long[RATES.length];
    int[][] errors=new int[RATES.length][2];
    List<List<String>> proposals=new ArrayList<>();
    long[] search=new long[RATES.length];
  }
  // 32-tap Blackman-windowed sinc filter, with anti-aliasing for speedup.
  static short[] warp(short[] pcm,int rate){
    if(rate==100)return pcm;
    double step=rate/100.0,cutoff=Math.min(1.0,1.0/step);
    double[][] taps=new double[100][32];
    for(int f=0;f<100;f++){
      double total=0;
      for(int k=0;k<32;k++){
        double d=(k-15-f/100.0),a=Math.PI*cutoff*d;
        double v=(a==0?1:Math.sin(a)/a)*(.42+.5*Math.cos(Math.PI*d/16)+.08*Math.cos(2*Math.PI*d/16));
        taps[f][k]=v;total+=v;
      }
      for(int k=0;k<32;k++)taps[f][k]/=total;
    }
    short[] warped=new short[(pcm.length*100+rate/2)/rate];
    for(int j=0;j<warped.length;j++){
      int pos=j*rate,start=pos/100-15;double v=0;double[] h=taps[pos%100];
      for(int k=Math.max(0,-start);k<32&&start+k<pcm.length;k++)v+=pcm[start+k]*h[k];
      warped[j]=(short)Math.max(-32768,Math.min(32767,Math.round(v)));
    }
    return warped;
  }
  static int train(Sample[] all,int hold){
    int best=0,bw=Integer.MAX_VALUE,bc=Integer.MAX_VALUE;
    for(int r=0;r<RATES.length;r++){
      int w=0,c=0;
      for(int j=0;j<all.length;j++)if(j!=hold){w+=all[j].errors[r][0];c+=all[j].errors[r][1];}
      if(w<bw||(w==bw&&c<bc)){best=r;bw=w;bc=c;}
    }
    return best;
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    check("org.diclair.ime.verification".equals(c.getPackageName()));
    if(!Models.ready(c))try(InputStream input=c.getAssets().open(Models.BUNDLE)){Models.install(c,input);}
    File root=c.getExternalFilesDir(null);check(root!=null);
    File dir=new File(root,"LocalRead");check(dir.getCanonicalFile().equals(new File(root.getCanonicalFile(),"LocalRead")));
    File[] files=dir.listFiles((d,n)->n.endsWith(".zip"));check(files!=null&&files.length==10);
    Arrays.sort(files);Sample[] all=new Sample[10];int done=0;
    long start=System.nanoTime();MedicalSoundCheck medical=new MedicalSoundCheck(c);
    BeamSafety safety=new BeamSafety(PharmaLexicon.medicines(c));
    JSONObject report=new JSONObject().put("init_ms",(System.nanoTime()-start)/1e6);
    try{medical.selfCheck();out.putString("sound_check","PASS");}catch(AssertionError|RuntimeException err){out.putString("sound_check","FAIL");}
    try(Engine engine=new Engine(Models.dir(c))){
      for(File path:files){
        String id=UUID.fromString(path.getName().substring(0,path.getName().length()-4)).toString();
        check(path.isFile()&&path.getName().equals(id+".zip")&&path.length()<=512000&&path.getCanonicalFile().equals(new File(dir.getCanonicalFile(),path.getName())));
        byte[] raw=null,json=null;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(TrialReplay.fixture(test,path,id,true)))){
          for(ZipEntry e;(e=zip.getNextEntry())!=null;){
            if(e.getName().equals("take.wav")&&raw==null)raw=TrialReplay.read(zip,44+24*Engine.RATE);
            else if(e.getName().equals("take.json")&&json==null)json=TrialReplay.read(zip,32768);
            else throw new IOException();
          }
        }
        check(raw!=null&&json!=null);
        JSONObject data=new JSONObject(new String(json,StandardCharsets.UTF_8));
        int i=data.getInt("index")-1;
        check(data.getInt("schema")==1&&id.equals(data.getString("id"))&&i>=0&&i<10&&all[i]==null);
        Sample s=new Sample();s.id=id;s.index=i+1;
        short[] pcm=TrialReplay.samples(raw,data.getInt("samples"));Arrays.fill(raw,(byte)0);
        try{
          for(int k=0;k<RATES.length;k++)s.proposals.add(null);
          for(int k=0;k<RATES.length;k++){
            int r=(i+k)%RATES.length;
            long ts=System.nanoTime();short[] audio=warp(pcm,RATES[r]);
            try{s.decoded[r]=engine.transcribe(audio,audio.length);}finally{if(audio!=pcm)Arrays.fill(audio,(short)0);}
            long t=System.nanoTime();s.elapsed[r]=t-ts;
            s.proposals.set(r,medical.propose(s.decoded[r]));
            s.search[r]=System.nanoTime()-t;
          }
        }finally{Arrays.fill(pcm,(short)0);}
        s.ref=SpeechTrialActivity.PROMPTS[i];check(s.ref.equals(data.getString("prompt")));
        check(s.decoded[0].equals(data.getString("baseline")));
        for(int r=0;r<RATES.length;r++){
          SpeechScore score=new SpeechScore(s.ref,s.decoded[r]);s.errors[r][0]=score.we;s.errors[r][1]=score.ce;
        }
        all[i]=s;Bundle tick=new Bundle();tick.putInt("takes_done",++done);test.sendStatus(1,tick);
      }
    }
    JSONArray rows=new JSONArray();
    for(int i=0;i<all.length;i++){
      Sample s=all[i];int best=train(all,i);
      JSONArray runs=new JSONArray();
      for(int r=0;r<RATES.length;r++){
        JSONObject result=new JSONObject().put("speed",RATES[r]).put("text",s.decoded[r])
          .put("ms",s.elapsed[r]/1e6).put("phon_ms",s.search[r]/1e6)
          .put("we",s.errors[r][0]).put("ce",s.errors[r][1])
          .put("risk",safety.review(s.decoded[0],s.decoded[r]))
          .put("proposals",new JSONArray(s.proposals.get(r)));
        runs.put(result);
      }
      rows.put(new JSONObject().put("id",s.id).put("index",s.index).put("selected",RATES[best]).put("grid",runs));
    }
    report.put("rows",rows).put("fullFit",RATES[train(all,-1)]);
    try(FileOutputStream dst=new FileOutputStream(new File(root,"VoiceAblation.json"))){
      dst.write(report.toString().getBytes(StandardCharsets.UTF_8));dst.getFD().sync();
    }
    out.putString("voice_ablation","PASS");
  }
}
