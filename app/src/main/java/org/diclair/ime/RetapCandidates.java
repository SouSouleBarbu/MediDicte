package org.diclair.ime;

import android.content.Context;
import java.io.IOException;
import java.util.*;
import java.util.regex.*;

/** Alternatives for a complete word. No editor access or retained input. */
final class RetapCandidates {
  private RetapCandidates(){}
  private static final String[] NONE=new String[0];
  private static final Pattern FOLLOWING=Pattern.compile("[\\p{Zs}\\t]+([\\p{L}\\p{M}]+)");
  private static final Map<String,String[]> SOUNDS=new HashMap<>();
  static {
    for(String group:new String[]{
        "à a as","où ou","là la l’a l’as","ça sa","on ont","et est es ai ait",
        "ce se","ces ses c’est s’est","peu peut peux","mais mes met mets mai","leur leurs",
        "toux tous tout","fois foi foie","voix voie voit vois","verre vert vers ver",
        "mer mère maire","sang sans cent sent sens","compte conte comte","cou coup coût","temps tant",
        "quand quant qu’en","doit doigt dois","poids pois poix","pouls poux pou","pain pin peint",
        "cours court cour","tache tâche","sur sûr","côté côte cote","du dû","dès des",
        "pâte patte","mal mâle malle","pause pose","maux mots mot","air aire ère","dent dans",
        "chaîne chaine","événement évènement","clé clef","près prêt","au aux eau haut",
        "par part pars","prend prends","sous sou","ma m’a m’as","ta t’a t’as","mon m’ont",
        "ton t’ont thon","son sont","non nom n’ont","quel quelle quels quelles","si s’y ci",
        "eux œufs","an en","ni n’y","faim fin","fais fait faits","vain vin vingt vint",
        "point poing","date datte","père pair paire perd perds","plaine pleine","salle sale",
        "bal balle","prix pris prit","mort mord mors","champ chant","port porc pore",
        "dur dure","mètre mettre maître","peau pot","boue bout","gène gêne","taux tôt",
        "lait laid les","sein sain saint seing","panse pense","panser penser","goutte goûte",
        "reine rêne renne","scène saine seine","plaît plait plaie","œil oeil",
        "œdème oedème","cœur coeur chœur choeur","selles celle selle sel",
        "faux faut"}){
      String[] words=group.split(" ");
      for(String word:words)SOUNDS.put(WordRules.key(word),words);
    }
  }

  static String[] suggest(Context c,String left,String raw,String right,String[] recalled,
      String learned,WordRules rules,boolean context,boolean medical){
    TypoCorrector lex=TypoCorrector.current();
    if(c!=null){
      if(context)Predictions.prepare(c);
      if(lex==null)try{lex=TypoCorrector.load(c.getAssets());}catch(IOException ignored){}
    }
    return rank(lex,left,raw,right,recalled,learned,rules,context,medical);
  }

