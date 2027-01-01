package org.diclair.ime;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Text-only challenge performed AFTER freezing all search and ranking parameters.
 * The comparator checks equality after prediction. Not counted as audio. */
final class Controls04 {
 static final String[] ORDINARY={
 "J’ai pris un billet pour le théâtre.",
 "Le vin de la cave est excellent.",
 "Le service de traitement de texte est en panne.",
 "La prise de son est correcte.",
 "Une passion pour le cinéma et la lecture.",
 "Mon examen de conduite a lieu vendredi.",
 "Nous avons commandé des bandes dessinées.",
 "Il prend la ligne de train la plus directe.",
 "On a fermé la porte de droite.",
 "Je vais chez madame Lavallée demain.",
 "Il prend de la farine pour faire le pain.",
 "Le restaurant est près de la clinique.",
 "La patiente a un rendez-vous à la mairie.",
 "Il a acheté du pain, du lait et du vin.",
 "Les comprimés sont restés dans le placard.",
 "Il est sous la pluie devant la gare.",
 "Une ordonnance de la mairie interdit le stationnement.",
 "Les dossiers sont sur la table.",
 "Les médicaments sont dans la pharmacie.",
 "Nous avons besoin de deux piles et de trois lampes.",
 "Le patient a rendez-vous avec le docteur Amoxi-Cilline.",
 "Le courriel est envoyé à amoxi-cilline@exemple.fr.",
 "Prescription de cinq milligrammes sans renouvellement.",
 "Elle ne prend ni comprimés ni sirop.",
 "Le scanner de l’imprimante ne fonctionne plus.",
 "Ce groupe travaille sur une base de données.",
 "Le film a été tourné à Saint-Malo.",
 "Le premier groupe n’est pas encore arrivé.",
 "L’examen du dossier aura lieu à huis clos.",
 "Elle prépare des mots croisés pendant le voyage."
 };
 static void challenge(JSONArray all,SpanPhonetics04 engine,String group,String text,String expected)throws Exception {
  JSONObject item=new JSONObject().put("group",group).put("input",text).put("expected",expected);
  for(int k=0;k<4;k++){
   List<SpanPhonetics04.Pick> options=engine.propose(text,(k&1)!=0,k>=2);
   String result=options.isEmpty()?text:options.get(0).replace(text);
   item.put(PhoneticTest04.MODES[k],result);
  }
  all.put(item);
 }
 static void run(Context c,File root,SpanPhonetics04 engine)throws Exception{
  TreeSet<String> names=new TreeSet<>();
  try(BufferedReader br=new BufferedReader(new InputStreamReader(c.getAssets().open("pharma/terms.tsv"),StandardCharsets.UTF_8))){
   for(String line;(line=br.readLine())!=null;){
    if(line.startsWith("S\t")&&line.substring(2).matches("[\\p{L}]{9,16}"))names.add(line.substring(2));
   }
  }
  List<String> vocab=new ArrayList<>(names);Collections.shuffle(vocab,new Random(41037L));
  JSONArray all=new JSONArray();
  int taken=0;
  for(String word:vocab){
   int mid=word.length()/2;
   String alt="aeiou";int where=-1;
   for(int j=2;j<word.length()-2;j++) if(alt.indexOf(word.charAt(j))>=0&&(where==-1||Math.abs(j-mid)<Math.abs(where-mid)))where=j;
   if(where==-1)continue;
   String prefix="Prescription de ", expected=prefix+word+".";
   String split=word.substring(0,mid)+(taken%2==0?" ":"-")+word.substring(mid);
   String mis=word.substring(0,where)+alt.charAt((alt.indexOf(word.charAt(where))+1)%alt.length())+word.substring(where+1);
   challenge(all,engine,"split",prefix+split+".",expected);
   challenge(all,engine,"vowel",prefix+mis+".",expected);
   challenge(all,engine,"correct",expected,expected);
   if(++taken==60)break;
  }
  for(String item:ORDINARY)challenge(all,engine,"protected",item,item);
  AudioOnly04.check(all.length()==210);
  AudioOnly04.save(root,"Controls04.json",all);
 }
}
