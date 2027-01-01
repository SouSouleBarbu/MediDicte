package org.diclair.ime;

import java.util.*;
import java.util.regex.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

/** A bounded vocabulary of transcription confusions. A context is two adjacent
 * preceding words inside the same clause, never the text outside the dictation. */
final class VoiceProfile {
  static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+(?:[-’'][\\p{L}\\p{M}]+)*");
  private static final String[] GROUPS={
    "grâce grasse","voie voix","fois foi foie","fond fonds","cour cours court","mer mère maire",
    "colis coli collis","gare garre","réunion reunion","météo meteo","tramway tramwai",
    "fleuri fleurit","lettre lettres","bibliothèque bibliotheque","rendez-vous rendezvous",
    "cote côte côté","tache tâche","compte conte comte","près prêt","verre vert vers",
    "salle sale","balade ballade","paie paye","boulot bouleau","réveil réveille",
    "dyspnée dispnée dyspné","sibilants sibilant sibillants","épanchement epanchement",
    "ionogramme ionograme","vertiges vertige","dysphonie disphonie","échographie echographie",
    "auscultation oscultation","œdème oedème oedeme","céphalée cephalee","rythme rhytme"
  };
  private static final Map<String,Integer> group=new HashMap<>();
  static {
    for(int i=0;i<GROUPS.length;i++)for(String w:GROUPS[i].split(" "))group.put(w,i);
  }
  static boolean allowed(String a,String b){
    return !a.equals(b)&&group.containsKey(a)&&group.get(a).equals(group.get(b));
  }
  static final class Slot{
    final int start,end;
    final String word,context;
    Slot(Matcher m,String context){start=m.start();end=m.end();word=m.group();this.context=context;}
    String key(String source){
      try{
        byte[] raw=MessageDigest.getInstance("SHA-256").digest((context+" "+source).getBytes(StandardCharsets.UTF_8));
        return "w."+Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(raw,16));
      }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
  }
  private static final Pattern JOIN=Pattern.compile("[\\p{Zs}\\t]+");
  private static final Pattern GRACE_A=Pattern.compile("(?iu)^[\\s\\p{Zs}]+[aà]\\b");
  static List<Slot> slots(String raw){
    List<Slot> out=new ArrayList<>();
    Matcher m=WORD.matcher(raw);String a="",b="";int end=0;
    while(m.find()){
      if(!JOIN.matcher(raw).region(end,m.start()).matches()){a=b="";}
      String w=m.group();
      if(!a.isEmpty()&&group.containsKey(w)&&!(m.end()<raw.length()&&Character.isDigit(raw.charAt(m.end())))&&
          !(w.equals("grâce")&&GRACE_A.matcher(raw).region(m.end(),raw.length()).lookingAt())){
        out.add(new Slot(m,a+" "+b));
      }
      a=b;b=w.toLowerCase(Locale.FRENCH).replace('’','\'');end=m.end();
    }
    return out;
  }
  static final class Pair {
    final Slot slot;final String target;
    Pair(Slot slot,String target){this.slot=slot;this.target=target;}
    String label(){return slot.word+" → "+target;}
  }
  static Pair candidate(String raw,String expected){
    Matcher a=WORD.matcher(raw),b=WORD.matcher(expected);
    int index=-1;String target="";
    while(a.find()){
      if(!b.find())return null;
      if(a.group().equalsIgnoreCase(b.group()))continue;
      if(index>=0||!allowed(a.group(),b.group()))return null;
      target=b.group();index=a.start();
    }
    if(b.find()||index<0||!raw.replaceAll("[^0-9]","").equals(expected.replaceAll("[^0-9]","")))return null;
    for(Slot slot:slots(raw))if(slot.start==index)return new Pair(slot,target);
    return null;
  }
}
