package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import java.util.Set;

/** Frozen separately from the development set. Each target and each additional
 * control occurs once. The "temoin" rows are valid inputs, never to be rewritten. */
final class TypoHoldout {
  private TypoHoldout(){}
  private static final long SEED=591803L;
  private static final String[] COMMON={
      "hier vers minuit|ce lundi|cet automne|au printemps|avant vendredi|chaque dimanche|au mois de janvier|la dernière minute|en ce moment|depuis longtemps",
      "je te souhaite|une belle soirée|les meilleurs souvenirs|un grand merci|je voulais simplement|on se parle|tout le monde|la bonne nouvelle|en toute confiance|quelle chance",
      "une adresse|le numéro|le courrier|le colis|une livraison|une commande|un paquet|le paiement|la banque|un achat",
      "la grande surface|le centre commercial|une petite boutique|une chemise|la veste|un pantalon|une paire de chaussures|la couleur|la bonne taille|un sac pratique",
      "à la plage|une piscine|une promenade|la montagne|un village|une rivière|dans la forêt|un magnifique paysage|le soleil|la pluie",
      "il faut prévoir|elle veut apprendre|nous allons dormir|il va falloir|tu peux travailler|tu peux rester|vous pouvez fermer|je veux réserver|tu peux commencer|on va prendre",
      "une carte|la valise|le prochain avion|la direction|un parking|prends la sortie|au prochain arrêt|la voiture électrique|une station|le voyage retour",
      "dans la chambre|la salle|le salon|sous la chaise|sur le canapé|la lumière|le ménage|la machine|la vaisselle|une serviette",
      "une chanson|une histoire|le spectacle|la dernière saison|une série|lire le journal|une équipe|un match|le concert|le cours de danse",
      "un peu moins|un peu mieux|tout à fait normal|il semble difficile|c’est facile|je suis certain|on est presque|il reste combien|tu peux venir directement|on reste finalement"
  };
  private static final String[] MEDICAL={
      "un symptôme|un malaise|une perte de connaissance|un épisode|des troubles|une confusion|une gêne persistante|une faiblesse|un début brutal|une amélioration",
      "une migraine|une convulsion|une paralysie|une neuropathie|une raideur|le réflexe|une crise nerveuse|une démence|une amnésie|une somnolence",
      "une dépression|une anxiété|un trouble du sommeil|un épisode maniaque|une insomnie|une agitation|un soutien psychologique|un stress|une phobie|une dépendance",
      "une éruption|un prurit|un eczéma|une dermatite|une rougeur|une cicatrice|une ulcération|une atteinte cutanée|un abcès|une allergie saisonnière",
      "un reflux|une gastrite|une constipation|une occlusion|une appendicite|une hépatite|le transit|un ulcère|une cirrhose|la vésicule",
      "une douleur lombaire|une tendinite|une luxation|une contracture|une arthrose|une arthrite|le genou|une épaule|la cheville|le poignet",
      "une tumeur|un cancer|une métastase|une biopsie|la chimiothérapie|une rémission|une récidive|un nodule|une atteinte osseuse|un dépistage",
      "une sinusite|une otite|une angine|une rhinite|une conjonctivite|une vision trouble|un écoulement|une obstruction nasale|la gorge|une douleur dentaire",
      "le dossier de soins|une évaluation|un abord veineux|un entretien|les constantes|une mesure|un examen complémentaire|un prélèvement sanguin|un examen physique|un suivi régulier",
      "une vaccination|une maladie infectieuse|un virus|une bactérie|une infection locale|une contamination|un facteur de risque|une maladie grave|une évolution favorable|une complication"
  };
  // Ten words per group. Include inflections, less common nouns, accents and
  // capitalized spellings, in addition to the 100 clean targets in each domain.
  private static final String[][] CLEAN_COMMON={
      {"le ","coquelicot camélia trèfle chèvrefeuille géranium myosotis noisetier pissenlit néflier nénuphar"},
      {"une ","épuisette passoire écumoire louche mandoline étagère fougère soupière casserole théière"},
      {"le ","manège péage belvédère viaduc dénivelé virage trottoir sentier tunnel parapet"},
      {"très ","pâle drôle gêné doré épais léger mouillé précis râleur habillé"},
      {"les ","étourneaux écureuils hérissons mésanges chevaux cerfs bouvreuils abeilles chamois agneaux"},
      {"nous ","irions chanterons arrivions écrivons pouvions espérons dépêchons vérifions attendons aimerions"},
      {"des ","pâtisseries chaussettes éclaircies bêtises récoltes récits remerciements récompenses souhaits progrès"},
      {"un ","canot canal chant champ crayon rayon panier palier conte compte"},
      {"pour ","Benoît Aurélie Nathalie Rémi Florian Maëlle Lucie Élodie Sébastien Gaëlle"},
      {"chez ","Renault Peugeot Carrefour Leclerc Auchan Decathlon Michelin Orange IKEA Monoprix"}
  };
  private static final String[][] CLEAN_MEDICAL={
      {"une ","dysphagie dysphasie dysurie dyspepsie dysarthrie dysphonie dystonie dysplasie dystrophie dyslexie"},
      {"un ","hématome hémangiome lymphome carcinome angiome mélanome gliome sarcome adénome fibrome"},
      {"une ","bradycardie bradypnée tachypnée polypnée orthopnée hypotension apnée cyanose syncope lipothymie"},
      {"une ","sténose scoliose fibrose cyphose lordose thrombopénie neutropénie leucopénie anurie oligurie"},
      {"une ","arthralgie myalgie névralgie lombalgie cervicalgie gonalgie otalgie odynophagie sciatalgie paresthésie"},
      {"une ","hypokaliémie hyperkaliémie hyponatrémie hypernatrémie hypoglycémie hyperglycémie hypocalcémie hypercalcémie acidose alcalose"},
      {"le ","péritoine pharynx larynx sternum rachis radius cubitus fémur péroné tibia"},
      {"un bilan ","TP EFR TEP EMG EEG ECBU GDS BNP PSA TSHus"},
      {"sous ","Doliprane Dafalgan Ventoline Augmentin Clamoxyl Lasilix Lovenox Spasfon Xanax Plavix"},
      {"sous ","clarithromycine doxycycline ceftriaxone gabapentine prégabaline escitalopram lorazépam valsartan losartan candésartan"}
  };

