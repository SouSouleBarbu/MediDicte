package org.diclair.ime;

import java.util.*;
import java.util.regex.*;

/** A bounded, adjacent repair. Unknown pairs are always left verbatim. */
final class NaturalRevision {
  static final String MARKER="euh+[\\s,.:;…–—]+non|(?:ou|oe|œ|eu|heu)\\s+non|pardon|enfin|je\\s+(?:veux|voulais)\\s+dire|ou\\s+plut[oô]t";
  final int from,to,end;
  final String value;
  final boolean confirm;
  private NaturalRevision(int from,int to,int end,String value,boolean confirm){
    this.from=from;this.to=to;this.end=end;this.value=value;this.confirm=confirm;
  }
  private static Pattern regex(String s){
    return Pattern.compile(s,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
  }
  private static final String SPACE="[\\p{Zs}\\t]+";
  private static final String EDGE="[\\p{L}\\p{M}\\p{N}_’'/+\\-]";
  private static final Pattern BREAK=regex("[\\p{Zs}\\t,.:;…–—]+");
  private static final Pattern WORD_BEFORE=regex("(?<!"+EDGE+")([\\p{L}\\p{M}]+)$");
  private static final String PREFIX="([aà]|le|la|les|un|une|en|du|au)"+SPACE;
  private static final Pattern WORD_AFTER=regex("(?:"+PREFIX+")?([\\p{L}\\p{M}]+)(?!"+EDGE+")");
  private static final Pattern PREFIX_BEFORE=regex("(?:^|\\s)"+PREFIX+"$");
  private static final Pattern CLINICAL=regex("\\b(?:patient\\w*|malade\\w*|m[ée]dic\\w*|soins?|douleurs?|examens?|"
      +"suivi|hospital\\w*|traitements?|prises?|prendre|administr\\w*|doses?|injections?|contr[ôo]les?|"
      +"op[ée]r\\w*|consultations?|comprim[ée]s?|perfusion\\w*|ordonnances?|fi[èe]vre|mg|ml|mmol|bilan\\w*|"
      +"allerg\\w*|prescri\\w*|arr[êe]t\\w*|n[ée]gati\\w*|pas|sans|aucun\\w*|jamais|ni|non|ne)\\b|\\d");
  private static final Map<String,Integer> CATEGORIES=new HashMap<>();
  private static final int SIDE=10;
  static {
    family(1,"lundi mardi mercredi jeudi vendredi samedi dimanche");
    family(2,"hier demain");
    family(3,"matin midi soir minuit");
    family(4,"janvier février mars avril mai juin juillet août septembre octobre novembre décembre");
    family(5,"rouge bleu vert noir blanc jaune orange violet gris rose marron bleue verte noire blanche violette grise");
    family(7,"bus train taxi métro tram vélo avion bateau car");
    family(SIDE,"gauche droit droite");
    family(11,"positif négatif");
    family(12,"positive négative");
    family(13,"présent absent");
    family(14,"présente absente");
    family(15,"normal anormal");
    family(16,"normale anormale");
    family(17,"présence absence");
    family(18,"oui non");
    family(19,"avec sans");
    family(20,"sèche grasse");
    family(21,"régulier irrégulier");
    family(22,"régulière irrégulière");
    family(23,"faible modérée intense forte");
  }
  private static void family(int id,String words){
    for(String word:words.split(" "))CATEGORIES.put(word,id);
  }

  // Never replace a digit in a decimal, a fraction, a range, or a complex unit.
  private static final String TENS="(?:vingt|trente|quarante|cinquante|soixante|quatre[- ]vingts?)";
  private static final String SMALL="(?:zéro|une?|deux|trois|quatre|cinq|six|sept|huit|neuf|dix(?:[- ](?:sept|huit|neuf))?|onze|douze|treize|quatorze|quinze|seize)";
  private static final String NUMBER="(?:[0-9]{1,6}(?:[.,][0-9]{1,4})?|"+TENS+"(?:[- ](?:et[- ])?"+SMALL+")?|"+SMALL+")";
  private static final String UNIT="(?:ans?|années?|mois|semaines?|jours?|heures?|minutes?|secondes?|fois|"
      +"milligrammes?|grammes?|microgrammes?|millilitres?|litres?|kilos?|comprimés?|gouttes?|"
      +"mg|[µμu]g|kg|g|m[lL]|[lL]|cm|mmhg|mm|bpm|ui|%|°c)";
  private static final String QUANTITY="("+NUMBER+")([\\p{Zs}\\t]*("+UNIT+"))?";
  private static final Pattern QUANTITY_BEFORE=regex("(?<!"+EDGE+")"+QUANTITY+"$");
  private static final Pattern QUANTITY_AFTER=regex(QUANTITY+"(?!"+EDGE+")");
  private static final Pattern PART_OF_NUMBER=regex("(?:[0-9][,.]?|[-+−/]|\\b(?:cent[s]?|mille|"+TENS+"|"+SMALL+"))[\\p{Zs}\\t]*$");
  private static final Pattern EXTRA_NUMBER=regex("[,.][0-9]|[\\p{Zs}\\t]*(?:[0-9/−+%]|\\b(?:cent[s]?|mille|et +demie?|"+TENS+"|"+SMALL+")\\b)");
  private static boolean sameUnit(String x,String y){
    if(x==null||y==null)return x==y;
    return x.equalsIgnoreCase(y)||x.equalsIgnoreCase(y+"s")||y.equalsIgnoreCase(x+"s");
  }

  static NaturalRevision find(StringBuilder draft,String raw,int start,int stop){
    int to=draft.length();
    while(to>0&&(Character.isSpaceChar(draft.charAt(to-1))||
        "\t,.:;…–—".indexOf(draft.charAt(to-1))>=0))to--;
    if(to==0||stop>=raw.length())return null;
    Matcher gap=BREAK.matcher(raw).region(stop,raw.length());
    if(!gap.lookingAt()||gap.end()==raw.length())return null;
    int after=gap.end();
    int offset=Math.max(0,to-180);
    String left=draft.substring(offset,to);
    boolean maybeNon=raw.substring(start,stop).matches("(?iu)(?:ou|oe|œ|eu|heu)\\s+non");
    Matcher quantity=QUANTITY_BEFORE.matcher(left);
    if(quantity.find()){
      if(maybeNon)return null;
      Matcher next=QUANTITY_AFTER.matcher(raw).region(after,raw.length());
      if(!next.lookingAt()||!sameUnit(quantity.group(3),next.group(3))||
          quantity.group(1).equalsIgnoreCase(next.group(1))||
          PART_OF_NUMBER.matcher(left.substring(0,quantity.start())).find()||
          EXTRA_NUMBER.matcher(raw).region(next.end(),raw.length()).lookingAt())return null;
      if(quantity.group(3)==null){
        // Avoid unqualified spoken numbers such as "un, enfin deux mots".
        if(!Character.isDigit(quantity.group(1).charAt(0))||!Character.isDigit(next.group(1).charAt(0)))return null;
        if(next.end()<raw.length()&&".,;!?…\n".indexOf(raw.charAt(next.end()))<0)return null;
      }
      String value=next.group();
      if(Character.isLowerCase(quantity.group(1).charAt(0)))
        value=value.substring(0,1).toLowerCase(Locale.FRANCE)+value.substring(1);
      return new NaturalRevision(offset+quantity.start(),to,next.end(),value,true);
    }

    Matcher before=WORD_BEFORE.matcher(left),next=WORD_AFTER.matcher(raw).region(after,raw.length());
    if(!before.find()||!next.lookingAt())return null;
    String old=before.group(1).toLowerCase(Locale.FRANCE),value=next.group(2).toLowerCase(Locale.FRANCE);
    Integer family=CATEGORIES.get(old);
    // Ambiguous ASR output is never automatic. Only propose a transport
    // when the same preposition is actually present on both sides.
    boolean maybeBus=family!=null&&family==7&&"en".equalsIgnoreCase(next.group(1))&&value.equals("but");
    if(maybeBus)value="bus";
    if(maybeNon&&(family==null||family!=1||!raw.substring(stop,after).trim().isEmpty()))return null;
    if(family==null||!family.equals(CATEGORIES.get(value))||old.equals(value))return null;
    if(next.group(1)!=null){
      Matcher prefix=PREFIX_BEFORE.matcher(left.substring(0,before.start()));
      if(!prefix.find()||!prefix.group(1).equalsIgnoreCase(next.group(1)))return null;
    }
    if(family==SIDE&&old.startsWith("droit")==value.startsWith("droit"))return null;
    boolean weak=raw.regionMatches(true,start,"enfin",0,5)||raw.regionMatches(true,start,"ou ",0,3);
    // “Puis enfin mardi” and ordinary alternatives are not orders.
    if(weak&&family<SIDE&&!maybeNon)return null;
    boolean sensitive=maybeNon||maybeBus||family>=SIDE||CLINICAL.matcher(left).find();
    return new NaturalRevision(offset+before.start(),to,next.end(),value,sensitive);
  }
}
