package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Synthetic fixtures only. No user text, contacts, learned preferences or editor access.
 * Each row's last word is the target. Reuse identical corruptions in the paired
 * condition without a prefix. Never reject a corrupted word because it is in a
 * dictionary: a valid accidental homograph is a real reason to abstain. */
final class TypoBenchmark {
  private TypoBenchmark(){}
  private static final String[] COMMON={
      "dire bonjour|je te remercie|merci beaucoup|à demain|le matin|à bientôt|la semaine|un message|tu es disponible|à quelle heure",
      "une bonne journée|la prochaine fois|avec plaisir|tu peux venir|à la maison|on se retrouve|je suis désolé|je vais arriver|je suis en retard|tout de suite",
      "le train|la voiture|dans la rue|à la gare|prends le métro|le prochain départ|sur la route|en voyage|un billet|un trajet direct",
      "le petit déjeuner|le repas|du fromage|un dessert|le restaurant|une table|les courses|un gâteau|dans la cuisine|une bouteille",
      "au travail|une réunion|le dossier|un projet|la prochaine étape|un appel|le contrat|la facture|des nouvelles|le nouveau bureau",
      "la famille|les enfants|une amie|la fête|le cadeau|un anniversaire|une surprise|les vacances|un souvenir|le mariage",
      "comment faire|cette question|ta réponse|le problème|une solution|tu peux expliquer|une autre idée|tout est possible|c’est important|tu as raison",
      "je peux passer|il faut attendre|on va regarder|je veux savoir|vous pouvez appeler|il faut choisir|je peux envoyer|tu vas trouver|il faut partir|je vais essayer",
      "pas encore|je suis déjà|il est toujours|je viens souvent|tu peux aussi|je suis vraiment|tout va bien|tu viens quand|je viens maintenant|on verra après",
      "mon téléphone|le magasin|la porte|à la fenêtre|le jardin|un livre|une photo|la musique|le cinéma|une petite place"
  };
  private static final String[] MEDICAL={
      "le patient|la patiente|un médecin|le dossier médical|une consultation|un examen|le diagnostic|le traitement|le bilan|la surveillance",
      "une douleur|de la fièvre|une fatigue|une toux|des nausées|des vomissements|un vertige|la diarrhée|une dyspnée|une céphalée",
      "un antécédent|une allergie|une infection|une inflammation|un traumatisme|une fracture|une entorse|une plaie|une brûlure|une lésion",
      "une tension|la pression artérielle|la fréquence cardiaque|une insuffisance|un infarctus|une hypertension|une thrombose|une embolie|une arythmie|une tachycardie",
      "un asthme|une bronchite|une pneumonie|la fréquence respiratoire|une saturation|une auscultation|un poumon|la respiration|une détresse|une ventilation",
      "le diabète|une glycémie|une anémie|une hémorragie|le taux de cholestérol|la créatinine|le poids|la température|une analyse|le prélèvement",
      "la radiographie|une échographie|un scanner|une imagerie|le résultat|une anomalie|une suspicion|une indication|une intervention|une opération",
      "la prise en charge|une prescription|un comprimé|une injection|une perfusion|une ordonnance|le dosage|une hospitalisation|un contrôle|la prévention",
      "le service des urgences|un infirmier|un chirurgien|un spécialiste|une pharmacie|un laboratoire|une clinique|un hôpital|une grossesse|une rééducation",
      "la douleur abdominale|une infection urinaire|une atteinte rénale|une douleur thoracique|une douleur aiguë|une maladie chronique|le membre supérieur|une origine digestive|un examen neurologique|une fonction hépatique"
  };
  private static final String DRUGS=
      "paracétamol amoxicilline metformine ibuprofène aspirine prednisone insuline furosémide "+
      "bisoprolol ramipril oméprazole atorvastatine apixaban rivaroxaban salbutamol lévothyroxine "+
      "tramadol morphine codéine céfixime azithromycine aciclovir terbinafine warfarine "+
      "sertraline venlafaxine amlodipine colchicine kétoprofène lidocaïne naproxène clopidogrel";
  private static final String ACRONYMS="ACFA AINS ECG IRM AVC HTA BPCO CRP NFS TSH DFG INR VIH IMC OAP ORL TDM CHU VEMS SpO2";
  private static final String UNITS="mg g kg µg mcg mg/kg mL ml mmol/L UI bpm mmHg cm mm mg/j 1g 2,5mg 120/80 38°C 0,9%";
  private static final String PROPER="Alice Camille Hugo Léa Thomas Lucas Chloé Inès Antoine Louise Jules Gabriel Manon Océane Paris Lyon Nantes Toulouse Bordeaux Marseille";
  private static final String[] KINDS={"inversion","omission","doublon","voisine"};
  private static final String[] ROWS={"azertyuiop","qsdfghjklm","wxcvbn"};
  private static final long SEED=590341L;

