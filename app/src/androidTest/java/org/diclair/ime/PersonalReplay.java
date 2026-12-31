package org.diclair.ime;

import android.app.Instrumentation;
import android.content.res.AssetManager;
import android.os.Bundle;
import java.io.*;
import java.util.*;

/**
 * Private gesture fixtures for the isolated instrumentation APK only.
 * The prompts stand in for explicit selections. No field, live profile or journal is opened.
 * Decoder input is the original trace and its device profile, without simulated context.
 */
final class PersonalReplay {
  private static final String DIR="personalReplay";
  private static final int NO_CONTEXT=0;
  private static void require(boolean valid) {
    if(!valid)throw new AssertionError("Invalid personal replay or unexpected baseline");
  }
  private static BufferedReader read(AssetManager assets,String file) throws IOException {
    return new BufferedReader(new InputStreamReader(assets.open(DIR+"/"+file+".tsv"),"UTF-8"),65536);
  }
  private static final class Sample {
    final String id,series;
    final boolean pixel,first,retained,medical;
    float[] points;
    String[] base;
    Sample(String[] f) {
      require(f.length==6);
      id=f[0];pixel="P".equals(f[1]);series=f[2];
      first="1".equals(f[3]);retained="1".equals(f[4]);medical=!"courant".equals(f[5]);
    }
  }
  private static List<Sample> select(Collection<Sample> all,boolean pixel,String series,String kind) {
    List<Sample> selected=new ArrayList<>();
    for(Sample s:all) {
      if(s.pixel!=pixel||!series.contains(s.series))continue;
      if("first".equals(kind)?s.first:"retained".equals(kind)?s.retained:!s.first)selected.add(s);
    }
    return selected;
  }
  private static int position(String[] words,String target) {
    return Arrays.asList(words).indexOf(target);
  }
  private static final class Score {
    int n,base1,rank1,gain,loss,base3,rank3,changed,seen;
    void add(String[] before,String[] after,String word,boolean known) {
      int i=position(before,word),j=position(after,word);
      n++;
      if(i==0)base1++;
      if(j==0)rank1++;
      if(i!=0&&j==0)gain++;
      if(i==0&&j!=0)loss++;
      if(i>=0&&i<3)base3++;
      if(j>=0&&j<3)rank3++;
      if(after.length>0&&!after[0].equals(before[0]))changed++;
      if(known)seen++;
    }
    @Override public String toString() {
      return n+","+base1+","+rank1+","+gain+","+loss+","+base3+","+rank3+","+changed+","+seen;
    }
  }
  private static final class Trial {
    final Set<String> trainingIds=new HashSet<>(),trainingWords=new HashSet<>(),learned=new HashSet<>();
    final PersonalRanker ranker;
    Trial(String name,List<Sample> training,Map<String,String> labels,Bundle out) throws IOException {
      PersonalRanker temp=new PersonalRanker();
      int eligible=0,accepted=0,medical=0;
      for(Sample s:training) {
        String target=labels.get(s.id);
        require(trainingIds.add(s.id)&&trainingWords.add(target));
        int pos=position(s.base,target);
        // Simulate only an explicit tap on a visible second or third choice.
        if(pos!=1&&pos!=2)continue;
        eligible++;
        if(temp.learn(s.points,s.base.clone(),target,NO_CONTEXT)) {
          accepted++;
          if(s.medical)medical++;
          learned.add(target);
        }
      }
      // Exercise the real serialization path, without persisting any private examples.
      byte[] bytes=temp.encode();
      try {ranker=PersonalRanker.decode(bytes);} finally {Arrays.fill(bytes,(byte)0);}
      require(temp.size()==ranker.size());
      out.putString("perso_train_"+name,
          training.size()+","+eligible+","+accepted+","+(accepted-medical)+","+medical+","+ranker.size());
    }
    Score test(String name,List<Sample> samples,Map<String,String> labels,Bundle out) {
      List<String[]> predicted=new ArrayList<>();
      int beforeSize=ranker.size();
      boolean exact="exact_control".equals(name);
      for(Sample s:samples) {
        require(trainingIds.contains(s.id)==exact);
        String[] input=s.base.clone();
        String[] result=ranker.rank(s.points,input,NO_CONTEXT);
        require(Arrays.equals(input,s.base)&&result.length==input.length);
        // A no-op rank returns its input by reference. Never sort that live array.
        String[] originalSet=input.clone(),resultSet=result.clone();
        Arrays.sort(originalSet);Arrays.sort(resultSet);
        require(Arrays.equals(originalSet,resultSet));
        predicted.add(result);
      }
      require(ranker.size()==beforeSize);
      // No test prompt is passed to the ranker or used to select the replay rows.
      Score total=new Score(),general=new Score(),medical=new Score();
      Score seen=new Score(),unseen=new Score();
      int intersect=0;
      for(int k=0;k<samples.size();k++) {
        Sample s=samples.get(k);
        String target=labels.get(s.id);
        if(trainingWords.contains(target))intersect++;
        boolean known=learned.contains(target);
        String[] after=predicted.get(k);
        total.add(s.base,after,target,known);
        (s.medical?medical:general).add(s.base,after,target,known);
        (known?seen:unseen).add(s.base,after,target,known);
      }
      if(name.startsWith("D_"))require(intersect==0);
      out.putString("perso_"+name,"all="+total+";courant="+general+";medical="+medical
          +";learned="+seen+";other="+unseen+";shared="+intersect);
      return total;
    }
  }
  static void run(Instrumentation test,Bundle out) throws Exception {
    AssetManager assets=test.getContext().getAssets();
    String[] available=assets.list(DIR);
    if(available==null||available.length==0) {
      out.putString("perso_replay","SKIP_PRIVATE_FIXTURES");return;
    }
    Map<String,Sample> samples=new LinkedHashMap<>();
    try {
      try(BufferedReader br=read(assets,"groups")) {
        for(String line;(line=br.readLine())!=null;) {
          Sample s=new Sample(line.split("\\t"));
          require(samples.put(s.id,s)==null);
        }
      }
      require(samples.size()==576);
      try(BufferedReader br=read(assets,"gestures")) {
        for(String line;(line=br.readLine())!=null;) {
          StringTokenizer st=new StringTokenizer(line);
          Sample s=samples.get(st.nextToken());
          int n=Integer.parseInt(st.nextToken());
          require(s!=null&&s.points==null&&n>=2&&n<=4000);
          s.points=new float[n*3];
          for(int j=0;j<s.points.length;j++)s.points[j]=Float.parseFloat(st.nextToken());
          require(!st.hasMoreTokens());
          s.base=Glide.replay(test.getTargetContext(),s.points,s.pixel);
        }
      }
      for(Sample s:samples.values())require(s.base!=null);
      Map<String,String> labels=new HashMap<>();
      try(BufferedReader br=read(assets,"gold")) {
        for(String line;(line=br.readLine())!=null;) {
          String[] f=line.split("\\t");
          require(f.length==2&&labels.put(f[0],f[1])==null);
        }
      }
      require(labels.keySet().equals(samples.keySet()));
      out.putString("perso_train_columns","n,eligible,accepted,courant,medical,size");
      out.putString("perso_columns","n,base1,rank1,gain,loss,base3,rank3,changed,seen");
      Collection<Sample> all=samples.values();
      List<Sample> bc=select(all,true,"BC","first");
      List<Sample> pixel=select(all,true,"BCD","first");
      List<Sample> samsung=select(all,false,"BCD","first");
      require(bc.size()==150&&pixel.size()==250&&samsung.size()==250);
      // Main holdout. Neither the target names nor any example from D has been learned.
      Trial held=new Trial("BC",bc,labels,out);
      Score first=held.test("D_first",select(all,true,"D","first"),labels,out);
      Score retained=held.test("D_retained",select(all,true,"D","retained"),labels,out);
      Score retries=held.test("D_retries",select(all,true,"D","retries"),labels,out);
      require(first.n==100&&first.base1==85&&first.base3==93);
      require(retained.n==100&&retained.base1==91&&retained.base3==98&&retries.n==13);
      // Repeated prompts on different, real Pixel traces. The old A layout differs from B.
      Trial older=new Trial("A",select(all,true,"A","first"),labels,out);
      require(older.test("A_to_B",select(all,true,"B","first"),labels,out).n==100);
      Trial repeated=new Trial("P",pixel,labels,out);
      require(repeated.test("P_retries",select(all,true,"BCD","retries"),labels,out).n==41);
      // Separate cross-device transfer experiment. No Samsung sample enters the main trials.
      Trial transfer=new Trial("S",samsung,labels,out);
      transfer.test("S_to_P",pixel,labels,out);
      // Positive control only. These gestures are identical to the training set.
      Score exact=repeated.test("exact_control",pixel,labels,out);
      require(exact.gain>0&&exact.loss==0);
      out.putString("perso_replay","PASS");
    } finally {
      for(Sample s:samples.values())if(s.points!=null)Arrays.fill(s.points,0);
    }
  }
}
