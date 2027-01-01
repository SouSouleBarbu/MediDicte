package org.diclair.ime;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** The non-boosted greedy transcript is always available as a fallback. */
final class BeamSafety {
  private static final Pattern MARKS=Pattern.compile("\\p{M}+");
  private static final Pattern WORD=Pattern.compile("[\\p{L}µμ]+|[0-9]+(?:[.,][0-9]+)?|[%±+/−-]");
  private static final Pattern RISK=Pattern.compile("ne|n|non|pas|jamais|sans|aucun[e]?|ni|avec|absence|absent[e]?|presence|present[e]?|positifs?|positives?|negatifs?|negatives?|gauche[s]?|droits?|droites?|bilateral[e]?s?|interne|externe|haut|bas|normal[e]?s?|anormal[e]?s?|hypo.*|hyper.*|allergi.*|contre|arret.*|suspend.*|suspension|perfusion.*|dose|dosage|ordonnance|traitements?|prescri.*|prend|prendre|administ.*|injection[s]?|medicaments?|comprime[s]?|ampoule[s]?|gouttes?|fois|un|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingts?|trente|quarante|cinquante|soixante|cent[s]?|mille|zero|demi[e]?|quart|mg|g|μg|mcg|ug|ml|l|cl|dl|mm|cm|m|kg|mmol|mol|ui|bpm|mmhg|[a-z]*grammes?|[a-z]*litres?|[a-z]*metres?|heures?|jours?|semaines?|mois|ans?|matin|soir|[%±+/−]|[0-9].*");
  private final Set<String> medicines=new HashSet<>();
  private int length=1;
  static String key(String s){
    return MARKS.matcher(Normalizer.normalize(s.toLowerCase(Locale.FRANCE),Normalizer.Form.NFD)).replaceAll("");
  }
  BeamSafety(Set<String> names){
    for(String name:names){
      if(name==null||name.isEmpty()||name.length()>120)continue;
      Matcher m=WORD.matcher(key(name));
      StringBuilder out=new StringBuilder();int n=0;
      while(m.find()&&n<5){
        if(!Character.isLetterOrDigit(m.group().charAt(0)))continue;
        if(n++!=0)out.append(' ');out.append(m.group());
      }
      if(n>0){length=Math.max(length,n);medicines.add(out.toString());}
    }
  }
  private boolean containsSensitive(String s){
    Matcher m=WORD.matcher(key(s));
    List<String> words=new ArrayList<>();
    while(m.find()){
      String w=m.group();
      if(RISK.matcher(w).matches())return true;
      if(Character.isLetterOrDigit(w.charAt(0)))words.add(w);
    }
    for(int i=0;i<words.size();i++){
      String phrase=words.get(i);
      if(medicines.contains(phrase))return true;
      for(int j=i+1;j<Math.min(i+length,words.size());j++){
        phrase+=" "+words.get(j);
        if(medicines.contains(phrase))return true;
      }
    }
    return false;
  }
  boolean review(String original,String candidate){
    if(original.equals(candidate))return false;
    // Refuse to silently change adjacent words in clinical instructions, too.
    return containsSensitive(original)||containsSensitive(candidate);
  }
}
