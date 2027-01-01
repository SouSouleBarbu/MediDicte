package org.diclair.ime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Candidate generation only. Never apply a substitution or infer a drug from a diagnosis. */
final class PharmaCatalog {
  private static final Pattern LETTER=Pattern.compile("[\\p{L}\\p{M}]+");
  private static final Pattern SEPARATOR=Pattern.compile("[\\p{Zs}\\t'’\\-]+");
  private static final Pattern HAZARD=Pattern.compile("(?:^| )(?:pas|non|ni|avec|sans|ne|aucune?|jamais|absence|absente?|positif|positive|negatif|negative|droit[es]*|gauche[s]?|bilateral[es]*|hypo|hyper|normal[es]*|anormal[es]*|zero|un|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingts?|trente|quarante|cinquante|soixante|cent[s]?|mille|demi[e]?|quart|mg|ml|g|kg|ug|ui|mcg|mm|cm|mmol|mol|bpm|mmhg|dose|dosage|fois|jour[s]?|heure[s]?|semaine[s]?|mois|an[s]?|matin|soir|grammes?|milligrammes?|microgrammes?|litres?|millilitres?)(?: |$)");
  private static final Set<String> COMMON=new HashSet<>(Arrays.asList(("patient patiente patients patientes monsieur madame docteur ordonnance clinique examen traitement traitements matin demain hier soir merci bonjour travail rendez vous maladie douleurs douleur fievre bilan controle visite cabinet changement rendez vous adresse medecin medecins valeur mesure suite attention ici apres pour encore train lundi mardi mercredi jeudi vendredi samedi dimanche tout tres arrive gare livre maison voici ceci nouvelle retour ordonnance nouvelles clinique medicament rendez vous dose doses voie voix grace grasse toux gauche droite positif negatif reponse heure nom fille homme femme normal normale temps date datee internet identite telephone rendezvous demande dernier compte rendu").split(" ")));
  private static final Pattern MED=Pattern.compile("\\b(?:patient[es]*|symptom\\w*|douleur[s]?|fievre|toux|diagnosti\\w*|bilan|consultation|examen|antecedent[s]?|scanner|radio\\w*|clinique|hospital\\w*|sang|biologie|infection|allerg\\w*|auscultation|pulmonaire|cardiaque|pathologie|chronique|echo\\w*|irm|ecg|acfa|biopsie)\\b");
  private static final Pattern RX=Pattern.compile("\\b(?:ordonnance|renouvel\\w*|anticoagulant\\w*|antibiotique\\w*|medicament\\w*|traitement[s]?|prescri\\w*|comprime[s]?|gelule[s]?|milligramme[s]?|microgramme[s]?|mg|ml|mcg|posologie|doses?|injection[s]?|ampoule[s]?|administ\\w*|allerg\\w*|pre[nm]d\\w*|arret\\w*|substance[s]?|sous)\\b");
  private static final Pattern PERSON=Pattern.compile("(?:^| )(?:m|mme|dr|madame|monsieur|docteur|pr|professeur|prenom|appelle|nomme|nommee|chez) $");
  private static final Float STANDARD=1f, MEDICAL=.5f, DRUG=1.5f;
  private final Map<String,Float> base=new LinkedHashMap<>();
  final Map<String,Float> privatePhrases=new LinkedHashMap<>();
  private final Set<String> guard=new LinkedHashSet<>();
  private final Set<String> names=new HashSet<>();
  private final Map<String,List<String>> sounds=new HashMap<>();
  final Map<String,Float> baseView=Collections.unmodifiableMap(base);
  final Map<String,Float> privateView=Collections.unmodifiableMap(privatePhrases);
  final Set<String> guardView=Collections.unmodifiableSet(guard);
  volatile PharmaRules rules;
  volatile boolean rulesLoaded;

