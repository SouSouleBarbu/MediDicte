package org.diclair.ime;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only read-aloud prompts, never passed to the recognizer or the personal corrector. */
final class VoiceCalibration {
  private VoiceCalibration() {}

  // Alternate domains so even a short run gives a result in both.
  private static final String[] PRACTICE={
      "Je reçois le colis demain.",
      "La toux est grasse.",
      "Le train arrive à la gare.",
      "Le patient décrit une dyspnée.",
      "Nous avons une réunion demain.",
      "On entend des sibilants.",
      "Elle regarde la météo.",
      "La radiographie montre un épanchement.",
      "Je prends le tramway.",
      "Le bilan comprend un ionogramme.",
      "Le jardin est fleuri.",
      "La patiente signale des vertiges.",
      "La boîte aux lettres est vide.",
      "Le patient présente une dysphonie.",
      "On se retrouve à la bibliothèque.",
      "Je demande une échographie."
  };
  private static final String[] MEASURE={
      "Je reçois le colis lundi.",
      "Aujourd’hui, la toux est grasse.",
      "Le bus arrive à la gare.",
      "Le patient décrit une dyspnée d’effort.",
      "Nous avons une réunion cet après-midi.",
      "On entend des sibilants à l’auscultation.",
      "Il regarde la météo avant de partir.",
      "La radiographie montre un épanchement pleural.",
      "Le dossier est sur la table.",
      "La toux est sèche.",
      "Le travail avance grâce à ton aide.",
      "Le patient décrit une douleur thoracique.",
      "Je prends le prochain bateau.",
      "La respiration est régulière.",
      "La salle de réunion est libre.",
      "Le bilan biologique est disponible."
  };
  static final int SIZE=MEASURE.length;
  static String prompt(boolean measure,int index){
    return (measure?MEASURE:PRACTICE)[index];
  }
  static boolean medical(int index){return index%2!=0;}

  // Keep the accents, digits and word order. A decimal separator between digits is significant.
  private static final Pattern SEPARATORS=Pattern.compile("(?<![0-9])[.,]|[.,](?![0-9])|[^\\p{L}\\p{M}\\p{N}.,]+");
  private static String[] tokens(String phrase){
    String folded=Normalizer.normalize(phrase,Normalizer.Form.NFC).toLowerCase(Locale.FRANCE);
    String words=SEPARATORS.matcher(folded).replaceAll(" ").replace(',', '.').trim();
    return words.isEmpty()?new String[0]:words.split(" +");
  }
  private static int distance(String[] source,String[] hypothesis){
    int[] d=new int[hypothesis.length+1];
    for(int j=0;j<d.length;j++)d[j]=j;
    for(int i=1;i<=source.length;i++){
      int prev=d[0];
      d[0]=i;
      for(int j=1;j<d.length;j++){
        int old=d[j];
        int replace=prev+(source[i-1].equals(hypothesis[j-1])?0:1);
        d[j]=Math.min(replace,1+Math.min(old,d[j-1]));
        prev=old;
      }
    }
    return d[hypothesis.length];
  }
  static final class Score {
    final int words,rawErrors,personalErrors;
    Score(String expected,String raw,String personal){
      String[] reference=tokens(expected);
      words=reference.length;
      rawErrors=distance(reference,tokens(raw));
      personalErrors=distance(reference,tokens(personal));
    }
  }
  static String percent(int errors,int total){
    return total==0?"—":String.format(Locale.FRANCE,"%.1f %%",100.0*errors/total);
  }
}
