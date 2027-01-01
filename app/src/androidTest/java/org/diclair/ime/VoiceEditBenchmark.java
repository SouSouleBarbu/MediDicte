package org.diclair.ime;

import android.app.Instrumentation;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.os.Looper;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import org.json.JSONObject;

/** Fixed French transcripts and packaged synthetic speech. No recording or live editor. */
final class VoiceEditBenchmark {
  private VoiceEditBenchmark(){}

  // Each pair is the unprocessed transcript and the intended preview.
  // A repeated operand must keep the original preview until the user chooses.
  private static final String[] GROUPS={
      "correct","replace","delete","undo","undo_correct","undo_replace","control","ambiguous"};
  private static final int[] SIZES={10,10,5,5,5,5,6,4};
  private static final String[][] COMMON={
    {
      "Rendez-vous lundi, je corrige, mardi.|Rendez-vous mardi.",
      "Je prends le train, je corrige, bus.|Je prends le bus.",
      "On arrive demain, je corrige, vendredi.|On arrive vendredi.",
      "Le portail est bleu, je corrige, vert.|Le portail est vert.",
      "Merci. Je préfère marcher, je corrige, courir.|Merci. Je préfère courir.",
      "La réunion commence tôt, je corrige, tard.|La réunion commence tard.",
      "La fenêtre est ouverte, je corrige, fermée.|La fenêtre est fermée.",
      "Je réserve pour samedi, je corrige, dimanche.|Je réserve pour dimanche.",
      "La livraison est prévue ce soir, je corrige, matin.|La livraison est prévue ce matin.",
      "Le colis est lourd, je corrige, léger.|Le colis est léger."
    },{
      "La porte rouge est fermée, remplace rouge par verte.|La porte verte est fermée.",
      "Nous partons lundi matin. Remplace lundi par jeudi.|Nous partons jeudi matin.",
      "Il manque deux chaises, remplace deux par trois.|Il manque trois chaises.",
      "Je reviens en avion. Remplace avion par train.|Je reviens en train.",
      "Le spectacle commence à midi, remplace midi par minuit.|Le spectacle commence à minuit.",
      "La tasse est propre. Remplace tasse par bouteille.|La bouteille est propre.",
      "Je range les livres ici, remplace livres par dossiers.|Je range les dossiers ici.",
      "Nous avons choisi le petit modèle. Remplace petit par grand.|Nous avons choisi le grand modèle.",
      "Le bus arrive demain. Le trajet est court. Remplace demain par samedi.|Le bus arrive samedi. Le trajet est court.",
      "Le temps est frais ce matin, remplace frais par doux.|Le temps est doux ce matin."
    },{
      "Le dossier est prêt. Il faut le refaire. Supprime la dernière phrase.|Le dossier est prêt.",
      "Tu viens demain ? Je reste ici. Supprime la dernière phrase.|Tu viens demain ?",
      "Merci ! Le colis est là. Il est vide. Supprime la dernière phrase.|Merci ! Le colis est là.",
      "Le magasin ferme tôt. On peut attendre. Supprime la dernière phrase.|Le magasin ferme tôt.",
      "Je fais un essai. Supprime la dernière phrase.|"
    },{
      "Il pleut. Je prends un parapluie. Supprime la dernière phrase. Annule la suppression.|Il pleut. Je prends un parapluie.",
      "Nous sommes arrivés. Tout va bien. Supprime la dernière phrase. Annule la suppression.|Nous sommes arrivés. Tout va bien.",
      "Le pain est prêt. Il est chaud. Supprime la dernière phrase. Annule la suppression.|Le pain est prêt. Il est chaud.",
      "Je suis libre. Et toi ? Supprime la dernière phrase. Annule la suppression.|Je suis libre. Et toi ?",
      "Le colis est parti. Supprime la dernière phrase. Annule la suppression.|Le colis est parti."
    },{
      "On se voit demain, je corrige, samedi. Annule la correction.|On se voit demain.",
      "Je choisis le bleu, je corrige, vert. Annule la correction.|Je choisis le bleu.",
      "Le repas est servi, je corrige, prêt. Annule la correction.|Le repas est servi.",
      "La facture est payée, je corrige, envoyée. Annule la correction.|La facture est payée.",
      "Merci. Je reste ici, je corrige, dehors. Annule la correction.|Merci. Je reste ici."
    },{
      "Le train démarre. Remplace train par bus. Annule le remplacement.|Le train démarre.",
      "Je lis un livre. Remplace livre par journal. Annule le remplacement.|Je lis un livre.",
      "Mon vélo est noir, remplace noir par gris. Annule le remplacement.|Mon vélo est noir.",
      "Nous louons une maison. Remplace maison par chambre. Annule le remplacement.|Nous louons une maison.",
      "Le voyage est prévu mardi. Remplace mardi par jeudi. Annule le remplacement.|Le voyage est prévu mardi."
    },{
      "Je corrige ma copie avant de la rendre.",
      "Il remplace le joint par un autre modèle.",
      "La nouvelle facture remplace la précédente.",
      "Merci de ne pas supprimer la dernière phrase.",
      "Le professeur corrige les erreurs au tableau.",
      "Cette mise à jour annule la suppression automatique."
    },{
      "Le train part lundi et revient lundi. Remplace lundi par mardi.|Le train part lundi et revient lundi.",
      "Un sac bleu et un manteau bleu, remplace bleu par rouge.|Un sac bleu et un manteau bleu.",
      "Je viens demain. On repart demain. Remplace demain par vendredi.|Je viens demain. On repart demain.",
      "Le bureau est fermé et le portail est fermé. Remplace fermé par ouvert.|Le bureau est fermé et le portail est fermé."
    }
  };
  private static final String[][] MEDICAL={
    {
      "Douleur au genou gauche, je corrige, droit.|Douleur au genou droit.",
      "La toux est sèche, je corrige, grasse.|La toux est grasse.",
      "Le rythme est régulier, je corrige, irrégulier.|Le rythme est irrégulier.",
      "La douleur est faible, je corrige, modérée.|La douleur est modérée.",
      "Le bilan est stable, je corrige, normal.|Le bilan est normal.",
      "Le patient est assis, je corrige, debout.|Le patient est debout.",
      "Mobilité conservée, je corrige, réduite.|Mobilité réduite.",
      "La marche est possible, je corrige, difficile.|La marche est difficile.",
      "Le contrôle est prévu demain, je corrige, jeudi.|Le contrôle est prévu jeudi.",
      "Le pouls est rapide, je corrige, lent.|Le pouls est lent."
    },{
      "Douleur au genou gauche, remplace gauche par droit.|Douleur au genou droit.",
      "La cheville droite est gonflée. Remplace droite par gauche.|La cheville gauche est gonflée.",
      "La tension est normale, remplace normale par basse.|La tension est basse.",
      "Le patient décrit une gêne. Remplace gêne par douleur.|Le patient décrit une douleur.",
      "Le poignet droit est sensible, remplace poignet par coude.|Le coude droit est sensible.",
      "La plaie est propre. Remplace plaie par cicatrice.|La cicatrice est propre.",
      "Une toux nocturne persiste, remplace nocturne par matinale.|Une toux matinale persiste.",
      "Le bilan sanguin est disponible. Remplace sanguin par hépatique.|Le bilan hépatique est disponible.",
      "La douleur augmente. Le patient marche. Remplace augmente par diminue.|La douleur diminue. Le patient marche.",
      "La consultation est prévue lundi, remplace lundi par mardi.|La consultation est prévue mardi."
    },{
      "Le patient est calme. La toux persiste. Supprime la dernière phrase.|Le patient est calme.",
      "La marche est normale. Le genou est sensible. Supprime la dernière phrase.|La marche est normale.",
      "La fièvre diminue. Le bilan est stable. Contrôle demain. Supprime la dernière phrase.|La fièvre diminue. Le bilan est stable.",
      "Douleur au repos ? Gêne à la marche. Supprime la dernière phrase.|Douleur au repos ?",
      "Le patient présente une fièvre. Supprime la dernière phrase.|"
    },{
      "Le patient est stable. La toux diminue. Supprime la dernière phrase. Annule la suppression.|Le patient est stable. La toux diminue.",
      "Consultation ce jour. La marche est normale. Supprime la dernière phrase. Annule la suppression.|Consultation ce jour. La marche est normale.",
      "La douleur persiste. Le bilan est en cours. Supprime la dernière phrase. Annule la suppression.|La douleur persiste. Le bilan est en cours.",
      "La plaie est sèche. Contrôle demain ? Supprime la dernière phrase. Annule la suppression.|La plaie est sèche. Contrôle demain ?",
      "Le patient présente une fièvre. Supprime la dernière phrase. Annule la suppression.|Le patient présente une fièvre."
    },{
      "Douleur au coude droit, je corrige, gauche. Annule la correction.|Douleur au coude droit.",
      "La voix est rauque, je corrige, faible. Annule la correction.|La voix est rauque.",
      "Le bilan est rassurant, je corrige, stable. Annule la correction.|Le bilan est rassurant.",
      "La gêne est nocturne, je corrige, matinale. Annule la correction.|La gêne est nocturne.",
      "Le patient est assis. Le pouls est lent, je corrige, rapide. Annule la correction.|Le patient est assis. Le pouls est lent."
    },{
      "Douleur au bras droit. Remplace droit par gauche. Annule le remplacement.|Douleur au bras droit.",
      "Le souffle est court. Remplace court par régulier. Annule le remplacement.|Le souffle est court.",
      "La marche est lente, remplace lente par rapide. Annule le remplacement.|La marche est lente.",
      "La cicatrice est souple. Remplace souple par sensible. Annule le remplacement.|La cicatrice est souple.",
      "Le suivi est prévu vendredi. Remplace vendredi par jeudi. Annule le remplacement.|Le suivi est prévu vendredi."
    },{
      "Le médecin remplace le pansement par une compresse.",
      "Je corrige le compte rendu de consultation.",
      "Le patient corrige sa posture.",
      "La kinésithérapie ne remplace pas le suivi.",
      "La patiente souhaite supprimer la dernière phrase du courrier.",
      "La secrétaire annule la consultation de demain."
    },{
      "Douleur au bras gauche et au genou gauche. Remplace gauche par droit.|Douleur au bras gauche et au genou gauche.",
      "Le pouls est stable. Le bilan est stable. Remplace stable par normal.|Le pouls est stable. Le bilan est stable.",
      "La toux persiste et la fièvre persiste, remplace persiste par diminue.|La toux persiste et la fièvre persiste.",
      "Douleur au coude droit et au poignet droit. Remplace droit par gauche.|Douleur au coude droit et au poignet droit."
    }
  };

