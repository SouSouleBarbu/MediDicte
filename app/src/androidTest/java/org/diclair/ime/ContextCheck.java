package org.diclair.ime;

import android.app.Instrumentation;
import android.content.res.AssetManager;
import android.os.*;
import android.util.Base64;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/** Blinded decoding and paired rescoring on the phone. No labels or expected results are read.
 * Read the separate repetition control only after emitting the entire main run. */
final class ContextCheck {
  static BufferedReader read(AssetManager a,String name)throws IOException{
    return new BufferedReader(new InputStreamReader(a.open("ctx051/"+name),"UTF-8"),65536);
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!test.getTargetContext().getPackageName().endsWith(".verification"))throw new IllegalStateException();
    AssetManager a=test.getContext().getAssets();
    LinkedHashMap<String,SwipeModel.Pool> pools=new LinkedHashMap<>();
    long then=SystemClock.elapsedRealtime();
    try(BufferedReader raw=read(a,"all.dat")){
      for(String line;(line=raw.readLine())!=null;){
        String[] parts=line.split("\t",-1);
        StringTokenizer st=new StringTokenizer(parts[2]);
        float[] p=new float[st.countTokens()];
        try{
          for(int i=0;i<p.length;i++)p[i]=Float.parseFloat(st.nextToken());
          if(!parts[1].matches("[PS]")||p.length<6||p.length%3!=0)throw new IOException("Entrée");
          SwipeModel.Pool pool=Glide.pool(test.getTargetContext(),p,parts[1].equals("P")?
               SwipeModel.Profile.PIXEL:SwipeModel.Profile.SAMSUNG);
          if(pools.put(parts[0],pool)!=null)throw new IOException("Doublon");
        }finally{Arrays.fill(p,0);}
      }
    }
    out.putString("device",Build.MODEL);
    out.putInt("defaultMask",SwipeContext.DEFAULTS);
    out.putInt("gestures",pools.size());
    out.putLong("candidate_ms",SystemClock.elapsedRealtime()-then);
    int ranks=0;
    for(int phase=0;phase<=1;phase++){
      Set<String> seen=new HashSet<>();
      ByteArrayOutputStream data=new ByteArrayOutputStream();
      long elapsed=0;
      try(BufferedWriter writer=new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(data),"UTF-8"));
          BufferedReader contexts=read(a,phase==0?"contexts.tsv":"repetitions.tsv")){
        for(String row;(row=contexts.readLine())!=null;){
          String[] hints=row.split("\t",-1);
          String id=hints[0];
          SwipeModel.Pool p=pools.get(id);
          if(p==null||!seen.add(id)||hints.length!=(phase==0?11:3))throw new IOException("Scénario");
          for(int j=1;j<hints.length;j+=2){
            int scenario=phase==0?(j-1)/2:5;
            Set<String> voice=SwipeContext.spoken(hints[j+1]);
            for(int m=0;m<8;m++){
              long t=System.nanoTime();
              SwipeContext.Hint h=new SwipeContext.Hint(hints[j],voice,m);
              SwipeModel.Result r=Glide.rank(p,h);
              elapsed+=System.nanoTime()-t;
              if((m==0||scenario==0)&&!Arrays.equals(p.firstThree().words,r.words))throw new AssertionError(id);
              writer.write(id+"\t"+scenario+"\t"+m+"\t"+String.join(" ",r.words)+"\t"+(r.warning?1:0)+"\t"+h.kind+"\t");
              if(scenario==0&&m==0)writer.write(String.join(" ",p.words));
              writer.newLine();ranks++;
            }
          }
        }
      }
      if(seen.size()!=pools.size())throw new AssertionError("Incomplet");
      String encoded=Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP);
      int chunks=0;
      for(int start=0;start<encoded.length();start+=24000){
        Bundle b=new Bundle();
        b.putString("ctx"+phase+"_"+(chunks++),encoded.substring(start,Math.min(start+24000,encoded.length())));
        test.sendStatus(1,b);
      }
      out.putInt("chunks"+phase,chunks);
      out.putLong("rank_us"+phase,elapsed/1000);
    }
    out.putInt("ranks",ranks);
    cross(test,a,pools,out);
    out.putString("context","PASS");
  }
  private static void cross(Instrumentation test,AssetManager a,Map<String,SwipeModel.Pool> pools,Bundle out)throws Exception{
    LinkedHashMap<String,List<String[]>> groups=new LinkedHashMap<>();
    try(BufferedReader br=read(a,"cross.tsv")){
      for(String line;(line=br.readLine())!=null;){
        String[] x=line.split("\t",-1);
        groups.computeIfAbsent(x[0],k->new ArrayList<>()).add(x);
      }
    }
    int total=0;
    ByteArrayOutputStream data=new ByteArrayOutputStream();
    try(GZIPOutputStream stream=new GZIPOutputStream(data)){
      for(List<String[]> series:groups.values()){
        SwipeContext.Hint[][] hints=new SwipeContext.Hint[series.size()][8];
        for(int i=0;i<hints.length;i++){
          String[] x=series.get(i);
          Set<String> spoken=SwipeContext.spoken(x[3]);
          for(int mask=0;mask<8;mask++)hints[i][mask]=new SwipeContext.Hint(x[2],spoken,mask);
        }
        for(String[] row:series)for(String id:row[1].split(",")){
          SwipeModel.Pool p=pools.get(id);
          List<String> candidates=Arrays.asList(p.words);
          for(SwipeContext.Hint[] condition:hints)for(SwipeContext.Hint hint:condition){
            SwipeModel.Result r=Glide.rank(p,hint);
            int pos=r.words.length==0?-1:candidates.indexOf(r.words[0]);
            if(pos>=255||pos<0&&r.words.length!=0)throw new AssertionError(id);
            stream.write(pos+1);total++;
          }
        }
      }
    }
    String encoded=Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP);
    int chunks=0;
    for(int start=0;start<encoded.length();start+=24000){
      Bundle b=new Bundle();
      b.putString("cross_"+(chunks++),encoded.substring(start,Math.min(start+24000,encoded.length())));
      test.sendStatus(1,b);
    }
    out.putInt("crossRanks",total);
    out.putInt("crossChunks",chunks);
  }
}
