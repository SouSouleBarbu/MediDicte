package org.diclair.ime;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Immutable local snapshot. Exclusion affects proposals, never literal text. */
final class WordRules {
  private static final String STORE="user_word_rules_v1";
  private static final Pattern WORD=Pattern.compile("\\p{L}[\\p{L}\\p{M}]*(?:[’'\\-][\\p{L}\\p{M}]+)*");
  private static final Pattern TOKEN=Pattern.compile("[\\p{L}\\p{M}\\p{N}_]+(?:['’\\-][\\p{L}\\p{M}\\p{N}_]+)*");
  private static final Pattern ELISION=Pattern.compile("(?iu)(?:[cdjlmnst]|qu|jusqu|lorsqu|puisqu|aujourd)['’]");
  // UltiMed sometimes segments the initial A as a preposition when the four
  // letters are spoken on their own. Never merge "à QFA" inside a sentence.
  private static final Pattern ISOLATED=Pattern.compile(
      "^([\\s\\p{Zs}]*)(?:[AÀ][.\\p{Zs}]+Q[.\\p{Zs}]*F[.\\p{Zs}]*A)([.!?…\\s\\p{Zs}]*)$");
  static final WordRules NONE=new WordRules(Collections.emptyMap());
  private static volatile WordRules active;
  private final Map<String,String> labels;
  private final Map<String,String> lookup=new HashMap<>();
  private final Set<String> targets=new HashSet<>();
  final List<String> swipeWords;
  WordRules(Map<String,String> rules){
    labels=Collections.unmodifiableMap(new LinkedHashMap<>(rules));
    List<String> swipes=new ArrayList<>();
    for(Map.Entry<String,String> entry:rules.entrySet()){
      String k=key(entry.getKey()),value=entry.getValue();
      lookup.put(k,value);
      if(!value.isEmpty()){
        targets.add(key(value));
        if(k.length()>=3&&k.length()<=48)swipes.add(k);
      }
    }
    swipeWords=Collections.unmodifiableList(swipes);
  }
  private static String clean(String s){
    if(s==null||s.length()>160)return "";
    String value=Normalizer.normalize(s.trim(),Normalizer.Form.NFC);
    return value.length()<=60&&WORD.matcher(value).matches()?value:"";
  }
  static String key(String s){return clean(s==null?null:s.replace('‐','-').replace('‑','-')).toLowerCase(Locale.FRANCE).replace('’','\'');}
  static WordRules get(Context c){
    WordRules rules=active;
    if(rules!=null)return rules;
    synchronized(WordRules.class){
      if(active!=null)return active;
      SharedPreferences p=c.getSharedPreferences(STORE,Context.MODE_PRIVATE);
      Map<String,String> values=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      if(!p.getBoolean("configured",false))values.put("AQFA","ACFA");
      for(Map.Entry<String,?> entry:p.getAll().entrySet()){
        if(!entry.getKey().startsWith("w:")||!(entry.getValue() instanceof String))continue;
        String word=entry.getKey().substring(2),target=(String)entry.getValue();
        if(!key(word).isEmpty()&&(target.isEmpty()||!key(target).isEmpty()))values.put(word,target);
      }
      active=new WordRules(values);
      return active;
    }
  }
  static Map<String,String> all(Context c){return get(c).labels;}
  private static void write(Context c,Map<String,String> values){
    SharedPreferences.Editor change=c.getSharedPreferences(STORE,Context.MODE_PRIVATE).edit().clear().putBoolean("configured",true);
    for(Map.Entry<String,String> e:values.entrySet())change.putString("w:"+e.getKey(),e.getValue());
    change.apply();
    active=new WordRules(values);
  }
  static synchronized String save(Context c,String oldSource,String source,String replacement){
    String name=clean(source),dest=clean(replacement),k=key(name),d=key(dest);
    if(k.isEmpty()||replacement==null||!replacement.isEmpty()&&dest.isEmpty())
      return "Utilise un seul mot ou sigle de 1 à 60 caractères, avec lettres, apostrophes ou traits d’union.";
    if(name.equals(dest))return "Choisis une autre orthographe ou une autre casse.";
    Map<String,String> values=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    values.putAll(all(c));
    if(oldSource!=null&&!values.keySet().removeIf(x->key(x).equals(key(oldSource))))
      return "Cette règle a changé. Rouvre la liste.";
    for(Map.Entry<String,String> entry:values.entrySet()){
      String a=key(entry.getKey()),b=key(entry.getValue());
      if(a.equals(k))return "Ce mot a déjà une règle. Modifie-la depuis la liste.";
      if(!d.isEmpty()&&d.equals(a)||!b.isEmpty()&&b.equals(k))
        return "Cette règle entre en conflit avec le remplacement de « "+entry.getKey()+" ». Modifie-le d’abord.";
    }
    values.put(name,dest);write(c,values);
    return "";
  }
  static synchronized void remove(Context c,String source){
    Map<String,String> values=new LinkedHashMap<>(all(c));
    if(values.keySet().removeIf(x->key(x).equals(key(source))))write(c,values);
  }
  boolean blocked(String word){return "".equals(lookup.get(key(word)));}
  boolean target(String word){return targets.contains(key(word));}
  String replace(String word){
    if(lookup.isEmpty()||word==null||word.isEmpty())return word;
    String exact=lookup.get(key(word));
    if(exact!=null)return exact.isEmpty()?word:exact;
    Matcher prefix=ELISION.matcher(word);
    if(prefix.lookingAt()){
      String suffix=lookup.get(key(word.substring(prefix.end())));
      if(suffix!=null&&!suffix.isEmpty())return word.substring(0,prefix.end())+suffix;
    }
    return word;
  }
  String[] suggestions(String[] words){return suggestions(words,"");}
  String[] suggestions(String[] words,String priority){
    if(lookup.isEmpty())return words;
    ArrayList<String> out=new ArrayList<>(3);
    HashSet<String> seen=new HashSet<>();
    for(int i=priority.isEmpty()?0:-1;i<words.length&&out.size()<3;i++){
      String raw=i<0?priority:words[i];
      if(raw==null||raw.isEmpty()||blocked(raw))continue;
      String value=replace(raw);
      if(!blocked(value)&&seen.add(value.toLowerCase(Locale.FRANCE)))out.add(value);
    }
    String[] result=out.toArray(new String[0]);
    return Arrays.equals(words,result)?words:result;
  }
  static boolean joined(String left,String right){
    if(!left.isEmpty()){
      char c=left.charAt(left.length()-1);
      if(Character.isLetterOrDigit(c)||"@_/-#".indexOf(c)>=0)return true;
      if(c=='.'&&left.length()>1&&Character.isLetterOrDigit(left.charAt(left.length()-2)))return true;
    }
    if(!right.isEmpty()){
      char c=right.charAt(0);
      if(Character.isLetterOrDigit(c)||"@_/-".indexOf(c)>=0)return true;
      if(c=='.'&&right.length()>1&&Character.isLetterOrDigit(right.charAt(1)))return true;
    }
    return false;
  }
  String dictation(String text){
    return dictation(text,Collections.emptyList());
  }
  String dictation(String text,List<String> spelled){
    if(lookup.isEmpty()||text==null||text.isEmpty())return text;
    String acronym=lookup.get("aqfa");
    if(acronym!=null&&!acronym.isEmpty()&&!spelled.contains("AQFA")){
      Matcher isolated=ISOLATED.matcher(text);
      if(isolated.matches())return isolated.group(1)+acronym+isolated.group(2);
    }
    Matcher m=TOKEN.matcher(text);
    StringBuilder out=new StringBuilder(text.length());
    int last=0;
    while(m.find()){
      String raw=m.group(),word=replace(raw);
      if(spelled.contains(raw)||raw.equals(word)||joined(text.substring(Math.max(0,m.start()-2),m.start()),
          text.substring(m.end(),Math.min(text.length(),m.end()+2))))continue;
      out.append(text,last,m.start()).append(word);
      last=m.end();
    }
    return last==0?text:out.append(text,last,text.length()).toString();
  }
}
