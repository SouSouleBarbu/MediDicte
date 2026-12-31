package org.diclair.ime;

import java.util.*;
import java.util.regex.Pattern;
import static org.diclair.ime.GrammarLexicon.*;

/** Local agreement at a word boundary. No access to an editor, storage or network. */
final class GrammarCorrector {
  private GrammarCorrector(){}
  static void prepare(){nouns.size();}
  private static final Pattern WORD=Pattern.compile("[a-zàâäçéèêëîïôöùûüÿœæ]+");
  private static final Pattern WHITE=Pattern.compile("[\\p{Zs}\\t]+");
  private static final Pattern STOP=Pattern.compile("[\\r\\n.!?;…:,…/()«»\\[\\]\"“”]");
  private static final Set<String> PL=set("les des ces ses mes tes nos vos leurs aux plusieurs quelques certains certaines différents différentes divers diverses deux trois quatre cinq six sept huit neuf dix onze douze quinze vingt trente quarante cinquante cent mille tous toutes");
  private static final Set<String> SG=set("le la l un une ce cet cette mon ma ton ta son sa notre votre leur du au chaque aucun aucune quel quelle");
  private static final Set<String> PRON=set("je j tu il elle on nous vous ils elles qui lui leur me te se y en ne n ça ceci cela");
  private static final Set<String> CLITIC=set("ne n me te se s lui leur en y m t");
  private static final Set<String> PREP=set("à de d du des au aux pour chez par sous avec sans dans sur vers contre selon entre après avant depuis pendant parmi malgré lors");
  private static final Set<String> AVOIR=set("a ont avons avez avait avaient aura auront");
  private static final Set<String> ETRE=set("suis es est sommes êtes sont était étaient sera seront serais seriez serait seraient reste restent semble semblent paraît paraissent demeure demeurent devient deviennent");
  private static final Set<String> INTENS=set("très trop assez peu bien plus moins encore déjà toujours souvent vraiment particulièrement plutôt parfaitement relativement resté restée été pas récemment tellement aussi totalement légèrement");
  private static final Set<String> PROTECTED=set("mg ml kg mmol bpm mmhg cm mcg µg g l ui mgdl");
  private static final Set<String> RX=set("injection posologie prise dose doses dosage ordonnance comprimé comprimés gélule gélules médicament médicaments");
  private static final Set<String> PREPA=set("vais vas va allons allez vont aller suis es sommes êtes reste restes restez restons habite habites habitons habitent rentre rentres rentrons retourne arrive arrives arrivons pense penses pensons passe passer travaille travaillons travaillez part pars reviens viens commence commencez donner rendre prendre adresser adresse grâce lié liée liés liées mal face suite accès droit due dû dues dus allergique allergiques associé associée associés associées supérieur supérieure inférieur inférieure revoir rendez");
  private static final Set<String> NO_PLURAL=set("toux repas temps prix secours gens vacances frais parents lunettes nouvelles courses urgences règles selles antécédents résultats données constantes soins effets lettres affaires");
  private static final Set<String> TITLE=set("madame monsieur mme docteur dr professeur pr m madames");
  private static final Set<String> COORD=set("et ou ni");
  private static Set<String> set(String text){return new HashSet<>(Arrays.asList(text.split(" ")));}
  private static int person(String w){
    return switch(w){
      case "je","j" -> 0;
      case "tu" -> 1;
      case "il","elle","on","ceci","cela","ça" -> 2;
      case "nous" -> 3;
      case "vous" -> 4;
      case "ils","elles" -> 5;
      default -> -1;
    };
  }
  // Read only the end of the current clause. Do not cross a sentence, address or code.
  private static String[] tokens(String left){
    if(left==null||left.isEmpty())return null;
    char c=left.charAt(left.length()-1);
    if(!Character.isSpaceChar(c)&&c!='\t')return null;
    String tail=left.substring(Math.max(0,left.length()-140)).toLowerCase(Locale.FRENCH);
    java.util.regex.Matcher m=STOP.matcher(tail);
    int start=0;
    while(m.find())start=m.end();
    String s=tail.substring(start).replace('’',' ').replace('\'',' ').replace('\u00a0',' ').replace('\u202f',' ').trim();
    if(s.isEmpty())return null;
    String[] t=WHITE.split(s);
    return WORD.matcher(t[t.length-1]).matches()?t:null;
  }
  private static String at(String[] t,int i){return i>=0&&i<t.length?t[i]:"";}
  private static boolean plural(Noun n,String det){
    return n.singular().equals(n.many())?PL.contains(det):n.plural();
  }
  private static boolean feminine(Noun n,String det){
    if(det.equals("une")||det.equals("la")||det.equals("ma")||det.equals("cette"))return true;
    if(det.equals("un")||det.equals("le")||det.equals("ce"))return false;
    return n.feminine();
  }
  private static boolean det(String w){return PL.contains(w)||SG.contains(w);}
  private static boolean objectBefore(String[] t,int i){
    String prev=at(t,i-1);
    if(i==0)return false;
    if(PRON.contains(prev)||COORD.contains(prev)||infinitives.contains(prev)||ETRE.contains(prev))return true;
    if(prev.equals("pas")||prev.equals("déjà")||prev.equals("souvent")||prev.equals("puis"))return true;
    return nouns.containsKey(prev)||prev.equals("tout");
  }
  // Require a direct, uncoordinated subject, never a noun inside a prepositional phrase.
  private static int subject(String[] t,int i){
    if(i<0)return -1;
    String s=t[i],prev=at(t,i-1);
    int p=person(s);
    if(p>=0){
      if(COORD.contains(prev)&&i>1&&person(at(t,i-2))>=0)return -1;
      if(p==3||p==4){
        if(i>0&&(PRON.contains(prev)||nouns.containsKey(prev)||PREP.contains(prev)||verbs.containsKey(prev)||infinitives.contains(prev)))return -1;
      }
      return p;
    }
    Noun n=nouns.get(s);
    if(n==null||!det(prev)&&i!=0)return -1;
    int start=det(prev)?i-1:i;
    String before=at(t,start-1);
    if(PREP.contains(before)||COORD.contains(before)||PREP.contains(prev)&&!prev.equals("des")||
       start>0&&prev.equals("des")||start>0&&!before.equals("que")&&!before.equals("qu")&&!before.equals("si")&&!before.equals("quand"))return -1;
    if(start>0&&TITLE.contains(before))return -1;
    return plural(n,prev)?5:2;
  }
  private static String agreeVerb(int p,String raw){
    if(p<0)return null;
    List<String[]> rows=verbs.get(raw);
    if(rows==null)return null;
    String match=null;
    for(String[] row:rows){
      String word=row[p];
      if(raw.equals(word))return raw;
      if(match!=null&&!match.equals(word))return raw;
      match=word;
    }
    return match;
  }
  private static String copula(String[] t,int i,String raw){
    int j=i-1;
    if(j>=0&&(t[j].equals("ne")||t[j].equals("n")))j--;
    String subj=at(t,j);
    int p=subject(t,j);
    if(p<0||subj.equals("vous")||subj.equals("on")||subj.equals("je")||subj.equals("tu"))return raw;
    Adj a=adjectives.get(raw);
    if(a==null)return raw;
    boolean many=p==3||p==5;
    Noun noun=nouns.get(subj);
    boolean female=noun!=null?feminine(noun,at(t,j-1)):
        subj.equals("elles")||subj.equals("elle")||subj.equals("nous")&&a.exclusivelyFeminine(raw);
    if(subj.equals("nous")&&!t[i].equals("sommes"))return raw;
    return a.form(female,many);
  }
  private static String homophone(String[] t,int i,String raw){
    String last=t[i],before=at(t,i-1);
    if(raw.equals("a")){
      if(last.equals("tu"))return "as";
      if(last.equals("ils")||last.equals("elles"))return "ont";
      if(PREPA.contains(last)||last.equals("est")&&person(before)>=0||
         last.equals("sont")&&person(before)>=0||last.equals("vous")&&before.equals("rendez"))return "à";
    }
    if(raw.equals("à")){
      if(last.equals("tu"))return "as";
      if((last.equals("en")||last.equals("y")||last.equals("lui")||last.equals("nous")||
          last.equals("vous")||last.equals("leur"))&&subject(t,i-1)==2)return "a";
      if(last.equals("il")||last.equals("elle")||last.equals("on")||last.equals("y")&&before.equals("il"))return "a";
    }
    if(raw.equals("on")&&(last.equals("en")&&subject(t,i-1)==5||last.equals("ils")||last.equals("elles")||subject(t,i)==5))return "ont";
    if(raw.equals("son")&&(last.equals("ils")||last.equals("elles")||subject(t,i)==5))return "sont";
    if(raw.equals("ou")&&(last.equals("sais")||last.equals("savez")||last.equals("sait")||
        last.equals("ignore")||last.equals("vois")||last.equals("demande")||last.equals("pas")&&before.equals("sais")||
        last.equals("es")&&before.equals("tu")||last.equals("êtes")&&before.equals("vous")))return "où";
    if(raw.equals("ce")&&(last.equals("il")||last.equals("elle")||last.equals("on")||last.equals("ils")||last.equals("elles")))return "se";
    return null;
  }
  static boolean accentOnly(String a,String b){
    return a.equals("a")&&b.equals("à")||a.equals("à")&&b.equals("a")||
        a.equals("ou")&&b.equals("où");
  }
  static String correct(String left,String raw){
    if(raw==null||raw.isEmpty()||raw.length()>34||!WORD.matcher(raw).matches())return raw;
    String[] t=tokens(left);
    if(t==null)return raw;
    int i=t.length-1;
    String last=t[i],prev=at(t,i-1);
    if(PROTECTED.contains(raw)||TITLE.contains(last)||PROTECTED.contains(last)&&!nouns.containsKey(last))return raw;
    if((last.equals("les")||last.equals("le")||last.equals("la"))&&i>0&&person(prev)>=0)return raw;
    if(last.equals("par")&&prev.equals("traitement")||last.equals("de")&&RX.contains(prev))return raw;
    String hom=homophone(t,i,raw);
    if(hom!=null)return hom;
    // "en" may be a preposition before an unknown noun (en bois).
    // Only infer a verb across it after an explicit subject pronoun.
    if(last.equals("en")&&(person(prev)<0||nouns.containsKey(raw)))return raw;
    // Determiner + noun. "les" can also stand for a direct object.
    if(det(last)){
      Noun n=nouns.get(raw);
      boolean pronoun=last.equals("les")||last.equals("le")||last.equals("la")||last.equals("leur");
      if(pronoun&&objectBefore(t,i)&&(verbs.containsKey(raw)||infinitives.contains(raw)||n==null&&adjectives.containsKey(raw)))return raw;
      if(n!=null){
        if(PL.contains(last))return n.many();
        if(!n.plural()||NO_PLURAL.contains(raw))return raw;
        if(!matchesGender(last,n))return raw;
        return n.singular();
      }
      Adj a=adjectives.get(raw);
      if(a==null||raw.equals("même")&&last.equals("le")||last.equals("l"))return raw;
      if(PL.contains(last))return a.form(a.exclusivelyFeminine(raw),true);
      if(last.equals("une")||last.equals("la")||last.equals("ma")||last.equals("cette")||last.equals("sa")||last.equals("ta"))
        return a.form(true,false);
      if(last.equals("un")||last.equals("le")||last.equals("ce"))return a.form(false,false);
      return raw;
    }
    // Compound predicates with être, including a short adverb or negation.
    int head=i;
    while(head>0&&i-head<2&&INTENS.contains(t[head]))head--;
    if(head>0&&at(t,head+1).equals("été")&&AVOIR.contains(t[head]))return copula(t,head,raw);
    if(ETRE.contains(t[head]))return copula(t,head,raw);
    if(last.equals("ai")||last.equals("as")||last.equals("a")||last.equals("ont")||
        last.equals("avons")||last.equals("avez"))return raw;

    int subjectIndex=i;
    while(subjectIndex>0&&i-subjectIndex<2&&CLITIC.contains(t[subjectIndex]))subjectIndex--;
    int p=subject(t,subjectIndex);
    Adj a=adjectives.get(raw);
    Noun n=nouns.get(t[head]);
    String article=at(t,head-1);
    if(n!=null&&a!=null&&(det(article)||head==0)&&!COORD.contains(at(t,head-2))){
      if(head>=3&&(PREP.contains(at(t,head-2))||article.equals("du")||article.equals("des")||article.equals("aux")))return raw;
      String agreed=a.form(feminine(n,article),plural(n,article));
      if(raw.equals(agreed))return raw;
      if(head==i&&p>=0&&verbs.containsKey(raw)){
        String v=agreeVerb(p,raw);
        if(v!=null)return v;
      }
      return agreed;
    }
    if(p>=0){
      String verb=agreeVerb(p,raw);
      if(verb!=null)return verb;
    }
    // A qualifying adjective may intervene between a determiner and the noun.
    if(PL.contains(prev)&&adjectives.containsKey(last)&&nouns.containsKey(raw)
        &&(!nouns.containsKey(last)||last.equals("nouvelles"))&&!objectBefore(t,i-1))return nouns.get(raw).many();
    return raw;
  }
  private static boolean matchesGender(String det,Noun n){
    return switch(det){
      case "une","la","ma","ta","sa","cette","aucune","quelle" -> n.feminine();
      case "un","le","ce","cet","du","au","aucun","quel" -> !n.feminine();
      default -> true;
    };
  }
}
