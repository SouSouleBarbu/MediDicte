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
final class AuditGrammarFixtures {
  private AuditGrammarFixtures(){}
  static final String[] GROUPS={"nom","adjectif","verbe","etre","homophone"};
  private static final String[] COMMON={
    "Les ami>amis|Les fille>filles|Des livre>livres|Ces voiture>voitures|Mes affaire>affaires|Nos projet>projets|Vos réponse>réponses|Tes parent>parents|Ses chaussure>chaussures|Leurs enfant>enfants|Quelques minute>minutes|Plusieurs jour>jours|Deux place>places|Où sont les clé>clés|Quand partent les train>trains|Le voisins>voisin|Cette années>année|Une lettres>lettre|Mon ordinateurs>ordinateur|Un cadeaux>cadeau",
    "Une voiture blanc>blanche|Des enfants content>contents|Une porte ouvert>ouverte|Les chats noir>noirs|Une robe vert>verte|Des fleurs rouge>rouges|Un livre intéressante>intéressant|Les dernières places disponible>disponibles|Une soirée réussi>réussie|Ces maisons ancien>anciennes|Une veste léger>légère|Les billets gratuit>gratuits|Les réponses exact>exactes|Des enfants sage>sages|Une chambre clair>claire|Les gâteaux sucré>sucrés|Une histoire vrai>vraie|Un bol pleins>plein|La salle principal>principale|Des vacances réussi>réussies",
    "Je vient>viens|Tu prend>prends|Il écoutes>écoute|Nous partez>partons|Vous arrive>arrivez|Ils regarde>regardent|Elles mange>mangent|On fais>fait|Les enfants joue>jouent|Les voisins arrive>arrivent|Ma famille habitent>habite|Les élèves, ce matin, arrive>arrivent|Mes frères, eux, préfère>préfèrent|Nous était>étions|Vous avaient>aviez|Les filles chantait>chantaient|Demain je partiras>partirai|Mes amis viendra>viendront|Tu pourra>pourras|Les enfants du voisin court>courent",
    "Elle est arrivé>arrivée|Il est arrivée>arrivé|Ils sont rentré>rentrés|Elles sont arrivé>arrivées|Les enfants sont fatigué>fatigués|La fenêtre est ouvert>ouverte|Les portes sont fermé>fermées|Mon amie est venu>venue|Ma sœur est content>contente|Ces voitures sont neuf>neuves|Les places sont réservé>réservées|La lettre est envoyé>envoyée|Elle était prêt>prête|Ils étaient seul>seuls|Elles étaient assis>assises|La maison sera vendu>vendue|Les bagages seront livré>livrés|La réunion a été annulé>annulée|Les clés ont été retrouvé>retrouvées|Elles sont déjà rentré>rentrées",
    "Demain je vais a>à|Il habite a>à|Elle pense a>à|Nous sommes a>à|Il retourne a>à|On se retrouve a>à|Jusqu’ici, il y à>a|Elle en à>a|On en à>a|Il nous à>a|Ils en on>ont|Elles en on>ont|Tes parents on>ont|Les enfants on>ont|Elles son>sont|Les voisins son>sont|Je me demande ou>où|Je voudrais savoir ou>où|C’est la rue ou>où|Tu sais ou>où"
  };
  private static final String[] MEDICAL={
    "Des patient>patients|Les symptôme>symptômes|Plusieurs douleur>douleurs|Les examen>examens|Les antécédent>antécédents|Des résultat>résultats|Des soin>soins|Ces traitement>traitements|Les médecin>médecins|Les médicament>médicaments|Les infirmière>infirmières|Des trouble>troubles|Les analyse>analyses|Deux injection>injections|Où sont les ordonnance>ordonnances|Un patients>patient|La consultations>consultation|Une douleurs>douleur|Chaque examens>examen|Son traitements>traitement",
    "Une douleur abdominal>abdominale|Une maladie infectieux>infectieuse|Les examens complémentaire>complémentaires|Des signes clinique>cliniques|Un bilan normale>normal|Des résultats positif>positifs|Les douleurs musculaire>musculaires|Une pression artériel>artérielle|Les membres supérieur>supérieurs|Une fréquence cardiaques>cardiaque|Une prise régulier>régulière|Un examen physiques>physique|Une tension élevé>élevée|Une plaie ouvert>ouverte|Les antécédents personnel>personnels|Les symptômes digestif>digestifs|Une toux persistant>persistante|Des crises fréquent>fréquentes|Un traitement efficaces>efficace|Une infection viral>virale",
    "Les patients présente>présentent|La patiente signalent>signale|Le patient souffrent>souffre|Les symptômes apparaît>apparaissent|La douleur augmentent>augmente|Les douleurs persiste>persistent|Les examens montre>montrent|Les résultats confirme>confirment|Les traitements reste>restent|Les médecins recommande>recommandent|Les signes cliniques persiste>persistent|Le patient, ce matin, vont>va|Les patients, eux, consulte>consultent|Les symptômes était>étaient|La patiente avaient>avait|Les douleurs persistait>persistaient|Les examens sera>seront|Le patient reviendront>reviendra|Les résultats du bilan arrive>arrivent|Le médecin de garde demandent>demande",
    "La patiente est admis>admise|Les patientes sont hospitalisé>hospitalisées|Les patients sont sorti>sortis|Elle est suivi>suivie|Les symptômes sont apparu>apparus|La douleur est apparu>apparue|La tension est normal>normale|Les résultats sont négatif>négatifs|Les examens sont prévu>prévus|La plaie est cicatrisé>cicatrisée|Les constantes sont normal>normales|Les douleurs sont localisé>localisées|Le patient est fatiguée>fatigué|Elle était hospitalisé>hospitalisée|Les patients étaient stable>stables|La consultation sera reporté>reportée|Les analyses seront réalisé>réalisées|La patiente a été opéré>opérée|Les soins ont été effectué>effectués|La fracture est bien consolidé>consolidée",
    "Le patient se plaint de douleurs a>à|Elle a mal a>à|Allergie a>à|Le patient a mal a>à|Un traitement adapté a>à|Une réaction allergique a>à|Le médecin pense a>à|La patiente est a>à|L’infirmière lui à>a|Le patient lui à>a|Le docteur en à>a|Le médecin en à>a|Les médecins on>ont|Les infirmières on>ont|Les résultats son>sont|Les patients son>sont|Les examens son>sont|Les symptômes son>sont|La patiente demande ou>où|La région du corps ou>où"
  };
  private static final String[] CLEAN_COMMON={
    "Il est à|Elle a raison|Nous sommes là|Je sais où|Tu veux du thé ou|Il joue du piano ou|Il range son|Il parle de son|Il se demande si on|Je crois que tu es|Il les regarde|Elle les écoute|Tu les vois|On les cherche|Nous les avons|Leur père est|Leurs parents sont|Ma mère et mon père arrivent|Les voisins de mon frère sont|Le jardin des voisins est",
    "Où sont les enfants|Quand arrivent les invités|Que disent les amis|Que fait le voisin|Elles se sont dit bonjour|Elles se sont parlé hier|Les filles ont mangé|Il les a vus|Elle a pris|Les lettres que tu as écrites|Un poids|Des noix|Un tapis|Les choix|Ces bijoux|Deux heures et demie|Les chaussures marron|Des yeux bleu clair|Un pantalon gris|Une femme médecin"
  };
  private static final String[] CLEAN_MEDICAL={
    "Le patient retourne à|Le patient en a déjà|Je vérifie son|Le médecin regarde son|Le patient demande si on|Le matin ou|Une fièvre ou|Douleur à droite ou|Il a une gêne à|Le médecin demande où|Le médecin les examine|Elle les prend|Les patients ont pris|Les patientes ont signalé|La patiente a reçu|Le nombre de consultations augmente|Les résultats du patient sont|Le résultat des analyses est|Une des patientes est|Le patient et sa sœur sont",
    "Où sont les patients|Quand arrivent les résultats|Que révèlent les analyses|Que montre le scanner|Les observations que nous avons faites|Absence de fièvre|Pas de douleurs|Les troubles de la marche|Les douleurs au repos|Des maux de ventre|Un abcès|Une prise par jour|Des allergies aux médicaments|Les examens de routine|Les traitements en cours|Des IRM|Un ECG|Une dose de 5 mL|Prendre deux comprimés de paracétamol|Traitement par amoxicilline"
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
    domain(correct,emit,"gram_audit_courant",COMMON,CLEAN_COMMON,seen);
    domain(correct,emit,"gram_audit_medical",MEDICAL,CLEAN_MEDICAL,seen);
    if(seen.size()!=480)throw new AssertionError("Nombre de phrases "+seen.size());
    emit.accept("gram_audit_info","v2,20 par groupe,nom/adjectif/verbe/etre/homophone,trace + juste . conservé ! autre,40 témoins par domaine");
    emit.accept("gram_audit_bench","PASS");
  }
}
