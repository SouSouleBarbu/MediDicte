package org.diclair.ime;

import java.util.*;
import java.util.regex.*;
import static org.diclair.ime.PostProcess.*;

/** Conservative edits. Never deduplicate arbitrary words, values or clauses. */
final class PostSpeech {
  private PostSpeech(){}
  private static final Pattern RESTART=re(
      "(?<![\\p{L}\\p{N}’'\\-])(\\p{L}{2,15})(?:-{1,2}|…|\\.{3}) +(?:euh+[, ]+)?(\\1\\p{L}{2,})(?![\\p{L}’'\\-])");
  private static final Pattern PHRASE=re(
      "\\b(je (?:vais|pense|voudrais|souhaite|vous)|il (?:est|y a)|elle est|le patient|la patiente|nous allons)"
      +"(?:…|\\.{3}|[ —]+euh+[, ]+) *(\\1)(?= +\\p{L})");
  private static final Pattern FILLER=re("(^|(?<![ ,])[ ,]+)(?:euh+|heu+|hu+m+|hmm+)(?![\\p{L}\\p{N}’'\\-])"
      +"(?![ ,]+(?:non|oui|enfin|pardon|ou|je +(?:veux|voulais|corrige)|épelle|code +radio)\\b)"
      +"(?:[ ,]+(?=[\\p{L}\\p{N}])| *(?=[.!?…]|$))");
  private static final Pattern QUOTED_WORD=re(".*\\b(?:mot|terme|dire|dit|dis|écrit|écris|signe|interjection|répond)\\s*$");
  private static final Pattern DOUBLE=re("(?<![\\p{L}\\p{N}'’\\-])(le|la|les|du|des|une|mon|ma|mes|son|sa|ses|"
      +"cette|ces|au|aux|je|tu|il|elle|ils|elles)(?:(?:,|…|\\.{3})?[ \\t]+\\1\\b){1,2}(?=[ \\t]+\\p{L})");
  private static final Pattern COMPLEMENT=re("(?:que|qu['’]|qui|dont|pourquoi|comment|si)\\b");
  private static final Pattern WORD=Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}_\\-])[a-zàâäçéèêëîïôöùûüÿœæ]{1,34}(?![\\p{L}\\p{M}\\p{N}_’'\\-])");
  private static final Pattern DOSE=re("\\b(?:ordonnance|posologie|dose[s]?|prises?|traitements?|comprimés?|gélules?|"
      +"prescri\\p{L}*|administr\\p{L}*|inject\\p{L}*|prescrit|allergi\\p{L}*|perfusion|contre-indication|"
      +"mg|g|mcg|ui|kg|ml|bpm|mmhg|mmol|dosage|médicament[s]?)\\b");
  private static final Pattern CLAUSE=Pattern.compile("[^\\n\\r.!?;:,…\\uE3B1]+");
  // Include variants of sensitive words so the guard applies both ways.
  private static final Pattern CLINICAL=re("(?:(?:droit|gauch|latér|bilatér|homolatér|controlatér|positi|négati|"
      +"présen[ct]|absen[ct]|normal|anormal|infect|exclu|suspect|certain|possible|impossible|"
      +"confirm|écart|arrêt|augment|diminu|stabl|aggrav|amélior|dégrad|normalis|haut|bas|"
      +"sévèr|grave|bénin|chroniq|aigu|faible|persist|malin|sèche|grass)\\p{L}*|"
      +"pas|ne|non|ni|mais|aucun[e]?|plus|moins|rien|jamais|sans|seul[e]?|bien|mal|"
      +"peut|doit|sur|sous|avec|contre|avant|après|un|une|deux|demi|fois|"
      +"son|on|ou|ce|se|où|autre|sont-ils|est-il)");
  private static final Pattern PLURAL=re(".*\\b(?:les|des|plusieurs|certains|certaines|ses|ces|mes|tes|nos|vos|leurs|aux)\\s+$");
  private static final Pattern ALPHA=Pattern.compile("[\\p{L}\\p{N}]");
  private static final Pattern ACCENT_CONTEXT=re(".*\\b(?:il|elle|tu|nous|vous|je suis|je vais|nous allons|ils vont|elle va|il va|rendez vous|rendez-vous) +$");
  private static String startCase(String old,String next){
    if(old.isEmpty()||next.isEmpty()||!Character.isUpperCase(old.charAt(0)))return next;
    return Character.toUpperCase(next.charAt(0))+next.substring(1);
  }
  static String clean(String s,int mask){
    String original=s;
    if((mask&FALSE_STARTS)!=0){
      s=change(s,RESTART,m->{
        String frag=m.group(1).toLowerCase(Locale.FRANCE),word=m.group(2);
        // Keep coordinated prefixes ("pré- préopératoire"), laterality and dose fragments.
        if(Character.isUpperCase(word.charAt(0))||frag.equals("pré")||frag.equals("post")||
            CLINICAL.matcher(word).matches()||DOSE.matcher(word).matches())return null;
        return startCase(m.group(1),word);
      });
      s=change(s,PHRASE,m->m.group(1));
    }
    if((mask&HESITATIONS)!=0){
      for(int pass=0;pass<2;pass++){
        String source=s;
        s=change(source,FILLER,m->{
          if(QUOTED_WORD.matcher(source).region(Math.max(0,m.start()-22),m.start()).matches())return null;
          if(m.start()==0||m.end()==source.length()||".!?…".indexOf(source.charAt(m.end()))>=0)return "";
          boolean bridge=COMPLEMENT.matcher(source).region(m.end(),source.length()).lookingAt();
          return m.group(1).contains(",")&&!bridge?", ":" ";
        });
        if(source==s)break;
        if(!s.isEmpty()&&Character.isUpperCase(source.charAt(0))&&Character.isLowerCase(s.charAt(0)))s=startCase(source,s);
      }
    }
    if((mask&REPETITIONS)!=0){
      String source=s;
      s=change(s,DOUBLE,m->{
        int i=m.end();
        while(i<source.length()&&Character.isWhitespace(source.charAt(i)))i++;
        if(i<source.length()&&Character.isUpperCase(source.charAt(i)))return null;
        if(m.group(1).equalsIgnoreCase("la")){
          String sequence=m.group().toLowerCase(Locale.FRANCE);
          if(sequence.indexOf("la",3)!=sequence.lastIndexOf("la"))return null;
        }
        return m.group(1);
      });
    }
    return ALPHA.matcher(s).find()?s:original;
  }

  private static String agree(String s){
    if(s.length()>2048||DOSE.matcher(s).find())return s;
    StringBuilder out=new StringBuilder(s.length()+8);
    Matcher m=WORD.matcher(s);int at=0;
    while(m.find()){
      out.append(s,at,m.start());at=m.end();
      String raw=m.group();
      if(out.length()==0||!Character.isSpaceChar(out.charAt(out.length()-1))||
          CLINICAL.matcher(raw).matches()){out.append(raw);continue;}
      String left=out.substring(Math.max(0,out.length()-140));
      String next=GrammarCorrector.correct(left,raw);
      if(next.equals(raw)||CLINICAL.matcher(next).matches()){out.append(raw);continue;}
      // Preserve the number of an already plural noun. Expand a singular noun
      // only with a directly preceding explicit plural determiner.
      if(GrammarLexicon.nouns.containsKey(raw)&&!GrammarLexicon.verbs.containsKey(raw)
          && !PLURAL.matcher(left).matches()&&!GrammarLexicon.adjectives.containsKey(raw)){
        out.append(raw);continue;
      }
      // Never infer an accent on a single-letter label or unidentified subject.
      if((raw.equals("a")||raw.equals("à"))&&!ACCENT_CONTEXT.matcher(left).matches()){
        out.append(raw);continue;
      }
      out.append(next);
    }
    return out.append(s,at,s.length()).toString();
  }
  static String grammar(String s){return change(s,CLAUSE,m->agree(m.group()));}
}
