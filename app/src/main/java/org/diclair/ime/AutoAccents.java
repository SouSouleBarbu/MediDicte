package org.diclair.ime;

import java.text.Normalizer;
import java.util.*;

/** Only accents change. No spelling rewrite and no medical inference from a single letter. */
final class AutoAccents {
  private AutoAccents(){}
  private static final Set<String> PREPOSITION=new HashSet<>(Arrays.asList(
      "suis","es","sommes","êtes","vais","vas","va","allons","allez","vont","aller",
      "reste","restes","restez","restons","retourne","rentre","arrive","arrives","arrivons",
      "habite","habites","habitent","pense","penses","penser","répondre","réponds",
      "grâce","jusqu","face","suite","accès","lié","liée","liés","liées","mal",
      "sujet","sujette","retour","rendez-vous","bientôt","associé","associée",
      "associées","associés","allergique","revoir","prendre","prescrire","passe","passer"));
  // Pairs for which a stripped spelling has no independent default interpretation here.
  private static final HashMap<String,String> DISTINCT=new HashMap<>();
  static{
    for(String w:("très déjà après bientôt malgré plutôt tôt aussitôt même être été "+
        "ça côté tête hôpital médecin médicale médical fièvre température nausées évolue "+
        "présente présentée prévu prévue résultat résultats réponse durée début arrêt "+
        "fatigué fatiguée intéressé désolé problème problèmes journée soirée première deuxième "+
        "traité traitée opérée opéré antécédents nécessité altération").split(" ")){
      String flat=fold(w);
      if(!w.equals(flat))DISTINCT.put(flat,w);
    }
  }
  private static String fold(String s){
    return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","");
  }
  static boolean possible(String raw){
    return "a".equals(raw)||"ou".equals(raw)||DISTINCT.containsKey(raw);
  }
  static String correct(String left,String raw,NextWords model){
    if(raw.isEmpty()||!possible(raw)||left.isEmpty()||!FrenchSpacing.pad(left.charAt(left.length()-1)))return raw;
    String context=NextWords.context(left);
    if(context.isEmpty())return raw;
    String last=context.substring(context.lastIndexOf(' ')+1);
    // The ranker's fallback for 'a' alone is intentionally NOT evidence of a preposition.
    if(raw.equals("a")){
      if(context.equals("je suis")||context.equals("tu es")||context.equals("nous sommes")||
         context.equals("vous êtes")||context.equals("il est")||context.equals("elle est")||
         context.equals("on est")||context.equals("rendez vous")||
         context.equals("rendez-vous")||context.equals("je vais")||context.equals("c'est"))return "à";
      if(!PREPOSITION.contains(last))return raw;
      if(last.equals("suis")||last.equals("mal")||last.equals("grâce")||last.equals("suite")||
          last.equals("face")||last.equals("vais")||last.equals("aller")||last.equals("accès"))return "à";
      return Arrays.asList(model.predict(left,"a",Collections.emptyList())).contains("à")?"à":raw;
    }
    if(raw.equals("ou"))return context.equals("tu es")||context.equals("vous êtes")||
        context.equals("je sais")||context.equals("sais pas")?"où":raw;
    String accented=DISTINCT.get(raw);
    if(accented==null)return raw;
    if((raw.equals("tete")&&context.equals("mal de"))||
       (raw.equals("deja")&&(last.equals("ai")||last.equals("j'ai")||last.equals("suis")||last.equals("a")))||
       (raw.equals("tres")&&(last.equals("est")||last.equals("suis")||last.equals("va")))||
       (raw.equals("ca")&&last.equals("comme"))||
       (raw.equals("ete")&&(last.equals("ai")||last.equals("j'ai")||last.equals("a")||last.equals("avons"))))return accented;
    // Particularly ambiguous homographs only use the explicit rules above.
    if(raw.equals("cote")||raw.equals("ete")||raw.equals("ca")||raw.equals("tot"))return raw;
    String[] options=model.predict(left,raw,Collections.emptyList());
    return options.length>0&&accented.equals(options[0])&&!Arrays.asList(options).contains(raw)?accented:raw;
  }
}
