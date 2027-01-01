package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

/** Isolated, in-memory replay. No individual message, context or prediction is logged. */
final class AdaptiveCheck {
  private static void require(boolean ok){if(!ok)throw new AssertionError();}
  private static HistoryProfile profile(File root,String name)throws IOException{
    try(InputStream f=new FileInputStream(new File(root,name+".hist"))){return HistoryProfile.read(f);}
  }
  private static int rank(String[] words,String target){
    for(int i=0;i<Math.min(3,words.length);i++)
      if(NextPositions.key(words[i]).equals(target))return i+1;
    return 4;
  }
  private static final String[] MODES={"base","prudent","priority","adaptive"};
  private final Map<String,Row> rows=new LinkedHashMap<>();
  private NextWords model;
  private HistoryProfile limited,all;
  private static final class Row {
    int n,priority,changed,started,finished,matched,atStart;
    long elapsed;
    final int[][] hits=new int[4][6];
    void add(String target,String[][] variants,boolean priorityFirst,long ns){
      n++; if(priorityFirst)priority++;
      if(!Arrays.equals(variants[1],variants[3]))changed++;
      elapsed+=ns;
      int original=rank(variants[1],target);
      for(int i=0;i<4;i++){
        int r=rank(variants[i],target);
        int[] h=hits[i];
        if(r==1)h[0]++;
        if(r<=3)h[1]++;
        if(original!=1&&r==1)h[2]++;
        if(original==1&&r!=1)h[3]++;
        if(original>3&&r<=3)h[4]++;
        if(original<=3&&r>3)h[5]++;
      }
    }
    JSONObject json()throws Exception{
      JSONObject j=new JSONObject().put("n",n).put("priorityCount",priority).put("changed",changed)
          .put("adaptiveUs",elapsed/Math.max(1,n)/1000).put("texts",started).put("switchedTexts",matched)
          .put("endedCorrect",finished).put("startedCorrect",atStart);
      for(int i=0;i<4;i++){
        int[] h=hits[i];
        j.put(MODES[i],new JSONObject().put("one",h[0]).put("three",h[1]).put("win",h[2])
          .put("loss",h[3]).put("win3",h[4]).put("loss3",h[5]));
      }
      return j;
    }
  }
  private Row row(String name){return rows.computeIfAbsent(name,k->new Row());}
  private boolean measure(HistoryProfile p,String left,String target,Row dest){
    List<String> none=Collections.emptyList();
    String[][] variants=new String[4][];
    variants[0]=model.predict(left);
    variants[1]=p.next(model,left,none,NextMode.PRUDENT);
    variants[2]=p.next(model,left,none,NextMode.PRIORITY);
    long start=System.nanoTime();
    variants[3]=p.next(model,left,none,NextMode.ADAPTIVE);
    long elapsed=System.nanoTime()-start;
    boolean priority=NextMode.ADAPTIVE.prioritize(left);
    require(Arrays.equals(variants[priority?2:1],variants[3]));
    dest.add(target,variants,priority,elapsed);
    return priority;
  }
  private void evaluate(String name,String text,HistoryProfile p){
    Row dest=row(name);
    dest.started++;
    NextPositions.each(text,(left,target)->measure(p,left,target,dest));
  }
  private void both(String label,String text){
    String[] parts=text.split("<<>>",-1);require(parts.length==2);
    int[] count={0,0};
    NextPositions.each(parts[0].trim(),(left,target)->count[0]++);
    String joined=parts[0].trim()+" "+parts[1].trim();
    Row first=row("first"+label.charAt(0)),second=row("second"+label.charAt(1));
    first.started++;second.started++;
    boolean desired=label.charAt(1)=='C';
    boolean[] switched={false},last={false};
    NextPositions.each(joined,(left,target)->{
      int i=count[1]++;
      if(i<count[0]){last[0]=measure(all,left,target,first);return;}
      boolean value=measure(all,left,target,second);
      if(i==count[0]&&value==desired)second.atStart++;
      if(last[0]!=value&&value==desired)switched[0]=true;
      last[0]=value;
    });
    require(count[0]>0&&count[1]>count[0]);
    if(last[0]==desired)second.finished++;
    if(switched[0])second.matched++;
  }
  static void run(Instrumentation test,Bundle out,String key)throws Exception{
    Context app=test.getTargetContext();
    require(app.getPackageName().equals("org.diclair.ime.verification"));
    File f=app.getExternalFilesDir(null);require(f!=null);
    out.putString("phase","modes");
    NextMode old=HistoryStore.mode(app);
    try{
      for(NextMode m:NextMode.values()){
        HistoryStore.mode(app,m);require(HistoryStore.mode(app)==m);
      }
    } finally {HistoryStore.mode(app,old);}
    out.putString("phase","profiles");
    PharmaLexicon.medicines(app);
    AdaptiveCheck check=new AdaptiveCheck();
    try(InputStream src=app.getAssets().open("glide/next.tsv")){check.model=new NextWords(src);}
    HistoryProfile wa=profile(f,"WhatsApp"),train=profile(f,"SMS-Train"),sms=profile(f,"Sms");
    check.limited=HistoryProfile.combine(wa,train);
    check.all=HistoryProfile.combine(wa,sms);
    JSONObject meta=new JSONObject().put("wa",wa.messages).put("sms",sms.messages).put("train",train.messages);
    out.putString("phase","bank");
    byte[] data=Files.readAllBytes(new File(f,"bank.gcm").toPath());
    Cipher gcm=Cipher.getInstance("AES/GCM/NoPadding");
    gcm.init(Cipher.DECRYPT_MODE,new SecretKeySpec(Base64.getDecoder().decode(key),"AES"),new GCMParameterSpec(128,data,0,12));
    byte[] bank=gcm.doFinal(data,12,data.length-12);
    try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(bank))){
      require(d.readInt()==0x4e583136);
      int n=d.readInt();require(n>0&&n<=250000);
      String[] groups={"sms","refC","refM"};
      for(int i=0;i<n;i++){
        int domain=d.readUnsignedByte();
        out.putString("phase",groups[domain]);
        check.evaluate(groups[domain],d.readUTF(),domain==0?check.limited:check.all);
      }
      require(d.read()==-1);
    }finally{Arrays.fill(bank,(byte)0);}
    out.putString("phase","blind");
    for(String line:Files.readAllLines(new File(f,"blind.tsv").toPath(),StandardCharsets.UTF_8)){
      if(line.isEmpty())continue;
      String[] fields=line.split("\t",-1);
      require(fields.length==2&&fields[0].matches("C|M|CM|MC"));
      if(fields[0].length()==1)check.evaluate("blind"+fields[0],fields[1],check.all);
      else check.both(fields[0],fields[1]);
    }
    out.putString("phase","scores");
    JSONObject results=new JSONObject();
    for(Map.Entry<String,Row> e:check.rows.entrySet())results.put(e.getKey(),e.getValue().json());
    Files.write(new File(f,"NextScores.json").toPath(),new JSONObject().put("meta",meta).put("groups",results)
        .toString().getBytes(StandardCharsets.UTF_8));
    out.putString("phase","complete");
  }
}