  private static String bare(String word){
    return Normalizer.normalize(word,Normalizer.Form.NFD).replaceAll("\\p{M}+","");
  }
  private static String typo(String word,int kind,Random random){
    int n=word.length(),i=random.nextInt(kind==0?n-1:n);
    if(kind==0){
      int options=n-1;
      while(word.charAt(i)==word.charAt(i+1)){
        if(--options==0)throw new AssertionError(word);
        i=(i+1)%(n-1);
      }
      return word.substring(0,i)+word.charAt(i+1)+word.charAt(i)+word.substring(i+2);
    }
    if(kind==1)return word.substring(0,i)+word.substring(i+1);
    if(kind==2)return word.substring(0,i+1)+word.substring(i);
    char original=bare(word).charAt(i);
    for(String row:ROWS){
      int col=row.indexOf(original);
      if(col<0)continue;
      int next=col==0?1:col==row.length()-1?col-1:col+(random.nextBoolean()?1:-1);
      return word.substring(0,i)+row.charAt(next)+word.substring(i+1);
    }
    throw new AssertionError("Touche inconnue "+word);
  }

  private static final class Counts {
    int ok,keep,wrong;
    void record(String expected,String raw,String actual){
      if(expected.equals(actual))ok++;
      else if(raw.equals(actual))keep++;
      else wrong++;
    }
    int total(){return ok+keep+wrong;}
    String report(){return "n="+total()+",ok="+ok+",keep="+keep+",wrong="+wrong;}
  }
  // Errors and timings describe lookup of a complete token, not a simulated keystroke.
  static void domain(TypoCorrector engine,Bundle out,String key,String[] rows,Set<String> seen,long seed){
    Random random=new Random(seed);
    Counts prefix=new Counts(),none=new Counts(),mixed=new Counts();
    Counts[] kinds={new Counts(),new Counts(),new Counts(),new Counts()};
    int changed=0,changedNone=0,clean=0;
    long[] ns=new long[400];
    StringBuilder errors=new StringBuilder(),misses=new StringBuilder(),falsePositives=new StringBuilder();
    for(String line:rows)for(String phrase:line.split("\\|")){
      int cut=phrase.lastIndexOf(' ')+1;
      String context=phrase.substring(0,cut),word=phrase.substring(cut);
      if(cut==0||word.length()<3||!seen.add(word))throw new AssertionError(phrase);
      clean++;
      String unchanged=engine.correct(context,word);
      if(!word.equals(unchanged)){
        changed++;
        sample(falsePositives,word+">"+unchanged);
      }
      if(!word.equals(engine.correct("",word)))changedNone++;
      for(int k=0;k<KINDS.length;k++){
        String raw=typo(word,k,random);
        if(raw.equals(word))throw new AssertionError("Faute absente "+word);
        long start=System.nanoTime();
        String actual=engine.correct(context,raw);
        ns[prefix.total()]=System.nanoTime()-start;
        prefix.record(word,raw,actual);
        kinds[k].record(word,raw,actual);
        if(raw.equals(actual))sample(misses,raw+">"+word);
        else if(!word.equals(actual))sample(errors,raw+">"+actual+"/"+word);
        none.record(word,raw,engine.correct("",raw));
        String flat=bare(raw);
        if(!flat.equals(raw)&&!flat.equals(word))mixed.record(word,flat,engine.correct(context,flat));
      }
    }
    if(clean!=100||prefix.total()!=400||none.total()!=400)throw new AssertionError("Taille "+key);
    out.putString(key,prefix.report()+",clean="+clean+",changed="+changed);
    out.putString(key+"_sans",none.report()+",clean="+clean+",changed="+changedNone);
    out.putString(key+"_sans_accents",mixed.report());
    for(int k=0;k<kinds.length;k++)out.putString(key+"_"+KINDS[k],kinds[k].report());
    out.putString(key+"_erreurs",errors.toString());
    out.putString(key+"_abstentions",misses.toString());
    out.putString(key+"_intacts_modifies",falsePositives.toString());
    Arrays.sort(ns);
    out.putString(key+"_us","p50="+ns[199]/1000+",p95="+ns[379]/1000+",max="+ns[399]/1000);
  }
  static void sample(StringBuilder buffer,String item){
    if(buffer.length()+item.length()+1>180)return;
    if(buffer.length()>0)buffer.append(' ');
    buffer.append(item);
  }
  private static void protectedWords(TypoCorrector engine,Bundle out){
    Random random=new Random(SEED+2);
    StringBuilder drugTypos=new StringBuilder();
    for(String drug:DRUGS.split(" "))for(int k=0;k<4;k++)sampleDrug(drugTypos,typo(drug,k,random));
    String[] groups={"drugs","drug_typos","acronyms","units","proper"};
    String[] context={"traitement par ","traitement par ","bilan ","dose de ","pour "};
    String[] cases={DRUGS,drugTypos.toString(),ACRONYMS,UNITS,PROPER};
    int total=0,changed=0,noPrefix=0;
    StringBuilder summary=new StringBuilder(),errors=new StringBuilder();
    for(int i=0;i<groups.length;i++){
      int n=0,c=0;
      for(String raw:cases[i].split(" ")){
        String actual=engine.correct(context[i],raw);
        if(!raw.equals(actual)){c++;sample(errors,raw+">"+actual);}
        if(i<2&&!raw.equals(engine.correct("",raw)))noPrefix++;
        n++;
      }
      total+=n;
      changed+=c;
      summary.append(',').append(groups[i]).append('=').append(c).append('/').append(n);
    }
    if(total!=220)throw new AssertionError("Taille du lot protégé "+total);
    out.putString("typo_bench_protected","n="+total+",changed="+changed+summary);
    out.putString("typo_bench_drugs_sans","n=160,changed="+noPrefix);
    out.putString("typo_bench_protected_erreurs",errors.toString());
  }
  private static void sampleDrug(StringBuilder b,String raw){
    if(b.length()>0)b.append(' ');
    b.append(raw);
  }
  static Set<String> fixtures(){
    Set<String> seen=new HashSet<>();
    for(String[] rows:new String[][]{COMMON,MEDICAL})for(String line:rows)for(String phrase:line.split("\\|"))
      seen.add(phrase.substring(phrase.lastIndexOf(' ')+1));
    for(String group:new String[]{DRUGS,ACRONYMS,UNITS,PROPER})seen.addAll(Arrays.asList(group.split(" ")));
    return seen;
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    Predictions.prepare(test.getTargetContext());
    long start=System.nanoTime();
    TypoCorrector engine=TypoCorrector.load(test.getTargetContext().getAssets());
    out.putLong("typo_bench_load_ms",(System.nanoTime()-start)/1_000_000);
    Set<String> seen=new HashSet<>();
    domain(engine,out,"typo_bench_courant",COMMON,seen,SEED);
    domain(engine,out,"typo_bench_medical",MEDICAL,seen,SEED+1);
    protectedWords(engine,out);
    out.putString("typo_bench_examples","bonjoru="+engine.correct("","bonjoru")+",medecni="+engine.correct("le ","medecni"));
    out.putString("typo_bench_info","v1,seed="+SEED+",100 words per domain,4 typos per word,exact match,protected=changed/total");
    out.putString("typo_bench","PASS");
  }
}
