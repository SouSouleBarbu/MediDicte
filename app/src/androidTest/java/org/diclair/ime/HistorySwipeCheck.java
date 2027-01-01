package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.AssetManager;
import android.os.Bundle;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Frozen-history comparison. A trace is decoded once on the phone with its
 * original calibration, then the same candidates are ranked eight ways. There
 * is no simulated context, prompt-derived training, live contact or edit.
 * All predictions finish BEFORE either answer file is opened.
 */
final class HistorySwipeCheck {
  // Bit 0 Gmail, 1 WhatsApp, 2 SMS. "both" retains the original two-source meaning.
  static final String[] MODES={"base","gmail","whatsapp","both","sms","gmail_sms","whatsapp_sms","all"};
  private static final String[] DOMAINS={"courant","medical","total"};

  /** Shared condition order and missing-source controls for both replay tests. */
  static final class Conditions {
    final HistoryProfile[] profiles=new HistoryProfile[MODES.length];
    final int available;
    Conditions(HistoryProfile gmail,HistoryProfile whatsapp,HistoryProfile sms){
      HistoryProfile[] sources={gmail,whatsapp,sms};
      int used=0;
      for(int i=0;i<sources.length;i++)if(sources[i]!=null&&sources[i].size()>0)used|=1<<i;
      available=used;
      profiles[0]=HistoryProfile.empty();
      for(int m=1;m<MODES.length;m++){
        int present=m&available;
        if(present!=m){profiles[m]=profiles[present];continue;}
        int bit=Integer.highestOneBit(m);
        profiles[m]=HistoryProfile.combine(profiles[m^bit],sources[Integer.numberOfTrailingZeros(bit)]);
      }
    }
    JSONObject aliases()throws Exception{
      JSONObject obj=new JSONObject();
      for(int m=1;m<MODES.length;m++)if((m&available)!=m)obj.put(MODES[m],MODES[m&available]);
      return obj;
    }
  }

