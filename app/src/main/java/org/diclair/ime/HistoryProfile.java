package org.diclair.ime;

import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;

/** Counts on a closed vocabulary. Each distinct message votes at most once per feature. */
final class HistoryProfile {
  static final int MIN=3;
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+(?:['’\\-][\\p{L}\\p{M}]+)*");
  private static final Pattern MARKS=Pattern.compile("\\p{M}+");
  private static final Pattern GUARD=Pattern.compile(
      "(?:oui|non|ne|pas|jamais|sans|aucun.*|absence.*|contre|droite?s?|gauches?|négati.*|positi.*|moins|plus|av[ae].*|arrêt.*|refus.*|allerg.*|hypo.*|hyper.*|unités?|matin|soir|grammes?|milligrammes?|heures?|jours?|mois|doses?|millilitres?|double|demi|zéro|deux|trois|quatre|cinq|six|sept|huit|neuf|dix)");
  private final Map<String,Integer> counts;
  private final Map<String,List<String>> next;
  private final Map<String,String> accents;
  private final int size;
  final int messages;
  private static final HistoryProfile EMPTY=new HistoryProfile(Collections.emptyMap(),0);
  static HistoryProfile empty(){return EMPTY;}
  int size(){return size;}
  private static String key(String word){
    return Normalizer.normalize(word.replace('’','\'').toLowerCase(Locale.FRENCH),Normalizer.Form.NFC);
  }
  private static String fold(String token){
    return MARKS.matcher(Normalizer.normalize(token,Normalizer.Form.NFD)).replaceAll("");
  }
  static Set<String> vocabulary(InputStream input)throws IOException{
    Set<String> vocab=new HashSet<>();
    try(BufferedReader br=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){
      for(String line;(line=br.readLine())!=null;){
        int tab=line.indexOf('\t');
        String w=tab<0?line:line.substring(0,tab);
        if(w.length()<=32&&WORD.matcher(w).matches())vocab.add(key(w));
      }
    }
    return vocab;
  }
  static final class Builder {
    private final Set<String> vocab;
    private final Map<String,Integer> counts=new HashMap<>();
    private final Set<UUID> seen=new HashSet<>();
    private int messages;
    Builder(Set<String> words){vocab=words;}
    void accept(String text){
      if(text==null||text.isEmpty()||text.length()>65536)return;
      if(seen.size()>=250000)throw new IllegalArgumentException("limite");
      String raw=Normalizer.normalize(text,Normalizer.Form.NFC);
      if(!seen.add(UUID.nameUUIDFromBytes(raw.getBytes(StandardCharsets.UTF_8))))return;
      Matcher m=WORD.matcher(raw);
      String prev="",prev2="";
      int last=0;
      Set<String> vote=new HashSet<>();
      while(m.find()){
        String word=m.group(),w=key(word);
        String gap=raw.substring(last,m.start());
        boolean boundary=m.start()==0||gap.indexOf('\n')>=0||gap.matches("(?s).*[.!?].*");
        last=m.end();
        if(!gap.matches("[ \\t\\p{Zs}]+"))prev=prev2="";
        // Ignore names, titles within a phrase, addresses and mixed alphanumeric tokens.
        if(!vocab.contains(w)||w.length()>32||
            !word.equals(w)&&!word.replace('’','\'').equals(w)&&
              !(boundary&&word.substring(1).replace('’','\'').equals(w.substring(1)))||
            m.start()>0&&unsafe(raw.charAt(m.start()-1))||m.end()<raw.length()&&unsafe(raw.charAt(m.end()))){
          prev=prev2="";continue;
        }
        vote.add(w);
        if(!prev.isEmpty()){
          vote.add(prev+" "+w);
          if(!prev2.isEmpty())vote.add(prev2+" "+prev+" "+w);
        }
        prev2=prev;prev=w;
      }
      if(vote.isEmpty())return;
      messages++;
      for(String k:vote){
        if(!counts.containsKey(k)&&counts.size()>=350000)continue;
        counts.merge(k,1,Integer::sum);
      }
    }
    private static boolean unsafe(char c){return Character.isDigit(c)||"@_/#=\\+".indexOf(c)>=0;}
    HistoryProfile finish(){
      Map<String,Integer> retained=new HashMap<>();
      counts.forEach((s,n)->{if(n>=MIN)retained.put(s,n);});
      return new HistoryProfile(retained,messages);
    }
  }
  private HistoryProfile(Map<String,Integer> c,int n){
    counts=c;messages=n;
    int words=0;
    next=new HashMap<>();accents=new HashMap<>();
    for(String k:c.keySet()){
      int pos=k.lastIndexOf(' ');
      if(pos<0){
        words++;String plain=fold(k);
        if(k.length()>=5&&!plain.equals(k))accents.merge(plain,k,(a,b)->"");
      }else{
        String prev=k.substring(0,pos),word=k.substring(pos+1);
        next.computeIfAbsent(prev,u->new ArrayList<>()).add(word);
      }
    }
    size=words;
    next.forEach((ctx,wordsForContext)->wordsForContext.sort(Comparator
        .comparingInt((String w)->-count(ctx+" "+w)).thenComparing(w->w)));
  }
  static HistoryProfile combine(HistoryProfile a,HistoryProfile b){
    if(a.size==0)return b;
    if(b.size==0)return a;
    Map<String,Integer> all=new HashMap<>(a.counts);
    b.counts.forEach((k,v)->all.merge(k,v,Integer::sum));
    return new HistoryProfile(all,a.messages+b.messages);
  }
  int count(String k){return counts.getOrDefault(k,0);}
  List<String> favorites(String ctx,List<String> explicit){
    if(size==0||ctx.isEmpty())return explicit;
    List<String> list=new ArrayList<>(explicit);
    for(String k:new String[]{ctx,ctx.substring(ctx.indexOf(' ')+1)}){
      for(String w:next.getOrDefault(k,Collections.emptyList())){
        if(list.size()>=explicit.size()+2)return list;
        if(!list.contains(w))list.add(w);
      }
      if(!k.contains(" "))break;
    }
    return list;
  }
  String[] next(NextWords model,String left,List<String> explicit,NextMode mode){
    return next(model,left,explicit,size!=0 && mode!=null && mode.prioritize(left));
  }
  // Preserve all existing choices by default, including explicit preferences.
  String[] next(NextWords model,String left,List<String> explicit,boolean priority){
    if(size==0)return model.predict(left,"",explicit);
    if(priority)return model.predict(left,"",favorites(NextWords.context(left),explicit));
    String[] base=model.predict(left,"",explicit);
    if(base.length>=3)return base;
    List<String> learned=favorites(NextWords.context(left),Collections.emptyList());
    if(learned.isEmpty())return base;
    Set<String> filled=new LinkedHashSet<>(Arrays.asList(base));
    for(String w:learned){
      if(filled.size()>=3)break;
      filled.add(w.replace("'","’"));
    }
    return filled.size()==base.length?base:filled.toArray(new String[0]);
  }
  private int evidence(String ctx,String w){
    if(ctx.isEmpty())return 0;
    if(ctx.indexOf(' ')>=0&&count(ctx+" "+w)>0)return 2*count(ctx+" "+w);
    return count(ctx.substring(ctx.indexOf(' ')+1)+" "+w);
  }
  // Existing candidates only. A single frequent generic word must not systematically win.
  String[] rerank(String[] candidates,String left){
    if(size==0||candidates==null||candidates.length<2)return candidates;
    String first=key(candidates[0]);
    if(first.length()<4||GUARD.matcher(first).matches()||PharmaLexicon.isDrug(first))return candidates;
    String ctx=NextWords.context(left);
    if(ctx.isEmpty())return candidates;
    int prev=evidence(ctx,first),best=0,strength=0;
    for(int i=1;i<Math.min(3,candidates.length);i++){
      String w=key(candidates[i]);
      if(w.length()<4||GUARD.matcher(w).matches()||PharmaLexicon.isDrug(w)||
          Math.abs(first.length()-w.length())>2||w.charAt(0)!=first.charAt(0))continue;
      int n=count(w),e=evidence(ctx,w);
      boolean cue=e>=4&&e>=3*prev+3;
      if(cue&&e*10+Math.min(n,30)>strength){
        strength=e*10+Math.min(n,30);best=i;
      }
    }
    if(best==0)return candidates;
    String[] changed=candidates.clone();
    System.arraycopy(candidates,0,changed,1,best);
    changed[0]=candidates[best];return changed;
  }
  // Only restore accents supported by a recurring local phrase, never invent a word.
  String accent(String raw,String left){
    if(raw.length()<5||raw.length()>32||!raw.equals(key(raw))||GUARD.matcher(raw).matches())return "";
    String token=accents.get(raw);
    if(token==null||token.isEmpty()||GUARD.matcher(token).matches())return "";
    String ctx=NextWords.context(left);
    if(evidence(ctx,token)<4||evidence(ctx,raw)!=0||count(token)<4*(count(raw)+1))return "";
    return token;
  }
  boolean preserve(String raw,String target){
    return size!=0&&count(key(raw))>=Math.max(5,3*(count(key(target))+1));
  }
  void validate(Set<String> allowed)throws IOException{
    if(size==0||messages<MIN)throw new IOException();
    for(String k:counts.keySet()){
      for(String part:k.split(" "))if(!allowed.contains(part)||count(part)<count(k))throw new IOException();
    }
  }
  void write(OutputStream dest)throws IOException{
    DataOutputStream d=new DataOutputStream(new BufferedOutputStream(dest));
    d.writeInt(0x4d444831);d.writeInt(messages);d.writeInt(counts.size());
    for(Map.Entry<String,Integer> e:counts.entrySet()){d.writeUTF(e.getKey());d.writeInt(e.getValue());}
    d.flush();
  }
  static HistoryProfile read(InputStream src)throws IOException{
    DataInputStream d=new DataInputStream(new BufferedInputStream(src));
    if(d.readInt()!=0x4d444831)throw new IOException();
    int messages=d.readInt(),n=d.readInt();
    if(messages<0||messages>250000||n<0||n>350000)throw new IOException();
    Map<String,Integer> map=new HashMap<>();
    for(int i=0;i<n;i++){
      String k=d.readUTF();int c=d.readInt();
      String[] parts=k.split(" ",-1);
      if(c<MIN||c>messages||parts.length>3||map.put(k,c)!=null)throw new IOException();
      for(String p:parts)if(p.length()>32||!WORD.matcher(p).matches())throw new IOException();
    }
    if(d.read()!=-1)throw new IOException();
    return new HistoryProfile(map,messages);
  }
}
