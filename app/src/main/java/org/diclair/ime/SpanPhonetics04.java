package org.diclair.ime;

import android.content.Context;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Phonetic candidates. No reference, previous dictation, label, title or device input.
 * The two flags independently control additional spans and contextual ranking. */
final class SpanPhonetics04 {
 static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+");
 static final Pattern LOCK=Pattern.compile("\\b(?:aucun\\w*|non|ni|ne|pas|sans|avec|jamais|absence|positif\\w*|negati\\w*|droit\\w*|gauche\\w*|bilateral\\w*|hypo|hyper|normal\\w*|zero|une?|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingts?|trente|quarante|cinquante|soixante|cents?|mille|demi\\w*|quart|mg|ml|ug|kg|ui|mcg|mm|cm|mmol|mol|bpm|mmhg|doses?|dosage|fois|jours?|heures?|semaines?|mois|an[s]?|matin|soir|grammes?|milligrammes?|microgrammes?|litres?|millilitres?)\\b");
 static final Pattern PERSON=Pattern.compile("\\b(?:mr?|mme|mlle|nom|prenom|appelle[e]?|adresse|rue|chez|monsieur|madame|dr|pr|docteur|professeur)$");
 static final Pattern SPACE=Pattern.compile("(?:[\\p{Zs}\\t]+|[-‐‑])");
 static final class Word {
  int a,b;String key;boolean safe,unknown;
 }
 static final class Term {
  String name,key,sound;boolean drug;
 }
 static final class Pick{
  int a,b,weight,n,context,cost; String to,source;
  Pick(int a,int b,String to,int weight,String source,int n,int context,int cost){
   this.a=a;this.b=b;this.to=to;this.weight=weight;this.source=source;this.n=n;this.context=context;this.cost=cost;
  }
  String replace(String text){return text.substring(0,a)+to+text.substring(b);}
  JSONObject json(String text)throws Exception{
   return new JSONObject().put("a",a).put("b",b).put("from",text.substring(a,b)).put("to",to).put("source",source).put("terms",n).put("cue",context).put("distance",cost).put("rank",weight);
  }
 }
 final MedicalSoundCheck old;
 final ClinicalContext04 ctx;
 final Set<String> known;
 final Map<String,List<Term>> index=new HashMap<>();
 final Set<String> added=new HashSet<>();
 SpanPhonetics04(Context c){
  old=new MedicalSoundCheck(c);ctx=new ClinicalContext04(c);known=old.known;
  for(String name:PharmaLexicon.phrases(c).keySet())add(name,true);
  for(Map.Entry<String,Float> p:PharmaLexicon.plumed(c).entrySet())add(p.getKey(),p.getValue()>1f);
 }
 static String sound(String key){return MedicalSoundCheck.code(key);}
 static String bucket(String s,int diff){return s.substring(s.length()-2)+(s.length()+diff);}
 void add(String word,boolean drug){
  if(word.length()<7||word.length()>30||!WORD.matcher(word).matches())return;
  String k=PharmaCatalog.key(word);
  if(!added.add(k)||(!drug&&PharmaLexicon.isDrug(k))||LOCK.matcher(k).find())return;
  String code=sound(k);if(code.length()<5)return;
  Term t=new Term();t.name=word;t.key=k;t.sound=code;t.drug=drug;
  index.computeIfAbsent(bucket(code,0),x->new ArrayList<>()).add(t);
 }
 static boolean edge(String text,int i){
  return i>=0&&i<text.length()&&(Character.isDigit(text.charAt(i))||"@+-‐‑/%−".indexOf(text.charAt(i))>=0);
 }
 static boolean pair(char a,char b,String pool){return pool.indexOf(a)>=0&&pool.indexOf(b)>=0;}
 static int distance(String a,String b){
  int[] d=new int[b.length()+1];for(int j=0;j<=b.length();j++)d[j]=j*10;
  for(int i=1;i<=a.length();i++){
   int diag=d[0];d[0]=10*i;
   for(int j=1;j<=b.length();j++){
    int tmp=d[j];char x=a.charAt(i-1),y=b.charAt(j-1);
    int fee=x==y?0:pair(x,y,"aeiouyAEONUW")||pair(x,y,"pb")||pair(x,y,"dt")||pair(x,y,"kg")||pair(x,y,"fv")||pair(x,y,"sz")||pair(x,y,"mn")?5:10;
    d[j]=Math.min(diag+fee,10+Math.min(d[j-1],tmp));diag=tmp;
   }
  }
  return d[b.length()];
 }
 static List<Word> words(String text,Set<String> known){
  List<Word> ws=new ArrayList<>();Matcher m=WORD.matcher(text);
  while(m.find()){
   Word w=new Word(); w.a=m.start();w.b=m.end();String raw=m.group();w.key=PharmaCatalog.key(raw);
   w.safe=w.key.length()>=2&&w.key.length()<=30&&!LOCK.matcher(w.key).find()
     &&!PharmaLexicon.isDrug(raw)&&!raw.equals(raw.toUpperCase(Locale.FRANCE))&&!PERSON.matcher(PharmaCatalog.key(text.substring(Math.max(0,w.a-48),w.a))).find();
   w.unknown=!known.contains(w.key)&&w.key.length()>=4;ws.add(w);
  }
  return ws;
 }
 // Recover the full original word boundaries of one earlier suggestion.
 static Pick legacy(String raw,String opt,int order){
  int a=0,q=0;
  while(a<Math.min(raw.length(),opt.length())&&raw.charAt(a)==opt.charAt(a))a++;
  while(a>0&&Character.isLetter(raw.charAt(a-1)))a--;
  while(q<Math.min(raw.length(),opt.length())-a&&raw.charAt(raw.length()-1-q)==opt.charAt(opt.length()-1-q))q++;
  while(q>0&&Character.isLetter(raw.charAt(raw.length()-q)))q--;
  int b=raw.length()-q;String to=opt.substring(a,opt.length()-q);
  Pick p=new Pick(a,b,to,75-order*4,"legacy",raw.substring(a,b).split(" +").length,0,-1);
  if(!p.replace(raw).equals(opt))throw new AssertionError();
  return p;
 }
 // A singular noun must not displace a plural form following an explicit plural determiner.
 static final Pattern PLURAL=Pattern.compile("\\b(?:les|des|mes|tes|ses|nos|vos|leurs|ces|plusieurs|certains|certaines)$");
 static boolean agreement(String text,int a,int b,String to){
  String before=PharmaCatalog.key(text.substring(Math.max(0,a-32),a));
  return !PLURAL.matcher(before).find()||!PharmaCatalog.key(text.substring(a,b)).endsWith("s")||PharmaCatalog.key(to).matches(".*[sxz]$");
 }
 static final Pattern DET=Pattern.compile("\\b(?:de|par|avec|sous|et|ou|pour|sur|dans|sans)$");
 static void put(Map<String,Pick> all,String text,Pick p){
  String key=p.replace(text);
  if(!text.equals(key)&&(!all.containsKey(key)||all.get(key).weight<p.weight))all.put(key,p);
 }
 List<Pick> propose(String text,boolean multi,boolean contextual){
  Map<String,Pick> picks=new HashMap<>();
  if(text.length()>32768||text.contains("@")||text.contains("://"))return Collections.emptyList();
  int rank=0;
  for(String y:old.propose(text)){
   Pick p=legacy(text,y,rank++);
   if(contextual){
    boolean drug=PharmaLexicon.isDrug(p.to);
    int cue=ctx.score(text,p.a,p.b,p.to,drug);
    if(cue<0||drug&&cue==0||!agreement(text,p.a,p.b,p.to))continue;
    p.context=cue;p.weight+=cue*6;
   }
   put(picks,text,p);
  }
  {
   List<Word> ws=words(text,known);
   for(int i=0;i<ws.size();i++){
    Word first=ws.get(i);if(!first.safe)continue;
    String key="";int unknown=0;boolean hasUnknown=false;
    for(int j=i;j<ws.size()&&j<i+(multi?3:1);j++){
     Word w=ws.get(j);
     if(!w.safe||(j>i&&(!SPACE.matcher(text.substring(ws.get(j-1).b,w.a)).matches()||Character.isUpperCase(text.charAt(w.a)))))break;
     key+=w.key;
     if(w.unknown){unknown++;hasUnknown=true;}
     int len=j-i+1;
     if(!hasUnknown||key.length()<7||key.length()>30)continue;
     int a=first.a,b=w.b;
     if(edge(text,a-1)||edge(text,b)||PharmaLexicon.isDrug(text.substring(a,b)))continue;
     // Optional recovery of a fused article on the left. Retain the actual letters.
     boolean det=len>1&&first.unknown&&first.key.length()>=5&&first.key.matches("l[ae].*")&&
       DET.matcher(PharmaCatalog.key(text.substring(Math.max(0,a-26),a))).find();
     for(int off=0;off<=(det?2:0);off+=2){
     String compact=key.substring(off);
     if(compact.length()<7)continue;
     String code=sound(compact);
     if(code.length()<5)continue;
     for(int shift=-1;shift<=1;shift++){
      for(Term t:index.getOrDefault(bucket(code,shift),Collections.emptyList())){
       if(Math.abs(t.key.length()-compact.length())>2)continue;
       int d=distance(code,t.sound);
       if(d>(code.length()>=8?15:10))continue;
       int ortho=distance(compact,t.key);if(ortho>Math.min(30,compact.length()*3))continue;
       // A segment that is already an equally good match cannot absorb a neighbour.
       if(len>1){
        boolean swallow=false;
        for(int z=i;z<=j;z++)if(ws.get(z).unknown&&distance(sound(ws.get(z).key),t.sound)<=d){swallow=true;break;}
        if(swallow)continue;
       }
       // All arms retrieve the same single-word candidates. Without added context,
       // only the previous single-word admissions are retained.
       if(len==1&&!contextual)continue;
       int cue=contextual?ctx.score(text,a,b,t.name,t.drug):0;
       if(contextual&&!agreement(text,a,b,t.name))continue;
       if(off>0&&(!t.drug||cue<2||d>5||!t.sound.substring(0,1).equals(code.substring(0,1))))continue;
       if(contextual){
        if(cue<(t.drug?2:1)||cue==1&&d>5||cue<2&&t.sound.charAt(0)!=code.charAt(0))continue;
        if(!t.drug&&cue<3&&code.charAt(0)!=t.sound.charAt(0)&&d<10)continue;
       }else{
        // Multi alone is deliberately conservative, independent of domain.
        if(d>5||ortho>15||t.sound.charAt(0)!=code.charAt(0)||t.key.length()<8)continue;
       }
       if(len==1&&key.equals(t.key))continue;
       String to=t.name;
       if(off>0)to=text.substring(a,a+off)+" "+to;else if(Character.isUpperCase(text.charAt(a)))to=Character.toUpperCase(to.charAt(0))+to.substring(1);
       int weight=82+cue*7-d-ortho/3-(len==1?4:0)-(unknown-1)*2+(t.drug&&len>1&&cue>=2&&d<=5?10:0);
       put(picks,text,new Pick(a,b,to,weight,off!=0?"article":len==1?"single":"span",len,cue,d));
       }
      }
     }
    }
   }
  }
  List<Pick> out=new ArrayList<>(picks.values());
  out.sort(Comparator.comparingInt((Pick p)->-p.weight).thenComparingInt(p->p.a).thenComparing(p->p.to));
  return out;
 }
}
