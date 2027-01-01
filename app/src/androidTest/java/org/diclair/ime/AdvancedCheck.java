package org.diclair.ime;

import android.app.Instrumentation;
import android.content.*;
import android.os.*;
import java.util.*;
import java.io.*;
import org.json.*;

/** Packaged synthetic fixtures only. No microphone, network or real IME connection. */
final class AdvancedCheck {
  static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
  static void send(Instrumentation t,String key,JSONObject data){
    Bundle b=new Bundle();b.putString(key,data.toString());t.sendStatus(1,b);
  }
  static JSONObject vitals(Context c)throws Exception{
    Intent i=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    BatteryManager m=c.getSystemService(BatteryManager.class);
    return new JSONObject().put("time",SystemClock.elapsedRealtime()).put("pss",Debug.getPss())
      .put("heap",(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1024)
      .put("native",Debug.getNativeHeapAllocatedSize()/1024)
      .put("charge",m.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER))
      .put("energy",m.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER))
      .put("temperature",i==null?-1:i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1))
      .put("usb",i==null?-1:i.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1))
      .put("thermal",c.getSystemService(PowerManager.class).getCurrentThermalStatus());
  }
  static void checks(Instrumentation test,Bundle out,Engine e)throws Exception{
    Context c=test.getTargetContext();
    require(c.getPackageName().endsWith(".verification"),"isolated");
    Set<String> medicines=PharmaLexicon.medicines(c);
    Map<String,Float> phrases=PharmaLexicon.plumed(c);
    require(medicines.size()>1000&&phrases.size()>70000,"medical pack "+medicines.size()+" / "+phrases.size());
    PharmaLexicon.prepareRules(c);
    out.putInt("advanced_lexicon",phrases.size());
    out.putInt("advanced_base",PharmaLexicon.phrases(c).size());
    PharmaLexicon.Review check=PharmaLexicon.review(c,"Le patient prend torvastatine 20 mg.",Collections.emptyList(),true,true);
    require(check!=null&&check.options.size()>0,"drug review");
    require(SpeechPipeline.article("de l’venlafaxine").equals("de la venlafaxine"),"drug article");
    out.putString("advanced_clinical","PASS");
    short[] pcm=VoiceSpellingCheck.read(test,"audit1");int n=pcm.length;
    String[] b=e.transcribeMany(pcm,n,new Engine.Options[]{null,new Engine.Options(1,0,null,medicines),
      new Engine.Options(0,1,PharmaLexicon.phrases(c),medicines)});
    require(!b[0].isEmpty()&&b[0].equals(b[1]),"greedy");
    SpeechAudio memory=new SpeechAudio();Object a=new Object();
    memory.collect(new Segments.Part(pcm,0,n),2);short[] prior=memory.detach();
    memory.remember(a,prior,100L,15);
    require(memory.available(a,101L)&&memory.withContext(new Segments.Part(pcm,0,n),102L)==null,"context opt-in");
    memory.allow(a,102L);
    Segments.Part joined=memory.withContext(new Segments.Part(pcm,0,n),103L);
    require(joined!=null&&joined.from>0,"context");joined.erase();
    require(!memory.available(new Object(),104L),"identity");
    for(short s:prior)require(s==0,"wipe");
    out.putString("advanced_audio","PASS");out.putString("advanced_voice","PASS");
  }
  static short[] noise(short[] source,int seed){
    double power=0;for(short s:source)power+=(double)s*s;
    double sd=Math.sqrt(power/source.length)/Math.pow(10,.6);
    Random rng=new Random(12434+seed);short[] a=source.clone();
    for(int i=0;i<a.length;i++)a[i]=(short)Math.max(-32768,Math.min(32767,Math.round(a[i]+rng.nextGaussian()*sd)));
    return a;
  }
  static Engine.Options option(Context c,int width,int level,Map<String,Float> terms,boolean rescore){
    Engine.Options a=new Engine.Options(width,level,terms,PharmaLexicon.medicines(c));
    if(rescore){PharmaLexicon.prepareRules(c);a.confusions=PharmaLexicon::alternatives;}
    return a;
  }
  static String process(String raw,int mask,boolean natural){
    VoiceEdits.Result result=VoiceEdits.parse(raw,Collections.emptyList(),natural);
    if(result.pending)return raw;
    if(result.applied>0)return result.text;
    return PostProcess.apply(result.text,mask);
  }
  static JSONObject sample(Context c,Engine e,short[] pcm,int id,String condition,
      Engine.Options[] options,String[] names,boolean parity)throws Exception{
    long start=System.nanoTime();
    String[] outputs=e.transcribeMany(pcm,pcm.length,options);
    long elapsed=System.nanoTime()-start;
    String baseline=outputs[0];require(baseline!=null&&!baseline.isEmpty(),"blank "+id);
    JSONObject data=new JSONObject().put("id",id).put("condition",condition).put("audio",pcm.length/16);
    JSONObject scores=new JSONObject();
    if(parity)require(e.transcribe(pcm,pcm.length).equals(baseline),"greedy parity "+id);
    for(int j=0;j<names.length;j++){
      Engine.Options o=options[j];elapsed-=o.decodeNanos;
      require(baseline.equals(o.greedy),"baseline drift "+id+" "+names[j]);
      String name=names[j];
      int mask=name.equals("fast")?SpeechConfig.preset(1).post:name.equals("balanced")?PostProcess.BALANCED:name.equals("maximum")?PostProcess.ALL:0;
      long t=System.nanoTime();String ready=process(outputs[j],mask,true);
      boolean ask=o.review;
      if(name.equals("balanced")||name.equals("maximum")){
        boolean max=name.equals("maximum");
        SpeechPipeline.Result r=SpeechPipeline.review(c,outputs[j],o.review?Arrays.asList(o.alternatives):Collections.emptyList(),
          SpeechConfig.preset(max?3:2),false);ask|=!r.alternatives.isEmpty();
      }
      long post=System.nanoTime()-t;
      scores.put(name,new JSONArray().put(ready).put((o.decodeNanos+post)/1000000.0).put(ask?1:0)
        .put(o.usedBeam).put(o.rescored).put(o.boosted).put(o.lexiconNanos/1000000.0));
    }
    data.put("encoder",elapsed/1000000.0);
    for(int flag:PostProcess.FLAGS)scores.put("post"+flag,new JSONArray().put(process(baseline,flag,true)));
    scores.put("postAll",new JSONArray().put(process(baseline,PostProcess.ALL,true)));
    for(int v=0;v<2;v++){
      PharmaLexicon.Review r=PharmaLexicon.review(c,baseline,Collections.emptyList(),v==0,v==1);
      JSONArray candidates=new JSONArray();
      if(r!=null)for(String w:r.options)candidates.put(SpeechPipeline.article(baseline.substring(0,r.start)+w+baseline.substring(r.end)));
      data.put(v==0?"drug":"term",candidates);
    }
    return data.put("s",scores);
  }
  static void shortWords(Instrumentation test,Bundle out,Engine e)throws Exception{
    require(test.getTargetContext().getPackageName().endsWith(".verification"),"isolated");
    String[] terms={"Venlafaxine","Métoprolol","Prégabaline","Terbinafine","Rivaroxaban","Amoxicilline","Dyspnée","Épanchement","Gauche","Droite","Courrier","Bibliothèque"};
    for(int id=1;id<=terms.length;id++){
      short[] before=VoiceSpellingCheck.read(test,"short"+(id+12)),after=VoiceSpellingCheck.read(test,"short"+id);
      Object field=new Object();SpeechAudio m=new SpeechAudio();
      JSONObject x=new JSONObject().put("target",terms[id-1]).put("id",id);
      Segments.Part word=new Segments.Part(after,0,after.length);
      for(int duration:new int[]{0,2,5,10}){
        Segments.Part input=word;
        if(duration!=0){
          m.collect(new Segments.Part(before,0,before.length),duration);
          m.remember(field,m.detach(),0,45);m.allow(field,5);
          input=m.withContext(word,10);
        }
        require(input!=null,"short input");
        long start=System.nanoTime();String value=e.transcribe(input);long finish=System.nanoTime();
        x.put("t"+duration,value).put("ms"+duration,(finish-start)/1e6);
        if(input!=word)input.erase();
        m.reset();
      }
      word.erase();Arrays.fill(before,(short)0);send(test,"bench_word",x);
    }
    out.putString("short_words","PASS");
  }
  static void run(Instrumentation test,Bundle out,Engine e)throws Exception{
    Context c=test.getTargetContext();require(c.getPackageName().endsWith(".verification"),"isolated");
    send(test,"bench_start",vitals(c));
    Map<String,Float> standard=PharmaLexicon.phrases(c),plumed=PharmaLexicon.plumed(c);
    Map<String,Float> both=new HashMap<>(standard);both.putAll(plumed);
    Map<String,Float> personal=new HashMap<>(),learned=new HashMap<>();
    for(String w:new String[]{"bisoprolol","dyspnée","terbinafine","ACFA","ionogramme","apixaban"})personal.put(w,1.8f);
    for(String w:new String[]{"grasse","épanchement","échographie","voix","dyspnée"})learned.put(w,1.25f);
    String[] names={"greedy","beam3","beam5","adaptive","bdpm","personal","learned","rescore","fast","balanced","plumed1","plumed2","plumed3","maximum"};
    Engine.Options[] opts={
      option(c,1,0,null,false),option(c,3,0,null,false),option(c,5,0,null,false),option(c,0,0,null,false),
      option(c,1,1,standard,false),option(c,1,1,personal,false),option(c,1,1,learned,false),option(c,1,0,null,true),
      option(c,1,1,Collections.emptyMap(),false),option(c,0,1,standard,true),
      option(c,1,1,plumed,false),option(c,1,2,plumed,false),option(c,1,3,plumed,false),option(c,5,2,both,true)};
    int[] extra={2,4,5,7,13,16,19,21,24,26,29,33};
    for(int k=1;k<=48+extra.length;k++){
      int id=k<=36?k:k<=48?extra[k-37]:k-12;short[] pcm=VoiceSpellingCheck.read(test,"audit"+id);
      if(k>36&&k<=48)pcm=noise(pcm,id);
      JSONObject data=sample(c,e,pcm,id,k<=36?"clean":k<=48?"noise":"held",opts,names,k==1||k==16||k==36);
      if(k%4==0||k==1)data.put("vitals",vitals(c));
      send(test,"bench_line",data);
    }
    for(int mode=0;mode<4;mode++){
      SpeechConfig s=SpeechConfig.preset(mode);
      for(int k:new int[]{1,3,13,22,30,35}){
        short[] pcm=VoiceSpellingCheck.read(test,"audit"+k);
        long t=System.nanoTime();
        SpeechPipeline.Result answer=SpeechPipeline.decode(c,e,new Segments.Part(pcm,0,pcm.length),s,false,null);
        String result=process(answer.text,s.post,true);
        send(test,"bench_full",new JSONObject().put("id",k).put("mode",mode).put("text",result).put("ms",(System.nanoTime()-t)/1000000.0).put("vitals",vitals(c)));
      }
    }
    for(int k=1;k<=6;k++){
      short[] before=VoiceSpellingCheck.read(test,"audit"+(k+12));
      short[] after=VoiceSpellingCheck.read(test,"audit"+(k+30));
      SpeechAudio mem=new SpeechAudio();Object owner=new Object();
      mem.remember(owner,before,0,30);mem.allow(owner,5);
      Segments.Part p=new Segments.Part(after,0,after.length);
      Segments.Part joined=mem.withContext(p,10);
      require(joined!=null,"short context");
      long start=System.nanoTime();String text=e.transcribe(joined);
      double ms=(System.nanoTime()-start)/1000000.0;
      joined.erase();mem.reset();
      send(test,"bench_context",new JSONObject().put("id",k+30).put("text",text).put("ms",ms));
    }
    for(int k=1;k<=4;k++){
      short[] first=VoiceSpellingCheck.read(test,"audit"+k),end=VoiceSpellingCheck.read(test,"audit"+(k+12));
      short[] whole=Arrays.copyOf(first,first.length+2*Engine.RATE+end.length);
      System.arraycopy(end,0,whole,whole.length-end.length,end.length);
      Segments.Part p=new Segments.Part(whole,0,whole.length),shortened=SpeechAudio.trim(p);
      require(shortened!=p,"silence");
      long a=System.nanoTime();String x=e.transcribe(p);long b=System.nanoTime();String y=e.transcribe(shortened);long d=System.nanoTime();
      send(test,"bench_silence",new JSONObject().put("id",k).put("before",x).put("after",y).put("t0",(b-a)/1e6).put("t1",(d-b)/1e6));
    }
    send(test,"bench_end",vitals(c));out.putString("comparison","PASS");
  }
}