  static String[] rank(TypoCorrector lex,String left,String raw,String right,String[] recalled,
      String learned,WordRules rules,boolean context,boolean medical){
    if(raw==null||raw.length()>160)return NONE;
    String key=WordRules.key(raw);
    if(key.isEmpty())return NONE;
    String prior=context&&left!=null?left:"";
    String next="";
    if(context&&right!=null){
      Matcher m=FOLLOWING.matcher(right);
      if(m.lookingAt())next=WordRules.key(m.group(1));
    }
    SwipeContext.Hint hint=new SwipeContext.Hint(left,Collections.emptySet(),
        (context?SwipeContext.PHRASE:0)|(medical?SwipeContext.MEDICAL:0));
    Choices choices=new Choices(raw,key,rules==null?WordRules.NONE:rules,hint.kind!=0);
    String exact=choices.rules.replace(raw);
    if(!exact.equals(raw))choices.add(exact,1400,true);
    choices.add(learned,1200,false);
    if(recalled!=null)for(int i=0;i<Math.min(3,recalled.length);i++)
      choices.add(recalled[i],860-i*10,false);

    // A retap targets a finished word. Don't promote longer prefix matches
    // (e.g. "peut-être" when touching "peut") over ordinary corrections.
    String[] compounds=FrenchCompounds.complete(raw,NONE);
    if(compounds.length>0){
      String letters=TypeSuggestions.folded(key).replace("-","");
      for(int i=0;i<compounds.length;i++){
        String word=compounds[i];
        if(letters.equals(TypeSuggestions.folded(WordRules.key(word)).replace("-","")))
          choices.add(word,1100-i*10,false);
      }
    }
    if(key.indexOf('-')>=0)return choices.best(prior,next);

    if(!prior.isEmpty()){
      choices.add(GrammarCorrector.correct(prior,key),935,false);
      choices.add(AutoAccents.correct(prior,key,Predictions.model()),930,false);
    }
    String[] group=SOUNDS.get(key);
    if(group!=null){
      String likely=homophone(context?hint.y:"",next,group);
      for(int i=0;i<group.length;i++)
        choices.add(group[i],group[i].equals(likely)?950:630-i*8,false);
    }

    GrammarLexicon.Noun noun=GrammarLexicon.nouns.get(key);
    if(noun!=null)choices.add(noun.plural()?noun.singular():noun.many(),490,false);
    GrammarLexicon.Adj adj=GrammarLexicon.adjectives.get(key);
    if(adj!=null){
      for(String form:new String[]{adj.ms(),adj.fs(),adj.mp(),adj.fp()})
        choices.add(form,form.length()==key.length()+1&&form.equals(key+"s")?490:415,false);
    }
    if(lex!=null&&key.length()>=3&&key.length()<=28){
      lex.neighbours(key,choices);
      if(key.contains("oe"))lex.spelling(key.replace("oe","œ"),230,choices);
      if(key.endsWith("k"))lex.spelling(key.substring(0,key.length()-1)+"que",160,choices);
      if(key.endsWith("ks"))lex.spelling(key.substring(0,key.length()-2)+"ques",160,choices);
      if(key.endsWith("er"))lex.spelling(key.substring(0,key.length()-2)+"é",65,choices);
      if(key.startsWith("f"))lex.spelling("ph"+key.substring(1),100,choices);
      if(key.length()>=4&&!lex.knownSpelling(key))sounds(lex,key,choices);
    }
    return choices.best(prior,next);
  }

  // Only for unrecognized spellings. Try each change directly against the shared
  // lexicon, never recursively expand the result of a previous substitution.
  private static final String[][] ENDINGS={
    {"tion","sion"},{"sion","tion"},{"ssion","tion"},{"sien","cien"},
    {"ans","ance"},{"ens","ence"},{"ant","ent"},{"ent","ant"},{"é","er","ée"},
    {"è","ait","ais"},{"er","ée"},{"o","eau","au"},{"au","eau"},{"os","eaux"},
    {"in","ain","ein"},{"ai","ais","ait"},{"eur","eure"},{"e","er","ée"}
  };
  private static final String[][] SOFT_CHANGES={
    {"ph","f"},{"f","ph"},{"ch","sh"},{"sh","ch"},{"ks","x"},{"x","ks"},
    {"k","c","qu","ch"},{"qu","c","k"},{"c","qu"},{"z","s"},{"ss","c","ç"},
    {"s","ss","c","ç"},{"j","g","ge"},{"y","i"},{"i","y"},{"o","au","eau"},
    {"au","o"},{"ou","u"},{"an","en"},{"en","an"},{"in","ain","ein"},{"ai","é","è"},
    {"om","on"},{"on","om"},{"im","in"},{"em","en"},{"t","th"},{"r","rh"}
  };
  private static void sounds(TypoCorrector lex,String word,Choices sink){
    for(String[] variants:ENDINGS)if(word.endsWith(variants[0])){
      String base=word.substring(0,word.length()-variants[0].length());
      for(int i=1;i<variants.length;i++)lex.spelling(base+variants[i],66,sink);
    }
    int probes=0;
    for(String[] variants:SOFT_CHANGES){
      String from=variants[0];
      for(int p=word.indexOf(from);p>=0;p=word.indexOf(from,p+from.length())){
        for(int i=1;i<variants.length;i++){
          if(++probes>36)return;
          String candidate=word.substring(0,p)+variants[i]+word.substring(p+from.length());
          lex.spelling(candidate,from.length()>1||variants[i].length()>1?62:32,sink);
        }
      }
    }
  }

