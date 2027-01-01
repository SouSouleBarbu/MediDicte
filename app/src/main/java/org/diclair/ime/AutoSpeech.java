package org.diclair.ime;

import android.content.Context;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Final dictation pass. Instantiate off the UI thread, then reuse the read-only lexicons.
 * All decisions use the same original string. No change can provide the evidence for another.
 * Levels are conservative rules, not calibrated posterior probabilities.
 */
final class AutoSpeech {
  static final int REVIEW=1, VISIBLE=2, QUIET=3;
  static final class Edit {
    final String from,to;
    final int a,b,level; // UTF-16 offsets in the original, exclusive end
    Edit(String from,String to,int a,int b,int level){
      this.from=from;this.to=to;this.a=a;this.b=b;this.level=level;
    }
  }
  static final class Result {
    final String text;
    final List<Edit> applied,suggestions;
    Result(String text,List<Edit> applied,List<Edit> suggestions){
      this.text=text;
      this.applied=Collections.unmodifiableList(applied);
      this.suggestions=Collections.unmodifiableList(suggestions);
    }
  }
  private static final Pattern LETTERS=Pattern.compile("[\\p{L}\\p{M}]+(?:[ \\t‐‑-][\\p{L}\\p{M}]+){0,2}");
  private static final Pattern IDENTIFIER=Pattern.compile(
      "\\b(?:rue|quai|boulevard|place|avenue|prenom|nom|nomme[e]?|adresse|signe[e]?|monsieur|madame|mr?|mme|mlle|professeur|docteur|pr|dr|chez|appele[e]?|appelle[e]?|famille)(?: [a-z]+)?$");
  private static final Pattern SENSITIVE=Pattern.compile(
      "\\b(?:ne|ni|non|jamais|sans|pas|aucun\\w*|absence|absent\\w*|allerg\\w*|contre indication\\w*|intoleran\\w*|evit\\w*|interdit\\w*|refus\\w*|suspend\\w*|arret\\w*)\\b");
  private static final Pattern POLARITY=Pattern.compile(
      "^(?:hypo|hyper|tachy|brady|anomal|anormal|positi|negati|bilater|unilater|unilat|dextr|senestr|pseudo|anti|preoper|postoper)");
  private static final Pattern EXTRA_LOCK=Pattern.compile(
      "\\b(?:voire|ou|et|mais|en|sur|par|pour|lors|avant|apres|contre|hors|vers|a|an|fois|soit|chaque|tous|toutes|toute|tout|jamais|absence|aucuns|rien|toujours|stop|moins|plus|double|moitie|demi|quart|rarement|g|l|cl|dl|mmhg|mmol|mol|unites?|cp|dose\\w*|millimetres?|centimetres?|heures?|minutes?|secondes?|bilater\\w*|unilater\\w*|median\\w*|sur\\w*dosage)\\b");
  private final SpanPhonetics04 engine;

  AutoSpeech(Context context){engine=new SpanPhonetics04(context);}

  static boolean protectedForm(String raw,int a,int b,String to){
    if(a<0||b>raw.length()||a>=b||!LETTERS.matcher(to).matches()
        ||SpanPhonetics04.edge(raw,a-1)||SpanPhonetics04.edge(raw,b))return true;
    String from=raw.substring(a,b);
    if(!LETTERS.matcher(from).matches()||PharmaLexicon.isDrug(from))return true;
    String left=PharmaCatalog.key(raw.substring(Math.max(0,a-64),a));
    if(IDENTIFIER.matcher(left).find())return true;
    for(String s:new String[]{from,to}){
      String k=PharmaCatalog.key(s);
      if(SpanPhonetics04.LOCK.matcher(k).find()||EXTRA_LOCK.matcher(k).find())return true;
    }
    Matcher m=SpanPhonetics04.WORD.matcher(from);
    while(m.find()){
      String word=m.group();
      if(word.length()<2||PharmaLexicon.isDrug(word))return true;
      // Preserve mixed-case brands, acronyms, and potential proper names.
      for(int i=1;i<word.length();i++)if(Character.isUpperCase(word.charAt(i)))return true;
      if(Character.isUpperCase(word.charAt(0))){
        int p=a+m.start()-1;
        while(p>=0&&Character.isSpaceChar(raw.charAt(p)))p--;
        if(p>=0&&".!?\n".indexOf(raw.charAt(p))<0)return true;
      }
    }
    return false;
  }

  private static String polarity(String key){
    Matcher m=POLARITY.matcher(key);return m.find()?m.group():"";
  }

  // Keep the text intact around negation, contraindications and uncertain polarity.
  static boolean sensitive(String raw,int a,int b,String to){
    int l=a,r=b;
    while(l>0&&a-l<85&&".!?,;\n".indexOf(raw.charAt(l-1))<0)l--;
    while(r<raw.length()&&r-b<45&&".!?,;\n".indexOf(raw.charAt(r))<0)r++;
    if(SENSITIVE.matcher(PharmaCatalog.key(raw.substring(l,r))).find())return true;
    String src=PharmaCatalog.key(raw.substring(a,b)).replace(" ","");
    String dst=PharmaCatalog.key(to).replace(" ","");
    return !polarity(src).equals(polarity(dst));
  }

