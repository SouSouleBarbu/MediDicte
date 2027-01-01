package org.diclair.ime;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Experimental French phonetic retrieval. No training prompts or expected answers.
 * Suggestions are individual alternatives for review, never silent drug changes. */
final class MedicalSoundCheck {
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+");
  private static final Pattern RX=Pattern.compile("\\b(?:ordonnances?|renouvel\\w*|medicaments?|traitements?|prescri\\w*|prescrit\\w*|comprime\\w*|gelule\\w*|posolog\\w*|doses?|injections?|ampoules?|prise[s]?|antibiotiqu\\w*|anticoagul\\w*|sous|allerg\\w*|administr\\w*|microgramme\\w*|milligramme\\w*|mg|ml|mcg)\\b");
  private static final Pattern CLINICAL=Pattern.compile("\\b(?:consult\\w*|auscult\\w*|examen\\w*|symptom\\w*|cliniqu\\w*|diagnost\\w*|hospital\\w*|radiolog\\w*|biolog\\w*|analy\\w*|patholog\\w*|inflamm\\w*|infect\\w*|biopsi\\w*|echo\\w*|scann\\w*|anteced\\w*|medic\\w*|chirurg\\w*|patient\\w*)\\b");
  private static final Pattern PERSON=Pattern.compile("\\b(?:m|mme|dr|pr|mlle|nom|prenom|chez|appele|appelee|madame|monsieur|docteur|professeur)$");
  private static final String[] PAIRS={"bp","dt","kg","fv","sz","Cj","mn","rl"};
  private final Context context;
  private final Set<String> known=new HashSet<>();
  private final Map<Integer,List<Entry>> index=new HashMap<>();
  private static final class Entry {
    final String word,code;
    final boolean drug,base;
    Entry(String word,String code,boolean drug,boolean base){
      this.word=word;this.code=code;this.drug=drug;this.base=base;
    }
  }
  MedicalSoundCheck(Context c){
    context=c.getApplicationContext();
    PharmaLexicon.prepareRules(c);
    for(String w:PharmaLexicon.phrases(c).keySet())add(w,true,true);
    for(Map.Entry<String,Float> p:PharmaLexicon.plumed(c).entrySet())
      add(p.getKey(),p.getValue()>1f,false);
    // Filtering the general vocabulary prevents overcorrection of familiar words.
    try(BufferedReader br=new BufferedReader(new InputStreamReader(
        c.getAssets().open("glide/lex.tsv"),StandardCharsets.UTF_8))){
      String line;
      while((line=br.readLine())!=null){
        int tab=line.indexOf('\t');
        if(tab>=7)known.add(PharmaCatalog.key(line.substring(0,tab)));
      }
    }catch(IOException e){throw new IllegalStateException("Lexique français absent",e);}
  }
  private void add(String word,boolean drug,boolean base){
    if(word.length()<7||word.length()>30||!WORD.matcher(word).matches())return;
    String k=PharmaCatalog.key(word);
    if(!known.add(k)||(!drug&&PharmaLexicon.isDrug(k)))return;
    String sound=code(k);
    if(sound.length()<5)return;
    index.computeIfAbsent(bucket(sound,0),x->new ArrayList<>()).add(new Entry(word,sound,drug,base));
  }
  private static int bucket(String s,int shift){return 64*s.charAt(0)+s.length()+shift;}
  private static boolean vowel(char c){return "aeiouyAEONUW".indexOf(c)>=0;}
  static String code(String k){
    String s=k.replace('y','i').replace("ph","f").replace("th","t")
        .replace("qu","k").replace("ck","k").replace("sch","ch").replace("sh","ch")
        .replace("ch","C").replace("gn","G").replace("gu","g")
        .replace("ce","se").replace("ci","si").replace('c','k')
        .replace("ge","je").replace("gi","ji").replace("x","ks")
        .replace("eau","o").replace("au","o").replace("ou","U")
        .replace("oi","Wa").replace("ai","e").replace("ei","e").replace("eu","E");
    StringBuilder b=new StringBuilder();
    for(int i=0;i<s.length();i++){
      char a=s.charAt(i),next=i+1<s.length()?s.charAt(i+1):0;
      if(a=='e'&&i==s.length()-1)break;
      if((next=='n'||next=='m')&&(i+2>=s.length()||
          (!vowel(s.charAt(i+2))&&s.charAt(i+2)!=next))&&"aieo".indexOf(a)>=0){
        a=a=='o'?'O':a=='i'?'N':'A';i++;
      }
      if(a=='s'&&i>0&&vowel(s.charAt(i-1))&&vowel(next))a='z';
      if(b.length()==0||b.charAt(b.length()-1)!=a)b.append(a);
    }
    return b.toString();
  }
  private static int substitute(char a,char b){
    if(a==b)return 0;
    if(vowel(a)&&vowel(b))return 5;
    for(String group:PAIRS)
      if(group.indexOf(a)>=0&&group.indexOf(b)>=0)return 5;
    return 10;
  }
  private static int distance(String a,String b){
    int[] d=new int[b.length()+1];
    for(int i=0;i<d.length;i++)d[i]=i*10;
    for(int i=1;i<=a.length();i++){
      int corner=d[0];d[0]=10*i;
      for(int j=1;j<d.length;j++){
        int old=d[j];
        d[j]=Math.min(10+Math.min(d[j-1],old),corner+substitute(a.charAt(i-1),b.charAt(j-1)));
        corner=old;
      }
    }
    return d[b.length()];
  }
  private static boolean linked(String text,int i){
    return i>=0&&i<text.length()&&("+-/−".indexOf(text.charAt(i))>=0||Character.isDigit(text.charAt(i)));
  }
  private static boolean protectedSpan(String text,int a,int b){
    if(linked(text,a-1)||linked(text,b)||PERSON.matcher(PharmaCatalog.key(text.substring(Math.max(0,a-40),a))).find())return true;
    if(PharmaLexicon.isDrug(text.substring(a,b)))return true;
    Matcher m=WORD.matcher(text.substring(a,b));
    while(m.find())if(PharmaLexicon.isDrug(m.group()))return true;
    return false;
  }
  private static String replace(String text,int a,int b,String to){
    if(Character.isUpperCase(text.charAt(a)))to=Character.toUpperCase(to.charAt(0))+to.substring(1);
    return text.substring(0,a)+to+text.substring(b);
  }
  List<String> propose(String text){
    if(text==null||text.isEmpty()||text.length()>32768||text.contains("@")||text.contains("://"))
      return Collections.emptyList();
    Map<String,Integer> scores=new HashMap<>();
    // Only the existing guarded confusion index may propose a multiword change.
    PharmaLexicon.Review r=PharmaLexicon.review(context,text,Collections.emptyList(),true,true);
    if(r!=null&&!protectedSpan(text,r.start,r.end)&&
        !(WORD.matcher(r.original).matches()&&known.contains(PharmaCatalog.key(r.original)))){
      int rank=0;
      for(String option:r.options)scores.put(replace(text,r.start,r.end,option),rank++);
    }
    Matcher words=WORD.matcher(text);
    while(words.find()){
      int a=words.start(),b=words.end();
      if(b-a<7||b-a>30||protectedSpan(text,a,b))continue;
      String k=PharmaCatalog.key(words.group());
      if(known.contains(k)||words.group().equals(words.group().toUpperCase(Locale.FRANCE)))continue;
      int left=a,right=b;
      while(left>0&&a-left<90&&".?!;\n".indexOf(text.charAt(left-1))<0)left--;
      while(right<text.length()&&right-b<90&&".?!;\n".indexOf(text.charAt(right))<0)right++;
      String ctx=PharmaCatalog.key(text.substring(left,a)+" "+text.substring(b,right));
      boolean rx=RX.matcher(ctx).find(),clinical=CLINICAL.matcher(ctx).find();
      if(!rx&&!clinical)continue;
      String s=code(k);
      if(s.length()<5)continue;
      for(int shift=-1;shift<=1;shift++){
        for(Entry e:index.getOrDefault(bucket(s,shift),Collections.emptyList())){
          if(e.drug ? !rx : !clinical)continue;
          if(!e.code.endsWith(s.substring(s.length()-2)))continue;
          int d=distance(s,e.code);
          if(d>(s.length()>=8?15:10))continue;
          int cost=3+d+(e.base?0:2);
          scores.merge(replace(text,a,b,e.word),cost,Math::min);
        }
      }
    }
    scores.remove(text);
    List<String> results=new ArrayList<>(scores.keySet());
    results.sort(Comparator.comparingInt((String s)->scores.get(s)).thenComparing(Comparator.naturalOrder()));
    return results.subList(0,Math.min(3,results.size()));
  }
  // Synthetic checks outside the assessment set. Never register these as rules.
  void selfCheck(){
    if(!propose("Prescription d’amoksissiline.").contains("Prescription d’amoxicilline.")||
        !propose("Prescription d’amoxicilline.").isEmpty()||
        !propose("Le colis contient une amoksissiline.").isEmpty()||
        !propose("Ordonnances de Mme Amoksissiline.").isEmpty())
      throw new AssertionError("Contrôle des propositions phonétiques");
  }
}
