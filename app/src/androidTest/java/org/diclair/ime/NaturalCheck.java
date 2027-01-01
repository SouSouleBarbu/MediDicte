package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import java.text.Normalizer;
import java.util.Collections;
import java.util.Locale;

/** Synthetic transcript pairs. "accepted" includes the automatic cases. */
final class NaturalCheck {
  private static final String[] COMMON={
      "Rendez-vous lundi… euh non mardi.|Rendez-vous mardi.|Rendez-vous lundi.",
      "Le départ est prévu vendredi. Pardon, samedi.|Le départ est prévu samedi.|Le départ est prévu vendredi.",
      "Nous sommes arrivés mercredi, je veux dire jeudi.|Nous sommes arrivés jeudi.|Nous sommes arrivés mercredi.",
      "Initialement en mai, euh non juin.|Initialement en juin.|Initialement en mai.",
      "La rentrée est en août... euh, non, septembre.|La rentrée est en septembre.|La rentrée est en août.",
      "Nous partirons samedi euh non dimanche matin.|Nous partirons dimanche matin.|Nous partirons samedi matin.",
      "Le sac est jaune, pardon rouge.|Le sac est rouge.|Le sac est jaune.",
      "Il prend le bus. Euh non, le train.|Il prend le train.|Il prend le bus.",
      "On voyage en avion, je voulais dire bateau.|On voyage en bateau.|On voyage en avion.",
      "Mon manteau est vert, euh non bleu.|Mon manteau est bleu.|Mon manteau est vert.",
      "Le vélo est blanc, je veux dire noir.|Le vélo est noir.|Le vélo est blanc.",
      "Lundi, euh non mardi soir.|Mardi soir.|Lundi soir.",
      "Il passe jeudi. Euh non. Vendredi. Merci.|Il passe vendredi. Merci.|Il passe jeudi. Merci.",
      "La robe est bleue, pardon verte.|La robe est verte.|La robe est bleue.",
      "Le spectacle commence à midi, je veux dire minuit.|Le spectacle commence à minuit.|Le spectacle commence à midi.",
      "Je prends le tram, euh non métro.|Je prends le métro.|Je prends le tram.",
      "Le départ est dans 5 jours, pardon 6 jours.|Le départ est dans 6 jours.|Le départ est dans 5 jours.|?",
      "Nous partons deux semaines, enfin trois semaines.|Nous partons trois semaines.|Nous partons deux semaines.|?",
      "Tourne à gauche, pardon à droite.|Tourne à droite.|Tourne à gauche.|?",
      "Salle 12, euh non 14.|Salle 14.|Salle 12.|?"
  };
  private static final String[] MEDICAL={
      "Douleur à droite… pardon à gauche.|Douleur à gauche.|Douleur à droite.|?",
      "Le patient a 65 ans… enfin 66 ans.|Le patient a 66 ans.|Le patient a 65 ans.|?",
      "Genou gauche, euh non droit.|Genou droit.|Genou gauche.|?",
      "La cheville droite, je voulais dire gauche.|La cheville gauche.|La cheville droite.|?",
      "Bras droit. Pardon, gauche.|Bras gauche.|Bras droit.|?",
      "Toux sèche, euh non grasse.|Toux grasse.|Toux sèche.|?",
      "Résultat négatif. Pardon, positif.|Résultat positif.|Résultat négatif.|?",
      "Examen normal, je veux dire anormal.|Examen anormal.|Examen normal.|?",
      "La douleur est présente, euh non absente.|La douleur est absente.|La douleur est présente.|?",
      "Rythme irrégulier, pardon régulier.|Rythme régulier.|Rythme irrégulier.|?",
      "Surveillance pendant 24 heures, enfin 48 heures.|Surveillance pendant 48 heures.|Surveillance pendant 24 heures.|?",
      "Délai de deux jours, euh non trois jours.|Délai de trois jours.|Délai de deux jours.|?",
      "Poids 68 kg, pardon 69 kg.|Poids 69 kg.|Poids 68 kg.|?",
      "Volume 10 mL, je veux dire 15 mL.|Volume 15 mL.|Volume 10 mL.|?",
      "Mesure 2,3 cm, euh non 2,4 cm.|Mesure 2,4 cm.|Mesure 2,3 cm.|?",
      "Pouls à 72 bpm, enfin 74 bpm.|Pouls à 74 bpm.|Pouls à 72 bpm.|?",
      "Dose 2,5 mg, euh non 1,5 mg.|Dose 1,5 mg.|Dose 2,5 mg.|?",
      "Contrôle mardi, pardon jeudi.|Contrôle jeudi.|Contrôle mardi.|?",
      "Bilan vendredi, euh non lundi.|Bilan lundi.|Bilan vendredi.|?",
      "Consultation en février, je veux dire mars.|Consultation en mars.|Consultation en février.|?"
  };
  private static final String[] COMMON_CONTROLS={
      "Il est enfin arrivé.","Je te demande pardon.","Elle vient lundi, enfin je crois.",
      "Je pars demain, euh non, je ne sais pas.","Ah non, ce n’est pas cela.",
      "Elle raconte « la veste est noire, pardon bleue ».","Excuse-moi, pardon pour tout.",
      "Je veux dire que la réunion est demain.","Lundi ou plutôt mardi ?","Nous sommes enfin dimanche.",
      "Pardon ? À droite de la rue.","Il vient mercredi, pas jeudi.","Je suis prêt, enfin presque.",
      "Les voyageurs prennent enfin le train.","Il porte du rouge, du bleu et enfin du jaune."
  };
  private static final String[] MEDICAL_CONTROLS={
      "La douleur à droite est non irradiée.","Le patient n’a pas de fièvre.",
      "La toux est enfin moins forte.","Elle a cinq ans et demi.","Pas de douleur à droite ni à gauche.",
      "Il dit « test négatif, euh non positif ».","La dose est de 2 mg, pardon 3 g.",
      "La tension est à 120/80, enfin 125/85.","La prise de 3 mg/kg, euh non 2 mg/kg.",
      "Aucune allergie connue, enfin je crois.","Il a reçu 1 500 mL, enfin 500 mL.",
      "Le résultat est non significatif.","La fièvre baisse enfin depuis lundi.",
      "Le patient dit non, pardon, il hésite.","Le bras droit et le pied gauche sont sensibles."
  };