  static String key(String word){
    String s=Normalizer.normalize(word.toLowerCase(Locale.FRANCE),Normalizer.Form.NFD);
    StringBuilder out=new StringBuilder();boolean sep=false;
    for(int i=0;i<s.length();i++){
      char c=s.charAt(i);
      if(Character.getType(c)==Character.NON_SPACING_MARK)continue;
      if(c>='a'&&c<='z'||c=='œ'||c=='æ'){
        if(sep&&out.length()>0)out.append(' ');sep=false;
        if(c=='œ')out.append("oe");else if(c=='æ')out.append("ae");else out.append(c);
      }else sep=true;
    }
    return out.toString();
  }
  private static String phonetic(String k){
    String s=k.replace("ph","f").replace("th","t").replace("qu","k")
        .replace("eau","o").replace("au","o").replace("y","i").replace("x","ks")
        .replace("sh","ch").replace("ch","K").replace("ce","se").replace("ci","si").replace('c','k');
    if(s.endsWith("e")&&s.length()>5)s=s.substring(0,s.length()-1);
    StringBuilder b=new StringBuilder();
    for(int i=0;i<s.length();i++)if(i==0||s.charAt(i)!=s.charAt(i-1))b.append(s.charAt(i));
    return b.toString();
  }
  void readNames(InputStream source)throws IOException{
    BufferedReader r=new BufferedReader(new InputStreamReader(source,StandardCharsets.UTF_8));
    for(String line;(line=r.readLine())!=null;){
      if(line.length()<3||line.charAt(1)!='\t')throw new IOException("Entrée de spécialité invalide");
      String word=line.substring(2),k=key(word);
      if(k.isEmpty())continue;
      base.put(word,STANDARD);guard.add(word);names.add(k);
      if(k.length()>=6&&k.indexOf(' ')==-1&&!COMMON.contains(k))
        sounds.computeIfAbsent(phonetic(k),p->new ArrayList<>()).add(word);
    }
  }
  void readPrivate(InputStream source)throws IOException{
    BufferedReader r=new BufferedReader(new InputStreamReader(source,StandardCharsets.UTF_8));
    for(String line;(line=r.readLine())!=null;){
      if(line.length()<3||line.charAt(1)!='\t')throw new IOException("Terme médical invalide");
      char mode=line.charAt(0);String term=line.substring(2);
      if(mode!='G')privatePhrases.put(term,mode=='D'?DRUG:MEDICAL);
      if(mode=='D'||mode=='G'){guard.add(term);names.add(key(term));}
    }
  }
  void dropPrivatePhrases(){privatePhrases.clear();}
  boolean drug(String word){return word!=null&&names.contains(key(word));}
  private static boolean forbidden(String k){
    return k.length()<4||k.length()>55||COMMON.contains(k)||HAZARD.matcher(k).find();
  }
  private List<PharmaRules.Entry> entries(String k){
    PharmaRules index=rules;
    return index==null?Collections.emptyList():index.get(k);
  }
  List<String> alternatives(String raw){
    if(raw==null||raw.length()>66||!lexical(raw))return Collections.emptyList();
    String k=key(raw);
    if(forbidden(k))return Collections.emptyList();
    List<String> picks=new ArrayList<>(3);
    for(PharmaRules.Entry e:entries(k)){
      if(e.usual||(!e.drug&&!e.group)||forbidden(key(e.text)))continue;
      if(!picks.contains(e.text))picks.add(e.text);
      if(picks.size()>=3)return picks;
    }
    if(!names.contains(k)&&k.length()>=6&&k.indexOf(' ')==-1){
      List<String> bySound=sounds.get(phonetic(k));
      if(bySound!=null)for(String w:bySound)if(!picks.contains(w)&&picks.size()<3)picks.add(w);
    }
    return picks;
  }
  private static boolean lexical(String s){
    for(int i=0;i<s.length();i++){
      char c=s.charAt(i);
      if(!Character.isLetter(c)&&Character.getType(c)!=Character.NON_SPACING_MARK&&" -'’".indexOf(c)<0)return false;
    }
    return true;
  }
  private static final class Span {
    final int start,end; final String k;
    Span(Matcher m){start=m.start();end=m.end();k=key(m.group());}
  }
  private static final class Pick {
    final String text;final int score;final boolean drug;
    Pick(String text,int score,boolean drug){this.text=text;this.score=score;this.drug=drug;}
  }
  private static final Pattern NUMBERS=Pattern.compile("[0-9]+(?:[.,][0-9]+)?|[%+/−]");
  private static String quantities(String s){
    Matcher m=NUMBERS.matcher(s);
    StringBuilder b=new StringBuilder();
    while(m.find())b.append(m.group()).append('|');
    return b.toString();
  }
  private static final class Difference{
    final int first,end,score;
    final String target;
    Difference(int first,int end,int score,String target){
      this.first=first;this.end=end;this.score=score;this.target=target;
    }
  }
  // Align each independent transcript once. No rebuilding prefixes per token on long dictations.
  private static List<Difference> align(String raw,List<Span> spans,List<String> hypotheses){
    if(hypotheses==null||hypotheses.isEmpty())return Collections.emptyList();
    List<Difference> result=new ArrayList<>(8);
    String q=quantities(raw);
    for(int p=0;p<Math.min(8,hypotheses.size());p++){
      String h=hypotheses.get(p);
      if(h==null||h.length()>32768||raw.equals(h)||!quantities(h).equals(q))continue;
      String[] words=key(h).split(" ");
      int a=0,b=spans.size(),c=words.length;
      while(a<b&&a<c&&spans.get(a).k.equals(words[a]))a++;
      while(b>a&&c>a&&spans.get(b-1).k.equals(words[c-1])){b--;c--;}
      if(a==b||a==c||b-a>5||c-a>5)continue;
      String target=String.join(" ",Arrays.copyOfRange(words,a,c));
      if(!forbidden(target))result.add(new Difference(a,b,5-Math.min(p,4),target));
    }
    return result;
  }
  private static int evidence(List<Difference> hypotheses,int start,int end,String target){
    for(Difference h:hypotheses)if(h.first==start&&h.end==end&&target.equals(h.target))return h.score;
    return 0;
  }
  private static boolean boundary(String raw,int start,int end){
    return (start==0||!Character.isDigit(raw.charAt(start-1)))&&(end==raw.length()||!Character.isDigit(raw.charAt(end)));
  }
  PharmaLexicon.Review review(String raw,List<String> hypotheses,boolean medicines,boolean terms){
    if(raw==null||raw.isEmpty()||raw.length()>32768||raw.indexOf('@')>=0||raw.contains("://"))return null;
    List<Span> spans=new ArrayList<>();
    Matcher matcher=LETTER.matcher(raw);
    while(matcher.find())spans.add(new Span(matcher));
    List<Difference> acoustic=align(raw,spans,hypotheses);
    int best=-1;
    PharmaLexicon.Review found=null;
    for(int i=0;i<spans.size();i++){
      Span first=spans.get(i);
      if(first.k.isEmpty())continue;
      StringBuilder phrase=new StringBuilder();
      for(int j=i;j<spans.size()&&j<i+5;j++){
        Span last=spans.get(j);
        if(j>i){
          if(!SEPARATOR.matcher(raw).region(spans.get(j-1).end,last.start).matches())break;
          phrase.append(' ');
        }
        phrase.append(last.k);
        if(phrase.length()>55)break;
        String k=phrase.toString();
        if(forbidden(k)||!boundary(raw,first.start,last.end))continue;
        List<PharmaRules.Entry> matches=entries(k);
        List<String> soundsLike=medicines&&i==j&&k.length()>=6&&!names.contains(k)?sounds.get(phonetic(k)):null;
        boolean local=false;
        for(Difference h:acoustic)if(h.first==i&&h.end==j+1){local=true;break;}
        if(matches.isEmpty()&&soundsLike==null&&!local)continue;
        int left=first.start,right=last.end;
        while(left>0&&first.start-left<70&&".?!;\n".indexOf(raw.charAt(left-1))<0)left--;
        while(right<raw.length()&&right-last.end<70&&".?!;\n".indexOf(raw.charAt(right))<0)right++;
        String context=key(raw.substring(left,right));
        boolean rx=RX.matcher(context).find(),clinical=rx||MED.matcher(context).find();
        if(!clinical&&!local)continue;
        if(PERSON.matcher(key(raw.substring(Math.max(0,first.start-35),first.start))+" ").find())continue;
        List<Pick> choices=new ArrayList<>(4);
        for(PharmaRules.Entry e:matches){
          String target=key(e.text);
          boolean drug=e.drug||names.contains(target)||names.contains(k);
          if(!(drug?medicines:terms)||forbidden(target)||target.equals(k))continue;
          int signal=evidence(acoustic,i,j+1,target);
          // Never use an ambiguous term with many observed correct spellings as a text-only hint.
          if(signal==0&&(e.usual||names.contains(k)||k.length()<6||!clinical||drug&&!rx&&!e.group))continue;
          choices.add(new Pick(e.text,30+signal*8+(drug&&rx?7:0)+(e.group?3:0)+j-i,drug));
        }
        if(soundsLike!=null&&rx)for(String w:soundsLike){
          String target=key(w);
          if(!target.equals(k)&&!forbidden(target))
            choices.add(new Pick(w,20+evidence(acoustic,i,j+1,target)*8,true));
        }
        // Keep only an acoustic replacement of this exact span, never a changed dose or another phrase.
        if(medicines&&clinical&&i==j&&local&&k.length()>=5){
          for(Difference h:acoustic)if(h.first==i&&h.end==j+1){
            String target=h.target;
            if(!target.equals(k)&&target.indexOf(' ')==-1&&!forbidden(target)&&names.contains(target)){
              List<String> canonical=sounds.get(phonetic(target));
              if(canonical!=null)for(String w:canonical)if(key(w).equals(target))
                choices.add(new Pick(w,52,true));
            }
          }
        }
        if(choices.isEmpty())continue;
        choices.sort((a,b)->Integer.compare(b.score,a.score));
        if(choices.get(0).score<=best)continue;
        List<String> options=new ArrayList<>(3);
        Set<String> seen=new HashSet<>();
        boolean drug=false;
        for(Pick pick:choices){
          if(!seen.add(key(pick.text)))continue;
          options.add(pick.text);drug|=pick.drug;
          if(options.size()>=3)break;
        }
        best=choices.get(0).score;
        found=new PharmaLexicon.Review(first.start,last.end,raw.substring(first.start,last.end),options,drug);
      }
    }
    return found;
  }
}