  private static String normalize(String s){
    // Keep accents, words and digits. Treat punctuation as token boundaries.
    return Normalizer.normalize(s,Normalizer.Form.NFC).toLowerCase(Locale.FRANCE)
        .replaceAll("[\\p{P}\\s\\p{Z}]+"," ").trim();
  }
  private static int expectedOrders(String group){
    return switch(group){
      case "correct","replace","delete"->1;
      case "undo","undo_correct","undo_replace"->2;
      case "control","ambiguous"->0;
      default->throw new AssertionError("Catégorie inconnue "+group);
    };
  }
  private static final class Score {
    int n,exact,norm,orders,applied,missed,extra,controls,preserved,ambiguous,confirmed;
    boolean add(String group,String target,VoiceEdits.Result result){
      n++;
      int expected=expectedOrders(group);
      boolean ask=group.equals("ambiguous");
      boolean state=result.pending==ask&&result.applied==expected;
      boolean same=state&&result.text.equals(target);
      boolean words=state&&normalize(result.text).equals(normalize(target));
      if(same)exact++;
      if(words)norm++;
      orders+=expected;
      applied+=Math.min(expected,result.applied);
      missed+=Math.max(0,expected-result.applied);
      extra+=Math.max(0,result.applied-expected);
      if(group.equals("control")){
        controls++;if(words)preserved++;
      }
      if(ask){
        ambiguous++;if(same)confirmed++;
      }
      return same;
    }
    String summary(){
      return "n="+n+",exact="+exact+",norm="+norm+",orders="+orders+",applied="+applied
          +",missed="+missed+",extra="+extra+",controls="+controls+",preserved="+preserved
          +",ambiguous="+ambiguous+",confirmed="+confirmed;
    }
  }
  private static String detail(String group,String raw,String expected,VoiceEdits.Result result)
      throws Exception{
    return new JSONObject().put("group",group).put("raw",raw).put("target",expected)
        .put("text",result.text).put("pending",result.pending).put("applied",result.applied)
        .put("orders",expectedOrders(group)).toString();
  }
  private static void text(Bundle out,String domain,String[][] cases)throws Exception{
    String prefix="voice_text_"+domain;
    Set<String> seen=new HashSet<>();
    Score total=new Score();
    for(int i=0;i<GROUPS.length;i++){
      String name=GROUPS[i];
      if(cases[i].length!=SIZES[i])throw new AssertionError(name);
      Score group=new Score();
      for(String row:cases[i]){
        String[] parts=row.split("\\|",-1);
        if(parts.length!=(name.equals("control")?1:2)||!seen.add(parts[0]))
          throw new AssertionError("Exemple invalide "+row);
        String raw=parts[0],target=parts[parts.length-1];
        VoiceEdits.Result result=VoiceEdits.parse(raw,Collections.emptyList());
        group.add(name,target,result);
        if(!total.add(name,target,result))
          out.putString(prefix+"_miss_"+total.n,detail(name,raw,target,result));
      }
      out.putString(prefix+"_"+name,group.summary());
    }
    if(total.n!=50)throw new AssertionError("Série incomplète "+domain);
    out.putString(prefix,total.summary());
  }
  private static short[] readPcm(AssetManager assets,String name)throws IOException{
    try(InputStream in=assets.open("voiceEdits/"+name+".pcm");
        ByteArrayOutputStream data=new ByteArrayOutputStream()){
      byte[] chunk=new byte[16384];
      for(int n;(n=in.read(chunk))!=-1;){
        data.write(chunk,0,n);
        if(data.size()>Segments.WINDOW*2)throw new IOException("Extrait trop long "+name);
      }
      if(data.size()==0||data.size()%2!=0)throw new IOException("PCM invalide "+name);
      short[] samples=new short[data.size()/2];
      ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
      return samples;
    }
  }
  private static void audio(AssetManager assets,Bundle out,Engine e)throws Exception{
    Score common=new Score(),medical=new Score();
    Set<String> seen=new HashSet<>();
    try(BufferedReader rows=new BufferedReader(new InputStreamReader(
        assets.open("voiceEdits/cases.tsv"),StandardCharsets.UTF_8))){
      for(String row;(row=rows.readLine())!=null;){
        if(row.trim().isEmpty())continue;
        String[] f=row.split("\t",-1);
        if(f.length!=4||!f[0].matches("(common|medical)(0[1-9]|10)")||!seen.add(f[0]))
          throw new IOException("Exemple de voix invalide "+row);
        String name=f[0],group=f[1],source=f[2],target=f[3];
        short[] pcm=readPcm(assets,name);
        long start=System.nanoTime();
        String raw=e.transcribe(pcm,pcm.length);
        long ms=(System.nanoTime()-start)/1000000;
        VoiceEdits.Result result=VoiceEdits.parse(raw,Collections.emptyList());
        Score total=name.startsWith("medical")?medical:common;
        total.add(group,target,result);
        out.putString("voice_sample_"+name,new JSONObject(detail(group,raw,target,result))
            .put("source",source).put("decode_ms",ms).toString());
      }
    }
    if(common.n!=10||medical.n!=10)throw new IOException("Série audio incomplète");
    out.putString("voice_audio_courant",common.summary());
    out.putString("voice_audio_medical",medical.summary());
  }
  static void run(Instrumentation test,Bundle out,Engine e)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))
      throw new AssertionError("Copie de vérification requise");
    if(Looper.myLooper()==Looper.getMainLooper())throw new AssertionError("Évaluation sur le thread UI");
    text(out,"courant",COMMON);
    text(out,"medical",MEDICAL);
    audio(test.getContext().getAssets(),out,e);
    out.putString("voice_edits_bench","PASS");
  }
}