  static int confidence(String from,String to,int cue,boolean drug,boolean ambiguous){
    if(ambiguous||cue<2)return REVIEW;
    String a=PharmaCatalog.key(from).replace(" ",""),b=PharmaCatalog.key(to).replace(" ","");
    if(Math.min(a.length(),b.length())<6||Math.abs(a.length()-b.length())>2)return REVIEW;
    String sa=SpanPhonetics04.sound(a),sb=SpanPhonetics04.sound(b);
    if(Math.min(sa.length(),sb.length())<5||!sa.endsWith(sb.substring(sb.length()-2)))return REVIEW;
    int sound=SpanPhonetics04.distance(sa,sb),letters=SpanPhonetics04.distance(a,b);
    if(sound>10||letters>Math.min(25,2*Math.max(a.length(),b.length())))return REVIEW;
    if(drug&&(a.charAt(0)!=b.charAt(0)||b.length()<8||cue<3&&sound>5))return REVIEW;
    if(cue==3&&sa.equals(sb)&&letters<=10&&(!drug||a.equals(b)))return QUIET;
    return VISIBLE;
  }

  private int level(String raw,SpanPhonetics04.Pick pick,boolean ambiguous){
    String from=raw.substring(pick.a,pick.b),to=pick.to;
    if(protectedForm(raw,pick.a,pick.b,to))return 0;
    if(sensitive(raw,pick.a,pick.b,to))return REVIEW;
    String terminal=to;
    if("article".equals(pick.source)){
      if(to.length()<4||!to.regionMatches(true,0,from,0,2))return REVIEW;
      terminal=to.substring(3);
    }
    if(!SpanPhonetics04.WORD.matcher(terminal).matches())return REVIEW;
    boolean drug=PharmaLexicon.isDrug(terminal);
    if(!engine.added.contains(PharmaCatalog.key(terminal)))return REVIEW;
    boolean unknown=false;
    for(String key:PharmaCatalog.key(from).split(" ")){
      if(key.length()>=4&&!engine.known.contains(key)){unknown=true;break;}
    }
    if(!unknown)return REVIEW;
    return confidence(from,to,pick.context,drug,ambiguous);
  }

  Result apply(String raw,BiPredicate<String,String> rejected){
    return apply(raw,rejected,HistoryProfile.empty());
  }
  Result apply(String raw,BiPredicate<String,String> rejected,HistoryProfile history){
    if(raw==null||raw.isEmpty()||raw.length()>32768||raw.contains("@")||raw.contains("://"))
      return new Result(raw,Collections.emptyList(),Collections.emptyList());
    List<SpanPhonetics04.Pick> options=engine.propose(raw,true,true);
    List<Edit> edits=new ArrayList<>(),suggestions=new ArrayList<>(),selected=new ArrayList<>();
    for(SpanPhonetics04.Pick p:options){
      boolean overlaps=false;
      for(Edit e:selected)if(p.a<e.b&&p.b>e.a){overlaps=true;break;}
      if(overlaps)continue;
      boolean ambiguous=false;
      for(SpanPhonetics04.Pick q:options){
        if(p.weight-q.weight>10)break;
        if(p!=q&&p.a<q.b&&p.b>q.a){ambiguous=true;break;}
      }
      int level=level(raw,p,ambiguous);
      if(level==0)continue;
      String from=raw.substring(p.a,p.b);
      if(level>REVIEW&&(history.preserve(from,p.to)||rejected!=null&&rejected.test(from,p.to)))level=REVIEW;
      selected.add(new Edit(from,p.to,p.a,p.b,level));
    }
    // The local profile never promotes an uncertain phonetic edit. It can
    // restore an accent inside a recurrent phrase, under the same undo policy.
    if(history.size()!=0){
      Matcher m=SpanPhonetics04.WORD.matcher(raw);
      while(m.find()){
        int a=m.start(),b=m.end();
        if(a==0||b-a<5||!Character.isSpaceChar(raw.charAt(a-1)))continue;
        String from=m.group(),to=history.accent(from,raw.substring(Math.max(0,a-141),a));
        if(to.isEmpty()||protectedForm(raw,a,b,to)||sensitive(raw,a,b,to)||PharmaLexicon.isDrug(to))continue;
        boolean overlaps=false;
        for(Edit e:selected)if(a<e.b&&b>e.a){overlaps=true;break;}
        if(!overlaps)selected.add(new Edit(from,to,a,b,rejected!=null&&rejected.test(from,to)?REVIEW:VISIBLE));
      }
    }
    selected.sort(Comparator.comparingInt(e->e.a));
    StringBuilder text=new StringBuilder();int pos=0;
    for(Edit e:selected){
      if(e.level==REVIEW){suggestions.add(e);continue;}
      edits.add(e);
      text.append(raw,pos,e.a).append(e.to);pos=e.b;
    }
    return new Result(edits.isEmpty()?raw:text.append(raw,pos,raw.length()).toString(),edits,suggestions);
  }
}
