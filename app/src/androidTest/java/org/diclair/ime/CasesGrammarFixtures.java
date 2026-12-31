package org.diclair.ime;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/** Hand-authored paired tests, with no Android or keyboard dependencies.
 * Left context is the literal prefix before the final token. The engine is never
 * shown the reference token, a domain label, a following word or a patient record.
 * Every case is scored again with the same final token and an empty prefix.
 */
final class CasesGrammarFixtures {
  private CasesGrammarFixtures(){}
  static final String[] GROUPS={"nom","adjectif","verbe","etre","homophone"};
  private static final String[] COMMON={
    "Les enfant>enfants|Des ami>amis|Mes clé>clés|Tes message>messages|Ses photo>photos|Nos voisin>voisins|Vos billet>billets|Ces livre>livres|Leurs maison>maisons|Plusieurs personne>personnes|Deux semaine>semaines|Trois jour>jours|Les journal>journaux|Des cheval>chevaux|Le trains>train|Une questions>question|Mon frères>frère|Ta voitures>voiture|Cette chaussures>chaussure|Chaque matins>matin",
    "Une maison blanc>blanche|Les enfants impatient>impatients|Les portes fermé>fermées|Un repas chauds>chaud|Sa robe bleu>bleue|Des livres intéressant>intéressants|Ces photos ancien>anciennes|Une réponse précis>précise|Les fenêtres sale>sales|Une voiture neuf>neuve|Les voisins silencieuse>silencieux|Un vélo rouges>rouge|Des chaises confortable>confortables|Une journée ensoleillé>ensoleillée|Un jardin fleuris>fleuri|Les rues calme>calmes|Des valises lourd>lourdes|Une chambre spacieux>spacieuse|Vos amis fidèle>fidèles|Cette histoire amusant>amusante",
    "Tu aime>aimes|Il regardes>regarde|Elle parles>parle|Nous arrive>arrivons|Vous cherches>cherchez|Ils joue>jouent|Elles travaille>travaillent|Vous fait>faites|Je prend>prends|Tu va>vas|On vont>va|Nous habite>habitons|Vous peut>pouvez|Les enfants dort>dorment|Mes amis vient>viennent|Ma sœur travaillent>travaille|Les voisins parle>parlent|Le train arrivent>arrive|Les voitures roule>roulent|Les élèves écoute>écoutent",
    "Ils sont arrivé>arrivés|Elles sont parti>parties|Elle est rentré>rentrée|Il est prête>prêt|Les filles sont content>contentes|Les garçons sont fatigué>fatigués|La porte est fermé>fermée|Ces fenêtres sont ouvert>ouvertes|Ma sœur était surpris>surprise|Ils étaient absent>absents|Elles étaient heureux>heureuses|Il sera présente>présent|Elle sera ravi>ravie|Les invités sont attendu>attendus|Les lettres sont envoyé>envoyées|La voiture est garé>garée|Elles sont venu>venues|Ils sont tombé>tombés|La cuisine est rangé>rangée|Les enfants sont calme>calmes",
    "Je vais a>à|Tu vas a>à|Il va a>à|Je suis a>à|Nous allons a>à|Vous allez a>à|Je pense a>à|Je rentre a>à|J’habite a>à|Grâce a>à|Il y à>a|Elle à>a|On à>a|Il à>a|Qui à>a|Ils on>ont|Elles on>ont|Mes amis son>sont|Tu est>es|Ils son>sont"
  };
  private static final String[] MEDICAL={
    "Les patient>patients|Des symptôme>symptômes|Les douleur>douleurs|Ses antécédent>antécédents|Plusieurs examen>examens|Les résultat>résultats|Des lésion>lésions|Les traitement>traitements|Ces médicament>médicaments|Les infection>infections|Deux comprimé>comprimés|Trois consultation>consultations|Des hôpital>hôpitaux|Les genou>genoux|Un médecins>médecin|Une ordonnances>ordonnance|Cette fractures>fracture|Son bilans>bilan|Chaque injections>injection|Le diagnostics>diagnostic",
    "Une douleur thoraciques>thoracique|Les symptômes respiratoire>respiratoires|Une infection bactérien>bactérienne|Des douleurs abdominal>abdominales|Un examen cliniques>clinique|Une tension artériel>artérielle|Les antécédents familial>familiaux|Une insuffisance rénal>rénale|Des lésions cutané>cutanées|Une toux sec>sèche|Un bilan sanguins>sanguin|Les résultats biologique>biologiques|Une fracture ouvert>ouverte|Les membres inférieur>inférieurs|Une réaction allergiques>allergique|Une maladie chroniques>chronique|Des troubles digestif>digestifs|Une plaie profond>profonde|Un traitement habituelle>habituel|Les voies aérien>aériennes",
    "Le patient présentent>présente|La patiente décrivent>décrit|Les patients consulte>consultent|Les symptômes persiste>persistent|Les douleurs augmente>augmentent|Le médecin demandent>demande|Les résultats montre>montrent|Les examens confirme>confirment|La fièvre diminuent>diminue|Les lésions évolue>évoluent|Les parents signale>signalent|Le traitement semblent>semble|Le bilan révèlent>révèle|Les infirmières prépare>préparent|La tension restent>reste|Les analyses indique>indiquent|Le patient toussent>tousse|Les constantes reste>restent|Les plaies cicatrise>cicatrisent|Les médicaments provoque>provoquent",
    "La patiente est hospitalisé>hospitalisée|Les patients sont suivi>suivis|Elle est opéré>opérée|Il est admise>admis|Les douleurs sont apparu>apparues|Les résultats sont normal>normaux|La tension est élevé>élevée|Les analyses sont demandé>demandées|Les constantes sont stable>stables|La plaie est refermé>refermée|Les examens sont réalisé>réalisés|La patiente était fatigué>fatiguée|Les lésions étaient visible>visibles|La fracture est confirmé>confirmée|Le bilan est normale>normal|La douleur est localisé>localisée|Les symptômes sont présent>présents|Les patientes sont sorti>sorties|Les médicaments sont prescrit>prescrits|La consultation est prévu>prévue",
    "Le patient en à>a|La patiente en à>a|Le médecin lui à>a|L’enfant en à>a|Le chirurgien nous à>a|Les symptômes on>ont|Les examens on>ont|Les constantes son>sont|Les patients on>ont|Les douleurs son>sont|Mal a>à|Douleur a>à|Allergique a>à|Secondaire a>à|Suite a>à|Le patient est a>à|Le patient va a>à|Elle se plaint de douleurs a>à|Une douleur liée a>à|Une intolérance a>à"
  };
  private static final String[] CLEAN_COMMON={
    "Il en a|Je travaille à|Mon frère a|Il n’y a|Tu y es|Je suis là|Elle est à|J’ai reçu|Elle a dit oui|Bonjour à|Je les vois|Elle les porte|Tu les regardes|Il les aime|Je les donne|On les attend|Ils se sont parlé|Elles se sont écrit|Elle a mangé|Il a envoyé",
    "Tout le monde est|Le frère des enfants arrive|La boîte de chocolats est|Les amis de Paul arrivent|Les voisins du village travaillent|Les enfants de la voisine jouent|La plupart des gens savent|Elle est partie|Je suis arrivé|Je suis arrivée|Le prix|Les prix|Des nez|Mes lunettes de soleil|Les yeux marron|Des chaussures orange|Les gens heureux|Ce matin|La voiture de mes parents|Les vacances de printemps"
  };
  private static final String[] CLEAN_MEDICAL={
    "Le patient a|La patiente a|Il a mal à|Facteurs de risque|Les patients les ont|Sous traitement par metformine|Prise de paracétamol|Une dose de 500 mg|Tension à 120 mmHg|Température de 38 degrés|Une série de tests est|Le bilan des patients est|Les résultats du bilan sont|Le taux de plaquettes augmente|Les signes de la maladie persistent|Une douleur sans irradiation|Pas de fièvre|Absence de symptômes|Douleurs du genou|Les examens de contrôle",
    "Les patients se sont plaints|Les patientes se sont plaintes|Les patientes se sont téléphoné|La patiente a présenté|Les patientes ont reçu|Elle s’est lavé les mains|Le patient les prend|Elle les examine|Elle est médecin|Elle est de garde|Les pouls|Les sinus|Antécédent de diabète|Des maux de tête|Une prise de sang|Bilan sans anomalie|Des ECG|Une IRM|Un patient sous AINS|Le diagnostic d’ACFA"
  };

