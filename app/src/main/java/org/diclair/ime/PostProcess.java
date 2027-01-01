package org.diclair.ime;

import java.util.*;
import java.util.function.*;
import java.util.regex.*;

/**
 * Pure text pass on the current draft. Run after spoken edits, before the
 * existing layout commands and the user's final dictionary substitutions.
 * No disk, network, editor access, logging or retained user strings.
 */
final class PostProcess {
  private PostProcess(){}
  static final int MEDICAL=1, ANATOMY=2, PATHOLOGY=4, ACRONYMS=8, MICROBIOLOGY=16,
      HOMOPHONES=32, NUMBERS=64, UNITS=128, DATES=256, TYPOGRAPHY=512, GRAMMAR=1024,
      HESITATIONS=2048, REPETITIONS=4096, FALSE_STARTS=8192, ALL=16383;
  static final int BALANCED=MEDICAL|ANATOMY|PATHOLOGY|ACRONYMS|MICROBIOLOGY|TYPOGRAPHY|HESITATIONS;
  static final int[] FLAGS={MEDICAL,ANATOMY,PATHOLOGY,ACRONYMS,MICROBIOLOGY,HOMOPHONES,
      NUMBERS,UNITS,DATES,TYPOGRAPHY,GRAMMAR,HESITATIONS,REPETITIONS,FALSE_STARTS};
  static final String[] LABELS={"Orthographe médicale","Anatomie","Pathologies","Sigles médicaux",
      "Microbiologie","Homophones en contexte médical","Nombres et décimales","Unités et posologies",
      "Dates et heures","Typographie française","Accords et conjugaison","Hésitations",
      "Mots répétés par inadvertance","Faux départs de phrase"};

  static Pattern re(String pattern){
    return Pattern.compile(pattern,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
  }
  static String change(String s,Pattern p,Function<Matcher,String> transform){
    Matcher m=p.matcher(s);
    StringBuilder result=null;
    int pos=0;
    while(m.find()){
      String value=transform.apply(m);
      if(value==null||value.equals(m.group()))continue;
      if(result==null)result=new StringBuilder(s.length()+8);
      result.append(s,pos,m.start()).append(value);
      pos=m.end();
    }
    return result==null?s:result.append(s,pos,s.length()).toString();
  }
  // Protected words are opaque boundaries. Neither the grammar nor the number
  // parser may join fragments across a protected token.
  private static final Pattern PROTECTED=re(
      "«[^»\\n]*(?:»|(?=\\n|$))|“[^”\\n]*(?:”|(?=\\n|$))|\"[^\"\\n]*(?:\"|(?=\\n|$))"
      +"|(?<!\\S)(?:(?:https?://|www\\.|mailto:)\\S+|[^@\\s]+@\\S+)"
      +"|\\b(?:dr|docteur|pr|professeur|monsieur|madame|mme|m)\\.?[ \\t]+[\\p{L}’'\\-]+"
      +"|\\b(?:épelle[rz]?|code[ \\t]+radio|je[ \\t]+corrige|remplace[rz]?|annule[rz]?)\\b[^.!?\\n]*");
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}\\p{N}]+(?:[-'’][\\p{L}\\p{M}\\p{N}]+){0,6}");
  private static final Pattern CAPITAL=Pattern.compile("([.!?][ \\u00a0\\u202f]+)(\\p{Ll})");
  private static final Pattern COLON=Pattern.compile("(?<=[\\p{L}\\p{M}\\p{N})»])[ \\u00a0\\u202f]*([:;?!])");
  private static final Pattern HORIZONTAL=Pattern.compile("[ ]{2,}");
  private static final Pattern EXTRA=Pattern.compile("(?<=[\\p{L}\\p{M}\\p{N})»])[ \\u00a0\\u202f]+(?=[,.](?!\\d))");
  private static final Pattern APO=Pattern.compile("(?<=\\p{L})'(?=\\p{L})");
  private static final Pattern MISSING=Pattern.compile("(?<=[\\p{L})])([,;:?!])(?=\\p{L})");
  private static final Pattern ABBREV=re("(?:\\b(?:dr|pr|etc|cf|env|ex|p|pp|art|vol|mme|mlle|vs|[a-z])|\\.\\.?)$");

  private static String typography(String s){
    String text=APO.matcher(EXTRA.matcher(HORIZONTAL.matcher(s).replaceAll(" ")).replaceAll("")).replaceAll("’");
    text=MISSING.matcher(text).replaceAll("$1 ");
    String before=text;
    text=change(text,COLON,m->{
      if(m.group(1).equals(":")){
        int i=m.end();
        if(i<before.length()&&(Character.isDigit(before.charAt(i))||before.charAt(i)=='/'))return null;
        return "\u00a0:";
      }
      return "\u202f"+m.group(1);
    });
    String normalized=text;
    return change(text,CAPITAL,m->{
      int i=m.start();
      if(i==0||m.group(1).startsWith(".")&&ABBREV.matcher(normalized).region(Math.max(0,i-12),i).find())return null;
      if(m.end()<normalized.length()&&Character.isUpperCase(normalized.charAt(m.end())))return null;
      return m.group(1)+m.group(2).toUpperCase(Locale.FRANCE);
    });
  }

  static String apply(String text,int mask){return apply(text,mask,null);}
  static String apply(String text,int mask,Predicate<String> protectedWord){
    if(text==null||text.isEmpty()||(mask&ALL)==0||text.length()>32768)return text;
    List<String> kept=new ArrayList<>();
    // Choose a sentinel absent from the draft. It cannot match a letter,
    // a digit or whitespace in any downstream rule.
    final String boundary="\uE3B1";
    if(text.contains(boundary))return text;
    String s=change(text,PROTECTED,m->{kept.add(m.group());return boundary;});
    if(protectedWord!=null){
      Map<String,Boolean> memo=new HashMap<>();
      // Keep placeholders in source order without parsing user content again.
      List<String> existing=new ArrayList<>(kept);kept.clear();
      int pos=0,which=0;
      StringBuilder buf=new StringBuilder(s.length());
      Matcher m=WORD.matcher(s);
      while(m.find()){
        if(!memo.computeIfAbsent(m.group(),protectedWord::test))continue;
        for(int i=pos;i<m.start();i++)if(s.charAt(i)==boundary.charAt(0))kept.add(existing.get(which++));
        buf.append(s,pos,m.start()).append(boundary);pos=m.end();kept.add(m.group());
      }
      while(which<existing.size())kept.add(existing.get(which++));
      s=buf.append(s,pos,s.length()).toString();
    }
    if((mask&(HESITATIONS|REPETITIONS|FALSE_STARTS))!=0)s=PostSpeech.clean(s,mask);
    if((mask&(MEDICAL|ANATOMY|PATHOLOGY|MICROBIOLOGY|ACRONYMS|HOMOPHONES))!=0)s=PostMedical.apply(s,mask);
    if((mask&GRAMMAR)!=0)s=PostSpeech.grammar(s);
    if((mask&(NUMBERS|UNITS|DATES))!=0)s=PostQuantities.format(s,mask);
    if((mask&TYPOGRAPHY)!=0)s=typography(s);
    if(!kept.isEmpty()){
      int pos=0;
      StringBuilder restored=new StringBuilder(text.length()+8);
      for(String value:kept){
        int next=s.indexOf(boundary,pos);
        if(next<0)return text;
        restored.append(s,pos,next).append(value);pos=next+1;
      }
      s=restored.append(s,pos,s.length()).toString();
      if(s.contains(boundary))return text;
    }
    return s.trim().isEmpty()?text:s;
  }
}