  private static void controls(TypoCorrector engine,Bundle out,String key,String[][] groups,Set<String> seen){
    int n=0,changed=0,without=0;
    StringBuilder errors=new StringBuilder(),plainErrors=new StringBuilder(),details=new StringBuilder();
    for(String[] pair:groups){
      int rowChanged=0;
      for(String word:pair[1].split(" ")){
        if(!seen.add(word))throw new AssertionError("Témoin réutilisé "+word);
        String actual=engine.correct(pair[0],word);
        if(!word.equals(actual)){
          rowChanged++;changed++;
          TypoBenchmark.sample(errors,word+">"+actual);
        }
        String plain=engine.correct("",word);
        if(!word.equals(plain)){
          without++;
          TypoBenchmark.sample(plainErrors,word+">"+plain);
        }
        n++;
      }
      if(details.length()>0)details.append('/');
      details.append(rowChanged);
    }
    if(n!=100)throw new AssertionError(key+" "+n);
    out.putString(key,"n="+n+",changed="+changed+",changed_sans="+without+",by10="+details);
    out.putString(key+"_erreurs",errors.toString());
    out.putString(key+"_erreurs_sans",plainErrors.toString());
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    Predictions.prepare(test.getTargetContext());
    TypoCorrector engine=TypoCorrector.load(test.getTargetContext().getAssets());
    Set<String> seen=TypoBenchmark.fixtures();
    TypoBenchmark.domain(engine,out,"typo_holdout_courant",COMMON,seen,SEED);
    TypoBenchmark.domain(engine,out,"typo_holdout_medical",MEDICAL,seen,SEED+1);
    controls(engine,out,"typo_holdout_temoin_courant",CLEAN_COMMON,seen);
    controls(engine,out,"typo_holdout_temoin_medical",CLEAN_MEDICAL,seen);
    out.putString("typo_holdout_info","v1,seed="+SEED+",100 targets and 100 additional controls per domain,paired with/without prefix");
    out.putString("typo_holdout","PASS");
  }
}