  private static void require(boolean valid){
    if(!valid)throw new AssertionError("Invalid history replay fixture or inconsistent scores");
  }
  private static BufferedReader read(InputStream input){
    return new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8),65536);
  }
  private static final class Replay {
    final boolean pixel;
    final int group; // -1 for unique traces; 0..3 for the legacy D parity check
    final String[][] words=new String[MODES.length][];
    boolean eligible;
    Replay(boolean pixel,int group){this.pixel=pixel;this.group=group;}
  }
  private static boolean sameCandidates(String[] a,String[] b){
    if(a.length!=b.length)return false;
    String[] x=a.clone(),y=b.clone();
    Arrays.sort(x);Arrays.sort(y);return Arrays.equals(x,y);
  }
  private static Replay predict(Context app,WordRules rules,HistoryProfile[] profiles,
      boolean pixel,int group,StringTokenizer points,int count) throws IOException {
    require(count>=6&&count<=15000&&count%3==0&&points.countTokens()==count);
    Replay p=new Replay(pixel,group);
    float[] xyz=new float[count];
    try{
      for(int i=0;i<count;i++){
        xyz[i]=Float.parseFloat(points.nextToken());require(Float.isFinite(xyz[i]));
      }
      String[] base=Glide.replay(app,xyz,pixel);
      String source=ContactGlide.ruleSource(xyz,rules.swipeWords,base);
      p.eligible=source.isEmpty()&&base.length>1;
      for(String w:base)if(NameSuggestions.isName(w,Collections.emptyList(),Collections.emptySet())){
        p.eligible=false;break;
      }
      for(int i=0;i<profiles.length;i++){
        String[] result=p.eligible?profiles[i].rerank(base.clone(),""):base.clone();
        require(sameCandidates(base,result));
        if(profiles[i].size()==0)require(Arrays.equals(base,result));
        p.words[i]=rules.suggestions(result,source);
        require(p.words[i].length<=3);
      }
    }finally{Arrays.fill(xyz,0f);}
    return p;
  }
  private static Map<String,Replay> decode(Context app,AssetManager assets,HistoryProfile[] profiles,
                                           boolean legacy)throws IOException{
    Map<String,Replay> predictions=new HashMap<>();
    WordRules rules=WordRules.get(app);
    try(BufferedReader br=read(assets.open(legacy?"essaiD/gestures.dat":"ctx051/all.dat"))){
      for(String line;(line=br.readLine())!=null;){
        StringTokenizer st=new StringTokenizer(line);
        String id=st.nextToken(),origin=st.nextToken();
        int group=-1,n;
        boolean pixel;
        if(legacy){
          group=Integer.parseInt(origin);require(group>=0&&group<4);
          pixel=group>=2;n=3*Integer.parseInt(st.nextToken());
        }else{
          require(origin.equals("S")||origin.equals("P"));pixel=origin.equals("P");n=st.countTokens();
        }
        Replay p=predict(app,rules,profiles,pixel,group,st,n);
        require(predictions.put(id,p)==null);
      }
    }
    require(predictions.size()==(legacy?400:717));
    return predictions;
  }
  // rank is 1-based; zero means absent, never a successful match.
  private static int rank(String[] words,String target){
    for(int i=0;i<words.length;i++)if(words[i].equals(target))return i+1;
    return 0;
  }
  private static String first(String[] words){return words.length==0?"":words[0];}
  private static final class Score {
    int n,top1,top3,gain1,loss1,gain3,loss3,changed1,changed,eligible;
    void add(Replay r,int[] ranks,int mode){
      n++;if(r.eligible)eligible++;
      int before=ranks[0],after=ranks[mode];
      if(after==1)top1++;
      if(after>0)top3++;
      if(before!=1&&after==1)gain1++;
      if(before==1&&after!=1)loss1++;
      if(before==0&&after>0)gain3++;
      if(before>0&&after==0)loss3++;
      if(!first(r.words[mode]).equals(first(r.words[0])))changed1++;
      if(!Arrays.equals(r.words[mode],r.words[0]))changed++;
    }
    JSONObject json(Score base)throws Exception{
      require(base.n==n&&base.top1+gain1-loss1==top1&&base.top3+gain3-loss3==top3);
      return new JSONObject().put("n",n).put("top1",top1).put("top3",top3)
          .put("gain1",gain1).put("loss1",loss1).put("gain3",gain3).put("loss3",loss3)
          .put("changed1",changed1).put("changed",changed).put("eligible",eligible);
    }
  }
  private static final class Group {
    final Score[][] scores=new Score[DOMAINS.length][MODES.length];
    Group(){
      for(Score[] row:scores)for(int m=0;m<row.length;m++)row[m]=new Score();
    }
    void add(Replay r,int[] ranks,int domain){
      for(int m=0;m<MODES.length;m++){
        scores[domain][m].add(r,ranks,m);
        scores[2][m].add(r,ranks,m);
      }
    }
    JSONObject json()throws Exception{
      JSONObject result=new JSONObject();
      for(int d=0;d<scores.length;d++){
        JSONObject modes=new JSONObject();
        for(int m=0;m<MODES.length;m++)modes.put(MODES[m],scores[d][m].json(scores[d][0]));
        result.put(DOMAINS[d],modes);
      }
      return result;
    }
  }
  private final Map<String,Group> groups=new LinkedHashMap<>();
  private final JSONArray rows=new JSONArray(),legacyRows=new JSONArray();
  private void update(String name,Replay p,int[] ranks,int d){
    groups.computeIfAbsent(name,k->new Group()).add(p,ranks,d);
  }
  private static int[] ranks(Replay p,String target){
    int[] ranks=new int[MODES.length];
    for(int i=0;i<ranks.length;i++)ranks[i]=rank(p.words[i],target);
    return ranks;
  }
  private static JSONObject row(Replay p,String series,String cat,int[] ranks)throws Exception{
    JSONObject rank=new JSONObject(),changed=new JSONObject(),changed1=new JSONObject();
    for(int i=0;i<MODES.length;i++){
      rank.put(MODES[i],ranks[i]);
      changed.put(MODES[i],!Arrays.equals(p.words[0],p.words[i]));
      changed1.put(MODES[i],!first(p.words[0]).equals(first(p.words[i])));
    }
    return new JSONObject().put("source",p.pixel?"Pixel":"Samsung").put("series",series)
        .put("category",cat).put("domain",cat.equals("courant")?"courant":"medical")
        .put("eligible",p.eligible).put("rank",rank).put("changed",changed).put("changed1",changed1);
  }
  private Map<String,String> scoreUnique(File root,Map<String,Replay> predictions)throws Exception{
    Map<String,String> categories=new HashMap<>();
    File gold=new File(root,"HistoryGold.tsv");
    require(gold.isFile()&&gold.length()<=100000);
    try(BufferedReader br=read(new FileInputStream(gold))){
      require(br.readLine().replace("\ufeff","").equals("id\tserie\ttelephone\tnumero\tcible\tcategorie\tpremier\tretenu"));
      for(String line;(line=br.readLine())!=null;){
        String[] f=line.split("\t",-1);require(f.length==8);
        Replay p=predictions.remove(f[0]);String series=f[1],target=f[4],cat=f[5];
        require(p!=null&&f[2].equals(p.pixel?"P":"S")&&series.matches("[ABCD]")&&!target.isEmpty()
            &&cat.matches("courant|clinique|medicament")&&f[6].matches("[01]")&&f[7].matches("[01]"));
        boolean isFirst="1".equals(f[6]),retained="1".equals(f[7]);
        int d="courant".equals(cat)?0:1;
        int[] ranks=ranks(p,target);
        rows.put(row(p,series,cat,ranks).put("first",isFirst).put("retained",retained));
        update("all",p,ranks,d);update(isFirst?"first":"retries",p,ranks,d);
        if(isFirst){
          update(p.pixel?"Pixel_first":"Samsung_first",p,ranks,d);
          if(!series.equals("A"))update("BCD_first",p,ranks,d);
        }
        if(retained)update("retained",p,ranks,d);
        if(series.equals("D")){
          String old=categories.put(target,cat);require(old==null||old.equals(cat));
          if(isFirst)update("D_first",p,ranks,d);
          if(retained)update("D_retained",p,ranks,d);
        }
      }
    }
    require(predictions.isEmpty()&&categories.size()==100&&rows.length()==717);
    require(groups.get("first").scores[0][0].n==311&&groups.get("first").scores[1][0].n==324
        &&groups.get("retries").scores[2][0].n==82&&groups.get("retained").scores[2][0].n==635
        &&groups.get("BCD_first").scores[2][0].n==500&&groups.get("D_first").scores[2][0].n==200
        &&groups.get("D_retained").scores[2][0].n==200);
    return categories;
  }
  private void scoreLegacy(AssetManager assets,Map<String,Replay> predictions,
                           Map<String,String> categories)throws Exception{
    // Same 400 presentations and parity reference as ReplayCheck. First and
    // retained rows overlap, so they are excluded from the unique-trace scores.
    int[] counts=new int[4],correct=new int[4];
    try(BufferedReader br=read(assets.open("essaiD/results.txt"))){
      for(String line;(line=br.readLine())!=null;){
        String[] f=line.split(" ");require(f.length==3);
        Replay p=predictions.remove(f[0]);String cat=categories.get(f[1]);
        require(p!=null&&cat!=null&&first(p.words[0]).equals(f[2]));
        int[] ranks=ranks(p,f[1]);
        int d="courant".equals(cat)?0:1;
        counts[p.group]++;if(ranks[0]==1)correct[p.group]++;
        boolean isFirst=p.group%2==0;
        legacyRows.put(row(p,"D",cat,ranks).put("subset",isFirst?"first":"retained"));
        update("D_400",p,ranks,d);update(isFirst?"D_400_first":"D_400_retained",p,ranks,d);
      }
    }
    require(predictions.isEmpty()&&Arrays.equals(counts,new int[]{100,100,100,100})
        &&Arrays.equals(correct,new int[]{79,87,85,91}));
  }
  static void run(Instrumentation test,Bundle out,HistoryProfile gmail,HistoryProfile whatsapp,
                  HistoryProfile sms)throws Exception{
    Context app=test.getTargetContext();AssetManager a=test.getContext().getAssets();
    require("org.diclair.ime.verification".equals(app.getPackageName()));
    File root=app.getExternalFilesDir(null);require(root!=null);
    // This runner may precede the voice decoder that normally loads the drug guard.
    require(!PharmaLexicon.medicines(app).isEmpty());
    Conditions conditions=new Conditions(gmail,whatsapp,sms);
    HistoryProfile[] profiles=conditions.profiles;
    JSONObject sizes=new JSONObject();
    for(int i=0;i<profiles.length;i++)sizes.put(MODES[i],profiles[i].size());
    Map<String,Replay> all=decode(app,a,profiles,false);
    Map<String,Replay> legacy=decode(app,a,profiles,true);
    for(int i=0;i<profiles.length;i++)require(sizes.getInt(MODES[i])==profiles[i].size());
    // Missing-source profiles were independently replayed on the same candidates.
    for(Map<String,Replay> batch:Arrays.asList(all,legacy))
      for(Replay p:batch.values())for(int i=1;i<profiles.length;i++)
        require(Arrays.equals(p.words[i],p.words[i&conditions.available]));
    HistorySwipeCheck check=new HistorySwipeCheck();
    Map<String,String> categories=check.scoreUnique(root,all);
    check.scoreLegacy(a,legacy,categories);
    JSONObject scores=new JSONObject();
    for(Map.Entry<String,Group> e:check.groups.entrySet())scores.put(e.getKey(),e.getValue().json());
    JSONObject report=new JSONObject().put("sizes",sizes).put("scores",scores).put("aliases",conditions.aliases())
        .put("rows",check.rows).put("legacyRows",check.legacyRows);
    try(FileOutputStream dst=new FileOutputStream(new File(root,"HistorySwipe.json"))){
      dst.write(report.toString().getBytes(StandardCharsets.UTF_8));dst.getFD().sync();
    }
    out.putString("history_swipe","PASS");
  }
}
