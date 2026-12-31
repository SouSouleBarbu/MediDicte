package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import java.util.Set;

/** Untouched evaluation set. Two fixed lists, separate seeds and paired contexts.
 * The last word of each phrase is the target, including short function words. */
final class TypoAudit {
  private TypoAudit(){}
  private static final long SEED=593906L;
  private static final String[] COMMON={
      "chaque jour|depuis hier|le mois|en mars|en juin|tout près|je ne sais|un bon sens|j’ai fini|il est venu",
      "je voulais dire|tu peux lire|pas du tout|il faut être très|ce sera pour|tu viens avec|pas de problème mais|tu peux faire sans|il ne reste rien|merci à vous",
      "je suis prête|il reste quelques minutes|on rentre|le mois prochain|tu es vraiment gentil|merci à chacun|pourquoi attendre davantage|nous avons|vous voulez|tu connais",
      "tu veux voyager|une autre chose|il y a plusieurs|on va aider|tu veux boire|on peut manger|je vais chercher|on va jouer|il préfère|on peut sortir",
      "je suis vraiment heureux|plusieurs personnes|un petit garçon|une petite fille|merci pour votre attention|les voisins|le conseil|une collègue|notre patron|un adulte",
      "une adresse exacte|la boîte|le téléphone portable|tu as reçu mon courriel|le navigateur|un nouveau fichier|les paramètres|une recherche|le réseau|un écran",
      "le samedi|cette année|le premier trimestre|la rentrée|la journée commence|une image apparaît|on attend patiemment|ce soir seulement|quelques jours|le besoin",
      "un peu de sucre|la farine|le poulet|une salade|les légumes|le beurre|une recette|les fruits|le poisson|un yaourt",
      "une course|le fleuve|au musée|la prochaine ligne|les montagnes|le stade|un parc naturel|une ville|le bateau traverse|le paysage change",
      "il faut éviter|je peux demander|on mange dehors|ça semble bizarre|tout va parfaitement|la première partie|un rendez-vous confirmé|je dois payer|une grande différence|un dernier détail"
  };
  private static final String[] MEDICAL={
      "le sein|la dent|la face|la rate|la bile|des poux|les cils|la voix|une sensation de faim|une grande soif",
      "le canal anal|une poussée avec acné|un coma|un flux|un épisode aigu|une peau fine|le côté sain|des maux|une peur|un doigt bleu",
      "une douleur au crâne|le cerveau|la moelle|le cuir chevelu|le menton|la langue|les lèvres|une narine|une oreille|le tympan",
      "la paroi|un cartilage|une artère|un vaisseau|une glande|le côlon|la vessie|le pancréas|la prostate|un organe",
      "une allergie au pollen|après un effort|une angine virale|dans la poitrine|une toux grasse|le sinus|des crachats|une température normale|une expectoration|une crise de palpitations",
      "un faible appétit|une prise de poids récente|un régime|au réveil|les épaules|une douleur de la nuque|un ballonnement|une forte acidité|les selles|une sensation de nausée",
      "un contrôle annuel|un résultat positif|un résultat négatif|une valeur|une prise en charge rapide|une glycémie mesurée|une douleur de faible intensité|une nouvelle séance|un dépistage précoce|un examen visuel",
      "une poche|une aiguille|un pansement|la plaie est propre|une suture|un plâtre|une cicatrice sur la cuisse|une douleur du pouce|une marche avec appui|une douleur liée au mouvement",
      "en cabinet|en salle commune|un service|une entrée|le centre de secours|une demande de transport|une urgence|un suivi en pédiatrie|une consultation de cardiologie|un dossier de médecine",
      "un médicament|par voie orale|une maladie sévère|une posologie|une douleur musculaire|une maladie connue|une douleur légère|le risque est faible|une bonne tolérance|un effet secondaire"
  };
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    Predictions.prepare(test.getTargetContext());
    TypoCorrector engine=TypoCorrector.load(test.getTargetContext().getAssets());
    Set<String> seen=TypoBenchmark.fixtures();
    TypoBenchmark.domain(engine,out,"typo_audit_courant",COMMON,seen,SEED);
    TypoBenchmark.domain(engine,out,"typo_audit_medical",MEDICAL,seen,SEED+1);
    out.putString("typo_audit_info","v1,seed="+SEED+",100 targets per domain,20 four-letter words each,4 typos each,paired with/without prefix");
    out.putString("typo_audit","PASS");
  }
}