  // A following adjective can distinguish two nouns even after the same determiner.
  private static String homophone(String previous,String following,String[] group){
    return switch(following){
      case "rauque","enrouée","cassée","grave","aiguë","faible","éteinte","haute","basse" -> "voix";
      case "orale","veineuse","intraveineuse","respiratoire","publique","ferrée" -> "voie";
      case "sèche","grasse","productive","persistante","nocturne","chronique","irritative" -> "toux";
      case "artériel","veineux","rouge" -> "sang";
      case "hépatique","gras" -> "foie";
      case "radial","régulier","irrégulier","rapide","lent" -> "pouls";
      case "douloureux" -> "sein";
      case "corporel","moyen","initial","actuel","stable" -> "poids";
      case "à","pour" -> "prêt";
      case "de" -> group[0].equals("salle")?"salle":"près";
      case "opératoire" -> "salle";
      case "droite","gauche","droit" -> group[0].equals("sein")?"sein":"côté";
      case "les","ces","mes","tes","ses","nos","vos","leurs" -> "tous";
      default -> switch(previous){
        case "il","elle","on" -> "voit";
        case "je","tu" -> "vois";
        case "première","dernière","cette","chaque","plusieurs","deux","trois" -> "fois";
        case "seule" -> "fois";
        default -> "";
      };
    };
  }

  private record Candidate(String value,int score){}
  private static final class Choices implements TypoCorrector.Alternative {
    final String raw,key;
    final WordRules rules;
    final boolean medical;
    final Map<String,Candidate> candidates=new LinkedHashMap<>();
    Choices(String raw,String key,WordRules rules,boolean medical){
      this.raw=raw;this.key=key;this.rules=rules;this.medical=medical;
    }
    void add(String word,int score,boolean explicit){
      if(word==null||word.isEmpty()||rules.blocked(word))return;
      String value=explicit?word:rules.replace(TypeSuggestions.cased(word,raw));
      String id=WordRules.key(value);
      if(id.isEmpty()||id.equals(key)&&(!explicit||value.equals(raw))||rules.blocked(value))return;
      Candidate existing=candidates.get(id);
      if(existing==null||existing.score<score)candidates.put(id,new Candidate(value,score));
    }
    @Override public void accept(String word,int evidence,int frequency,boolean clinical){
      if(word.equals(key))return;
      int score=100+evidence+Math.min(150,frequency);
      if(medical&&clinical)score+=42;
      if(word.equals(key+"s")||key.equals(word+"s"))score=Math.max(score,485);
      if(evidence>=200)score+=125;
      add(word,score,false);
    }
    String[] best(String left,String right){
      if(candidates.isEmpty())return NONE;
      List<String> likely=left.isEmpty()?Collections.emptyList():
          Arrays.asList(Predictions.model().predict(left));
      String[] values=new String[3];
      int[] scores=new int[3];
      int size=0;
      for(Map.Entry<String,Candidate> entry:candidates.entrySet()){
        String word=entry.getKey();
        Candidate item=entry.getValue();
        int score=item.score;
        if(score<800){
          int position=likely.indexOf(word);
          if(position>=0)score+=110-10*position;
          if(!right.isEmpty()&&Arrays.asList(Predictions.model().predict(word+" ")).contains(right))score+=95;
        }
        int k=0;
        while(k<size&&scores[k]>=score)k++;
        if(k==3)continue;
        if(size<3)size++;
        for(int i=size-1;i>k;i--){scores[i]=scores[i-1];values[i]=values[i-1];}
        values[k]=item.value;
        scores[k]=score;
      }
      return Arrays.copyOf(values,size);
    }
  }
}