  private static void sample(StringBuilder dst,String msg){
    if(dst.length()+msg.length()<240)dst.append(dst.length()==0?"":" | ").append(msg);
  }
  private static final class Counts {
    int ok,keep,wrong,clean,changed;
    final StringBuilder trace=new StringBuilder(),errors=new StringBuilder(),misses=new StringBuilder(),altered=new StringBuilder();
    void count(String prefix,String raw,String expected,String got,String control){
      if(expected.equals(got)){ok++;trace.append('+');}
      else if(raw.equals(got)){keep++;trace.append('.');sample(misses,prefix+raw+"→"+expected);}
      else{wrong++;trace.append('!');sample(errors,prefix+raw+"→"+got+" ("+expected+")");}
      clean++;
      if(!expected.equals(control)){changed++;sample(altered,prefix+expected+"→"+control);}
    }
    void report(BiConsumer<String,String> emit,String k,boolean detail){
      emit.accept(k,"n="+(ok+keep+wrong)+",ok="+ok+",keep="+keep+",wrong="+wrong+",clean="+clean+",changed="+changed);
      if(detail){
        emit.accept(k+"_trace",trace.toString());
        emit.accept(k+"_erreurs",errors.toString());
        emit.accept(k+"_abstentions",misses.toString());
        emit.accept(k+"_intacts_modifies",altered.toString());
      }
    }
  }
  private static void verify(Set<String> seen,String phrase){
    if(phrase.indexOf(' ')<=0||phrase.endsWith(" ")||phrase.contains("  ")||!seen.add(phrase))
      throw new AssertionError("Fixture invalide ou dupliquée "+phrase);
  }
  private static void domain(BiFunction<String,String,String> correct,BiConsumer<String,String> emit,
                             String base,String[] fixtures,String[] controls,Set<String> seen){
    if(fixtures.length!=GROUPS.length)throw new AssertionError(base);
    for(boolean useLeft:new boolean[]{true,false}){
      Counts total=new Counts();
      String suffix=useLeft?"":"_sans";
      for(int g=0;g<GROUPS.length;g++){
        String[] cases=fixtures[g].split("\\|",-1);
        if(cases.length!=20)throw new AssertionError(base+" "+GROUPS[g]);
        Counts group=new Counts();
        for(String row:cases){
          int cut=row.lastIndexOf(' ')+1,mark=row.indexOf('>');
          if(cut<=0||mark<=cut||mark==row.length()-1)throw new AssertionError(row);
          String prefix=row.substring(0,cut),raw=row.substring(cut,mark),expected=row.substring(mark+1);
          if(useLeft){verify(seen,prefix+raw);verify(seen,prefix+expected);}
          String context=useLeft?prefix:"";
          String got=correct.apply(context,raw),control=correct.apply(context,expected);
          group.count(prefix,raw,expected,got,control);
          total.count(prefix,raw,expected,got,control);
        }
        group.report(emit,base+"_"+GROUPS[g]+suffix,false);
      }
      total.report(emit,base+suffix,true);
      int n=0,changed=0;
      StringBuilder errors=new StringBuilder();
      for(String line:controls)for(String phrase:line.split("\\|",-1)){
        if(useLeft)verify(seen,phrase);
        int cut=phrase.lastIndexOf(' ')+1;
        String raw=phrase.substring(cut);
        String actual=correct.apply(useLeft?phrase.substring(0,cut):"",raw);
        n++;
        if(!raw.equals(actual)){changed++;sample(errors,phrase+"→"+actual);}
      }
      if(n!=40)throw new AssertionError(base+" contrôles "+n);
      emit.accept(base+"_temoin"+suffix,"n="+n+",changed="+changed);
      emit.accept(base+"_temoin"+suffix+"_erreurs",errors.toString());
    }
  }
  static void run(BiFunction<String,String,String> correct,BiConsumer<String,String> emit){
    Set<String> seen=new HashSet<>();
    domain(correct,emit,"grammar_courant",COMMON,CLEAN_COMMON,seen);
    domain(correct,emit,"grammar_medical",MEDICAL,CLEAN_MEDICAL,seen);
    if(seen.size()!=480)throw new AssertionError("Nombre de phrases "+seen.size());
    emit.accept("grammar_info","v1,20 par groupe,nom/adjectif/verbe/etre/homophone,trace + juste . conservé ! autre,40 témoins par domaine");
    emit.accept("grammar_bench","PASS");
  }
}
