package org.diclair.ime;

import android.content.Context;
import android.os.SystemClock;
import java.util.*;
import java.util.regex.Pattern;

/** Only the local inference worker reads dictionaries and touches ONNX Runtime. */
final class SpeechPipeline {
  private static final Pattern COMMAND=Pattern.compile("(?iu)\\b(?:[ée]pelle|[ée]pellation|code radio|remplacez?|je corrige|annule|supprime|clavier|[ée]cris|pardon|je veux dire|enfin|ou plut[oô]t|(?:euh|eu|ou|oe|e) non)\\b");
  static final class Result {
    final String text;
    final List<String> alternatives;
    Result(String raw,List<String> others){text=raw;alternatives=others;}
    Result(String raw){this(raw,Collections.emptyList());}
  }
  private static Map<String,Float> cached;
  private static int dictKey;
  private static Map<String,Float> priorPersonal=Collections.emptyMap();
  static Map<String,Float> personal(Context c,SpeechConfig s,boolean allowed){
    if(!allowed||s.strength==0)return Collections.emptyMap();
    Map<String,Float> personal=new HashMap<>();
    if(s.has(SpeechConfig.PERSONAL)){
      for(String w:PersonalWords.words(c))if(!w.isEmpty()&&!WordRules.get(c).blocked(w))personal.put(w,1.8f);
      for(String w:WordRules.all(c).values())if(!w.isEmpty())personal.put(w,2.1f);
    }
    if(s.has(SpeechConfig.LEARNED)&&VoiceLearning.enabled(c))
      for(String w:VoiceLearning.learned(c))if(!WordRules.get(c).blocked(w))personal.put(w,1.25f);
    return personal;
  }
  static Engine.Options options(Context c,SpeechConfig s,Map<String,Float> extra){
    int key=s.strength==0?0:s.mask&(SpeechConfig.BASE|SpeechConfig.PLUMED);
    if(cached==null||dictKey!=key||!extra.equals(priorPersonal)){
      Map<String,Float> m=new LinkedHashMap<>();
      if((key&SpeechConfig.BASE)!=0)m.putAll(PharmaLexicon.phrases(c));
      if((key&SpeechConfig.PLUMED)!=0)m.putAll(PharmaLexicon.plumed(c));
      if(s.strength>0)m.putAll(extra);
      priorPersonal=new HashMap<>(extra);cached=Collections.unmodifiableMap(m);dictKey=key;
    }
    boolean checks=s.beam!=1||s.strength>0||s.has(SpeechConfig.RECHECK)||s.has(SpeechConfig.DRUG)||s.has(SpeechConfig.TERMS);
    Engine.Options options=new Engine.Options(s.beam,s.strength,cached,checks?PharmaLexicon.medicines(c):Collections.emptySet());
    if(s.has(SpeechConfig.RECHECK)){PharmaLexicon.prepareRules(c);options.confusions=PharmaLexicon::alternatives;}
    return options;
  }
  static Result decode(Context c,Engine e,Segments.Part p,SpeechConfig s,boolean allowed,SpeechAudio context) throws Exception{
    if(s.nativeOnly())return new Result(e.transcribe(p));
    Segments.Part input=s.has(SpeechConfig.SILENCE)?SpeechAudio.trim(p):p;
    try{
      Engine.Options options=options(c,s,personal(c,s,allowed));
      String raw=e.transcribe(input,options);
      String base=options.greedy;
      if(!raw.isEmpty()&&COMMAND.matcher(raw).find()||base!=null&&COMMAND.matcher(base).find())
        return new Result(base==null||base.isEmpty()?raw:base);
      List<String> proposals=new ArrayList<>();
      if(personalizedMismatch(c,s,allowed,base,raw)){
        proposals.add(raw);raw=base;
      }
      if(options.review&&options.alternatives!=null)proposals.addAll(Arrays.asList(options.alternatives));
      if(context!=null&&s.seconds>0&&allowed&&(input.to<=Engine.RATE*2||raw.trim().split("\\s+").length<=3)){
        Segments.Part padded=context.withContext(input,SystemClock.elapsedRealtime());
        if(padded!=null){
          try{
            String more=e.transcribe(padded);
            if(!more.isEmpty()&&more.length()<=raw.length()+40&&!more.equalsIgnoreCase(raw)&&
                !COMMAND.matcher(more).find())proposals.add(more);
          }finally{padded.erase();}
        }
      }
      return review(c,raw,proposals,s,allowed);
    }finally{if(input!=p)input.erase();}
  }
  private static boolean personalizedMismatch(Context c,SpeechConfig s,boolean allowed,String base,String raw){
    if(!allowed||base==null||base.isEmpty()||base.equals(raw)||!s.has(SpeechConfig.LEARNED)||!VoiceLearning.enabled(c))return false;
    String lower=raw.toLowerCase(Locale.FRENCH);
    for(String w:VoiceLearning.learned(c))if(lower.contains(w)&&!base.toLowerCase(Locale.FRENCH).contains(w))
      return !VoiceLearning.adapt(c,base).equalsIgnoreCase(raw);
    return false;
  }
  static Result review(Context c,String raw,List<String> alternatives,SpeechConfig s,boolean personal){
    if(raw.isEmpty()||COMMAND.matcher(raw).find())return new Result(raw);
    LinkedHashSet<String> choices=new LinkedHashSet<>();
    for(String candidate:alternatives)
      if(candidate!=null&&!candidate.trim().isEmpty()&&!COMMAND.matcher(candidate).find())choices.add(article(candidate));
    if(s.has(SpeechConfig.DRUG)||s.has(SpeechConfig.TERMS)){
      PharmaLexicon.Review check=PharmaLexicon.review(c,raw,alternatives,s.has(SpeechConfig.DRUG),s.has(SpeechConfig.TERMS));
      if(check!=null&&(!personal||WordRules.get(c).replace(check.original).equals(check.original))){
        for(String word:check.options)if(!personal||!WordRules.get(c).blocked(word))
          choices.add(article(raw.substring(0,check.start)+word+raw.substring(check.end)));
      }
    }
    choices.remove(raw);
    return new Result(raw,new ArrayList<>(choices).subList(0,Math.min(3,choices.size())));
  }
  // Only for alternatives shown for approval. A transcribed vowel may have
  // prompted an elision which no longer fits the proposed medicine.
  static String article(String candidate){
    java.util.regex.Matcher m=Pattern.compile("(?iu)\\bl['’]([bcdfgjklmnpqrstvwxz][\\p{L}]+ine)\\b").matcher(candidate);
    StringBuffer out=new StringBuffer();
    while(m.find())if(PharmaLexicon.isDrug(m.group(1)))
      m.appendReplacement(out,(m.group().startsWith("L")?"La ":"la ")+m.group(1));
    return m.appendTail(out).toString();
  }
}
