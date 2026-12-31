package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import java.util.Set;

/** Final synthetic evaluation. Independent targets and independent random seeds.
 * Include short words even when a missing letter leaves only three characters. */
final class TypoFinal {
  private TypoFinal(){}
  private static final long SEED=592717L;
  private static final String[] COMMON={
      "ce soir|les deux|à midi|une heure et demie|la nuit|sur le quai|un café|le pain|avec du lait|il fait froid",
      "je te vois|elle veut|je vous aime|je suis chez|un peu plus|ils sont|tout va très vite|on est déjà loin|à mon avis|c’est trop",
      "mes amis|un film|mon frère|sa mère|la première page|maintenant il faut|un petit tour|au bout|sans doute|il arrive",
      "qui vient|je suis libre|le début|nous sommes|il est parti|je prends|je pense|les gens|à côté|mes parents",
      "le temps|le monde entier|il est tard|le programme|une pause|le parcours|il reste assez|à la poste|une lettre|ton vélo",
      "le chien|les chats|le bébé|mon fils aîné|un sourire|le visage|la bouche|la main|un imperméable|les yeux",
      "le jardin public|le parc|en bateau|le chemin|sur la terrasse|le marché|une boulangerie|un centre|à la campagne|le sable",
      "une idée intéressante|je voudrais|j’ai oublié|la prochaine occasion|il serait|nous sommes trois|ça suffit|on peut discuter|je vais répondre|ça me convient",
      "une erreur|ta décision|une expérience|le prix|une place gratuite|le calendrier|je suis content|un repas complet|une invitation|une promesse",
      "on ira ensemble|je viens rapidement|dans la matinée|une deuxième tentative|un colis en attente|la dernière version|la connexion|un ordinateur|le mot de passe|un document"
  };
  private static final String[] MEDICAL={
      "le bras|le pied|la main droite|le rein|le foie|un kyste|le col utérin|le fond|la peau|le coude",
      "la joue|le lobe|une veine|par voie|une zone|une masse|un choc|une chute|le pouls|le sang",
      "une crise|le début des signes|le gros orteil|le nerf|un test|un soin|un état|une perte|le mal de tête|le thorax",
      "un bruit|un bilan de santé|un examen initial|une phase|une cause|une toux sèche|les deux mains|un état stable|le côté gauche|un avis urgent",
      "la date|une dose|une prise|un taux|un acte|une visite|une sonde|le retour à domicile|un délai|une durée",
      "une bonne humeur|la douleur au ventre|la vision|une baisse|une hausse|une perte de force|une réponse motrice|une sensation de chaleur|un trouble de la mémoire|une alimentation",
      "un rythme|le muscle|le bassin|la colonne|un tendon|un doigt|la jambe|la colonne vertébrale|la hanche|une douleur au talon",
      "une analyse des urines|la fonction pulmonaire|une insuffisance veineuse|un trouble moteur|un trouble de la parole|un souffle|une paralysie faciale|une irritation|une perte de mobilité|une douleur diffuse",
      "une température élevée|un épisode documenté|une carence|une réaction|une cicatrisation|une fatigue intense|une déshydratation|des sueurs|des frissons|une fièvre modérée",
      "au repos|une demande|une ordonnance signée|le médecin traitant|une réanimation|la capacité|le contrôle prévu|un certificat|une hospitalisation prolongée|une chirurgie"
  };
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    Predictions.prepare(test.getTargetContext());
    TypoCorrector engine=TypoCorrector.load(test.getTargetContext().getAssets());
    Set<String> seen=TypoBenchmark.fixtures();
    TypoBenchmark.domain(engine,out,"typo_final_courant",COMMON,seen,SEED);
    TypoBenchmark.domain(engine,out,"typo_final_medical",MEDICAL,seen,SEED+1);
    out.putString("typo_final_info","v1,seed="+SEED+",100 targets per domain,short words included,4 typos each,paired with/without prefix");
    out.putString("typo_final","PASS");
  }
}