  static String measure(boolean medical){
    String[] corpus=medical?MEDICAL:COMMON,controls=medical?MEDICAL_CONTROLS:COMMON_CONTROLS;
    int before=0,auto=0,asked=0,accepted=0,kept=0,preserved=0,undo=0;
    for(String line:corpus){
      String[] parts=line.split("\\|");
      String input=parts[0],expected=parts[1],original=parts[2];
      boolean confirm=parts.length==4;
      VoiceEdits.Result baseline=VoiceEdits.parse(input,Collections.emptyList(),false);
      if(!baseline.pending&&baseline.text.equals(expected))before++;
      VoiceEdits.Result initial=VoiceEdits.parse(input,Collections.emptyList(),true);
      if(!initial.pending&&initial.text.equals(expected))auto++;
      if(initial.pending&&initial.naturalPending&&initial.applied==0&&initial.changes.isEmpty())asked++;
      if(initial.pending!=confirm||initial.naturalPending!=confirm||confirm&&initial.applied!=0)
        throw new AssertionError("Confirmation incorrecte pour "+input);
      if(confirm){
        VoiceEdits.Result ignored=VoiceEdits.parse(input,Collections.singletonList(0),true);
        if(!ignored.pending&&ignored.text.equals(original)&&ignored.changes.isEmpty())kept++;
        if(!VoiceEdits.parse(input,Collections.singletonList(-2),true).text.equals(input))
          throw new AssertionError("Paroles modifiées après refus");
      }
      java.util.List<Integer> choices=confirm?Collections.singletonList(1):Collections.emptyList();
      VoiceEdits.Result edited=VoiceEdits.parse(input,choices,true);
      if(!edited.pending&&edited.text.equals(expected)&&edited.applied==1)accepted++;
      else throw new AssertionError("Résultat pour "+input+" obtenu "+edited.text);
      VoiceEdits.Result restored=VoiceEdits.parse(input+" Annule la correction.",choices,true);
      if(!restored.pending&&restored.text.equals(original)&&restored.changes.isEmpty())undo++;
      else throw new AssertionError("Restauration pour "+input+" obtenu "+restored.text);
    }
    for(String text:controls){
      VoiceEdits.Result r=VoiceEdits.parse(text,Collections.emptyList(),true);
      if(!r.pending&&r.applied==0&&r.text.equals(text))preserved++;
      else throw new AssertionError("Témoin modifié "+text);
    }
    if(asked!=kept)throw new AssertionError("Refus non respecté");
    return "n="+corpus.length+",before="+before+",auto="+auto+",asked="+asked+",accepted="+accepted
        +",kept="+kept+",controls="+controls.length+",preserved="+preserved+",undo="+undo;
  }
  static void run(Instrumentation test,Bundle out){
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))
      throw new AssertionError("Copie de test requise");
    out.putString("natural_courant",measure(false));
    out.putString("natural_medical",measure(true));
    out.putString("natural_bench","PASS");
  }

  // Two revisions and a control per domain. Compare against the same decoded
  // audio with and without natural revisions. No recording or live editor.
  private static final String[][] AUDIO={
      {"Rendez-vous lundi, euh non mardi.","Rendez-vous mardi.","lundi","mardi"},
      {"Je viens en train, pardon en bus.","Je viens en bus.","train","bus"},
      {"Je regarde le ciel bleu."},
      {"Douleur à droite, pardon à gauche.","Douleur à gauche.","droite","gauche"},
      {"Le patient a soixante-cinq ans, enfin soixante-six ans.","Le patient a 66 ans.","65 ans","66 ans"},
      {"La patiente décrit une toux sèche."},
      {"Nous partons vendredi, euh non samedi.","Nous partons samedi.","vendredi","samedi"},
      {"Je rentre en taxi, pardon en bus.","Je rentre en bus.","taxi","bus"},
      {"Je viens en avion, je veux dire en bateau.","Je viens en bateau.","avion","bateau"},
      {"La réunion est prévue le matin, pardon le soir.","La réunion est prévue le soir.","matin","soir"},
      {"Est-ce que tu viens lundi ou non ?"},
      {"Il a marqué un but."},
      {"Douleur au genou gauche, pardon droit.","Douleur au genou droit.","gauche","droit"},
      {"La toux est sèche, je veux dire grasse.","La toux est grasse.","sèche","grasse"},
      {"Le test est positif, pardon négatif.","Le test est négatif.","positif","négatif"},
      {"Le patient a quarante ans, enfin quarante et un ans.","Le patient a 41 ans.","40 ans","41 ans"},
      {"Le contrôle aura lieu lundi."},
      {"Il ne présente pas de fièvre."},
      {"Ma réservation est pour mardi, euh non jeudi.","Ma réservation est pour jeudi.","mardi","jeudi"},
      {"Nous voyageons en métro, pardon en taxi.","Nous voyageons en taxi.","métro","taxi"},
      {"Tu pars vendredi ou non ?"},
      {"La douleur est à gauche, je veux dire à droite.","La douleur est à droite.","gauche","droite"},
      {"La respiration est régulière, pardon irrégulière.","La respiration est irrégulière.","régulière","irrégulière"},
      {"Le bilan ne montre pas de fièvre."}
  };
  private static String words(String text){
    return Normalizer.normalize(text,Normalizer.Form.NFC).toLowerCase(Locale.FRANCE)
        .replaceAll("[\\p{P}\\s\\p{Z}]+"," ").trim()
        .replace("quarante et un","41").replace("quarante","40").replace("soixante cinq","65").replace("soixante six","66");
  }
  static void audio(Instrumentation test,Bundle out,Engine e)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))
      throw new AssertionError("Copie de test requise");
    int unsafe=0;
    for(int run=0;run<6;run++){
      int domain=run%2,size=run<2||run>=4?3:6;
      int decoded=0,source=0,before=0,auto=0,asked=0,accepted=0,preserved=0,controlWords=0;
      for(int j=0;j<size;j++){
        int i=run<2?domain*3+j:run<4?6+domain*6+j:18+domain*3+j;
        String[] row=AUDIO[i];
        short[] pcm=VoiceSpellingCheck.read(test,"natural"+(i+1));
        if(pcm.length==0)throw new AssertionError("Extrait de test vide");
        String raw=e.transcribe(pcm,pcm.length);
        out.putString("natural_fixture_"+(i+1),raw);
        if(!raw.trim().isEmpty())decoded++;
        if(words(raw).equals(words(row[0])))source++;
        VoiceEdits.Result baseline=VoiceEdits.parse(raw,Collections.emptyList(),false);
        VoiceEdits.Result initial=VoiceEdits.parse(raw,Collections.emptyList(),true);
        if(row.length==1){
          if(!initial.pending&&initial.applied==0&&initial.text.equals(raw.trim())){
            if(!initial.text.isEmpty())preserved++;
            if(words(initial.text).equals(words(row[0])))controlWords++;
          }else unsafe++;
          continue;
        }
        String target=words(row[1]);
        if(!baseline.pending&&words(baseline.text).equals(target))before++;
        if(!initial.pending&&initial.applied==1&&words(initial.text).equals(target))auto++;
        if(initial.applied>0){
          if(domain==1||initial.changes.size()!=1)unsafe++;
          else{
            VoiceEdits.Change c=initial.changes.get(0);
            if(!c.kind.equals("natural")||!words(c.before).equals(row[2])||!words(c.after).equals(row[3]))unsafe++;
          }
        }
        VoiceEdits.Result selected=initial;
        if(initial.naturalPending){
          asked++;
          selected=VoiceEdits.parse(raw,Collections.singletonList(1),true);
        }
        if(!selected.pending&&selected.applied==1&&words(selected.text).equals(target))accepted++;
      }
      out.putString((run<2?"natural_pcm_":run<4?"natural_extra_":"natural_blind_")+(domain==0?"courant":"medical"),
          "n="+size+",decoded="+decoded+",source="+source+",repairs="+(size*2/3)+",before="+before+",auto="+auto+
          ",asked="+asked+",accepted="+accepted+",controls="+(size/3)+",preserved="+preserved+",control_words="+controlWords);
    }
    if(unsafe!=0)throw new AssertionError("Rectification automatique imprévue sur voix synthétique");
    out.putString("natural_pcm","PASS");
  }
}
