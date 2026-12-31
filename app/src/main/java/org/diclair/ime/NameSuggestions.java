package org.diclair.ime;

import android.content.Context;
import java.io.*;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Proper-name casing and optional completions. No contact provider access or persistent storage. */
final class NameSuggestions {
  private NameSuggestions(){}
  private static final Pattern MARKS=Pattern.compile("\\p{M}+");
  private static String key(String s){
    String lower=s.toLowerCase(Locale.FRENCH);
    for(int i=0;i<lower.length();i++)if(lower.charAt(i)>127){
      lower=lower.replace('’','\'').replace('‑','-').replace('‐','-').replace("œ","oe").replace("æ","ae");
      return MARKS.matcher(Normalizer.normalize(lower,Normalizer.Form.NFD)).replaceAll("");
    }
    return lower;
  }
  private static Set<String> words(String text){return new HashSet<>(Arrays.asList(text.split(" ")));}
  // Small hand-written starter list, independent of the address book.
  private static final Set<String> FIRST=words(
      "Adam Adrien Alain Alexandre Alexis Alice Amélie Anaïs André Anne Antoine Arthur Aurélie Bastien Benjamin " +
      "Benoît Bernard Camille Caroline Catherine Cédric Céline Charles Charlotte Chloé Christian Christine Christophe Claire " +
      "Clara Clément Damien Daniel David Élodie Élise Émilie Emma Éric Eva Florence François Gabriel Guillaume " +
      "Guy Hugo Inès Jade Jean Jean-Claude Jean-Luc Jean-Marc Jean-Paul Jean-Pierre Jeanne Julie Julien Justine " +
      "Karim Laura Laurent Léa Léo Lina Louis Louise Luc Lucas Lucie Manon Marc Marie Marie-Claire Marie-Laure " +
      "Marine Marion Martin Mathieu Maxime Mélanie Michel Mohamed Nadia Nathalie Nicolas Noé Olivier Pascal Patrick Paul " +
      "Pauline Philippe Pierre Raphaël Romain Rose Samir Sarah Sébastien Simon Sophie Stéphane Thomas Vincent " +
      "Victor Xavier Yasmine Zoé");
  private static final Set<String> FAMILY=words(
      "Martin Bernard Thomas Petit Robert Richard Durand Dubois Moreau Laurent Simon Michel Lefebvre Leroy " +
      "Roux David Bertrand Morel Fournier Girard Bonnet Dupont Lambert Fontaine Rousseau Vincent Muller " +
      "Lefèvre Faure André Mercier Blanc Guérin Boyer Garnier Chevalier François Legrand Gauthier Garcia " +
      "Perrin Robin Clément Morin Nicolas Henry Roussel Mathieu Gautier Masson Marchand Denis Dupuis Dumont " +
      "Marie Lemoine Dufour Blanchard Brun Caron Leblanc Lefort Dupond");
  private static final Set<String> AMBIGUOUS=words(
      "pierre rose claire marine jean olivier marc maxime romain ambre fleur noel iris " +
      "blanche jade ange aime grace louis clement charlotte pascal france marcel aube soleil lion " +
      "petit petite grand grande blanc blanche noir brun rouge bon fort gros belle joli le jeune " +
      "boulanger marchand berger fontaine bonnet chevalier roux vert maire cousin prince avocat roi " +
      "bleu jaune violet boucher tailleur coiffeur chat chaton renard " +
      "pere mere papa maman famille docteur medecin patient patiente clinique hopital cabinet infirmier");
  private static final Set<String> FUNCTION=words(
      "a au aux et de des du d l la le les un une par pour que qui ou entre avec vous votre vos ma mon " +
      "je tu il elle on nous ils elles en y est a ete sont va fait se ce cette ses sur dans sous etait " +
      "peut doit me ne pas moi toi merci bonjour salut chez sans lui tous tout bien le ca mais");
  private static final Set<String> TITLE=words(
      "m mme mmes monsieur madame mademoiselle mlle dr dre drs docteur docteure pr prof professeur professeure");
  private static final Set<String> GREETING=words("bonjour bonsoir salut coucou cher chere merci allo appelle prenom");
  private static final Set<String> DETERMINER=words(
      "la le un une les des du ce cette mon ma ton ta sa son tres en plus bien trop si toute me te se");
  private static final List<String> SEED=new ArrayList<>(FIRST);
  static {SEED.addAll(FAMILY);}
  private static final Index BUILTIN=new Index(SEED,FIRST);

  // Keep the unmodified lexical frequencies separate from explicit identifiers.
  // Only hashes of dictionary forms, never address-book data, enter this table.
  private static volatile Frequencies frequencies;
  private static final class Frequencies {
    final int[] known,frequent;
    Frequencies(InputStream src)throws IOException{
      int[] all=new int[150000],common=new int[8192];
      int n=0,m=0;
      try(BufferedReader r=new BufferedReader(new InputStreamReader(src,StandardCharsets.UTF_8),65536)){
        for(String row;(row=r.readLine())!=null;){
          int tab=row.indexOf('\t');
          if(tab<=0)continue;
          int score=Integer.parseInt(row.substring(tab+1));
          int code=key(row.substring(0,tab)).hashCode();
          if(n==all.length)all=Arrays.copyOf(all,n*2);
          all[n++]=code;
          if(score>=116){
            if(m==common.length)common=Arrays.copyOf(common,m*2);
            common[m++]=code;
          }
        }
      }
      known=Arrays.copyOf(all,n);Arrays.sort(known);
      frequent=Arrays.copyOf(common,m);Arrays.sort(frequent);
    }
  }
  static void loadLexicon(Context c){
    if(frequencies==null)try(InputStream src=c.getAssets().open("glide/lex.tsv")){
      loadLexicon(src);
    }catch(IOException|NumberFormatException ignored){}
  }
  static void loadLexicon(InputStream src)throws IOException{frequencies=new Frequencies(src);}

  private static boolean separator(char c){
    return c==' '||c=='-'||c=='\''||c=='’'||c=='‑'||c=='‐';
  }
  // A row addresses a full name or a continuation after a space, hyphen or
  // apostrophe. Display spellings and normalized sort keys are not retained.
  private static final class Row {
    final WeakReference<String> source;
    final int start;
    final boolean first;
    Row(String s,int offset,boolean given){source=new WeakReference<>(s);start=offset;first=given;}
    String text(){String s=source.get();return s==null?"":s.substring(start);}
    boolean follows(String left){
      if(start==0)return true;
      String name=source.get();
      if(name==null)return false;
      String required=key(name.substring(0,start));
      int at=left.length()-required.length();
      return left.endsWith(required)&&(at==0||!Character.isLetterOrDigit(left.charAt(at-1)));
    }
  }
  private static final class Index {
    final WeakReference<List<String>> names;
    final WeakReference<Set<String>> given;
    final Row[] rows;
    final Set<Integer> identifiers=new HashSet<>(),firstNames=new HashSet<>();
    Index(List<String> list,Set<String> first){
      names=new WeakReference<>(list);given=new WeakReference<>(first);
      TreeMap<String,List<Row>> sorted=new TreeMap<>();
      for(String s:first)if(s!=null&&!s.isEmpty())firstNames.add(key(s).hashCode());
      LinkedHashSet<String> all=new LinkedHashSet<>(list);all.addAll(first);
      for(String name:all){
        if(name==null||name.isEmpty())continue;
        String k=key(name);
        identifiers.add(k.hashCode());
        boolean isFirst=firstNames.contains(k.hashCode());
        int from=0;
        for(int i=0;i<=name.length();i++)if(i==name.length()||separator(name.charAt(i))){
          if(i>from){
            if(i-from>=3)identifiers.add(key(name.substring(from,i)).hashCode());
            sorted.computeIfAbsent(key(name.substring(from)),unused->new ArrayList<>())
                .add(new Row(name,from,isFirst));
          }
          from=i+1;
        }
      }
      List<Row> collected=new ArrayList<>();
      for(List<Row> group:sorted.values())collected.addAll(group);
      rows=collected.toArray(new Row[0]);
    }
    boolean owns(List<String> list,Set<String> first){return names.get()==list&&given.get()==first;}
    int lower(String k){
      int a=0,b=rows.length;
      while(a<b){
        int m=(a+b)>>>1;
        if(key(rows[m].text()).compareTo(k)<0)a=m+1;else b=m;
      }
      return a;
    }
    String exact(String k,String left){
      if(!identifiers.contains(k.hashCode()))return null;
      for(int i=lower(k);i<rows.length;i++){
        Row row=rows[i];String word=row.text();
        if(!key(word).equals(k))break;
        if(row.follows(left))return word;
      }
      return null;
    }
  }
  // Index immutable snapshot identities only. During publication both the
  // previous and the new pair may still be read. Never block revocation on I/O.
  private static final Index EMPTY=new Index(Collections.emptyList(),Collections.emptySet());
  private static volatile Index[] cached={};
  private static long revision;
  static synchronized void clear(){cached=new Index[0];revision++;}
  static void prepare(List<String> names,Set<String> given){index(names,given);}
  private static Index index(List<String> names,Set<String> given){
    if(names==null)names=Collections.emptyList();
    if(given==null)given=Collections.emptySet();
    if(names.isEmpty()&&given.isEmpty())return EMPTY;
    for(Index prior:cached)if(prior.owns(names,given))return prior;
    long before;
    synchronized(NameSuggestions.class){before=revision;}
    Index built=new Index(names,given);
    synchronized(NameSuggestions.class){
      if(before==revision)cached=cached.length==0?new Index[]{built}:new Index[]{built,cached[0]};
    }
    return built;
  }
  static boolean isName(String word,List<String> names,Set<String> given){
    if(word==null||word.isEmpty())return false;
    int hash=key(word).hashCode();
    return BUILTIN.identifiers.contains(hash)||index(names,given).identifiers.contains(hash);
  }

  private static final class Cue {
    final String left,previous;
    final boolean title,address,afterFirst;
    Cue(String before,Index index){
      String tail=before==null?"":before.substring(Math.max(0,before.length()-120));
      left=key(tail);
      int end=tail.length();
      while(end>0&&Character.isSpaceChar(tail.charAt(end-1)))end--;
      boolean dot=end>0&&tail.charAt(end-1)=='.';
      if(dot)end--;
      int start=end;
      while(start>0&&Character.isLetter(tail.charAt(start-1)))start--;
      previous=key(tail.substring(start,end));
      title=TITLE.contains(previous);
      address=title||!dot&&GREETING.contains(previous);
      afterFirst=!dot&&start<end&&!FUNCTION.contains(previous)&&
          (Character.isUpperCase(tail.charAt(start))||!AMBIGUOUS.contains(previous))&&
          (index.firstNames.contains(previous.hashCode())||BUILTIN.firstNames.contains(previous.hashCode()));
    }
    boolean uncertain(String k){
      if(FUNCTION.contains(k)||k.length()<2)return true;
      if(address||afterFirst)return false;
      if(AMBIGUOUS.contains(k))return true;
      if(BUILTIN.identifiers.contains(k.hashCode()))return DETERMINER.contains(previous)&&"marie".equals(k);
      Frequencies f=frequencies;
      return f!=null&&Arrays.binarySearch(f.frequent,k.hashCode())>=0;
    }
    boolean allowExplicit(String k){
      // A contact can still be selected without imposing a capital on a common word.
      return !FUNCTION.contains(k)&&!DETERMINER.contains(previous)&&k.length()>=2;
    }
    boolean possibleSurname(String k){
      if((!title&&!afterFirst)||k.length()<3||FUNCTION.contains(k)||AMBIGUOUS.contains(k))return false;
      Frequencies f=frequencies;
      if(f==null||Arrays.binarySearch(f.known,k.hashCode())>=0)return false;
      for(int i=0;i<k.length();i++){
        char c=k.charAt(i);
        if(Character.isLetter(c))continue;
        if(!separator(c)||i==0||i==k.length()-1||separator(k.charAt(i-1)))return false;
      }
      return true;
    }
  }

  /** Only transfer the case pattern: never restore an accent, replace a
   * letter, expand a surname, or silently change punctuation in typed text. */
  static String capitalized(String word,String left,List<String> names,Set<String> given){
    if(word==null||word.length()<2||word.equals(word.toUpperCase(Locale.FRENCH)))return word;
    Index contacts=index(names,given);
    String k=key(word);
    Cue cue=new Cue(left,contacts);
    if(cue.uncertain(k))return word;
    String model=contacts.exact(k,cue.left);
    if(model==null)model=BUILTIN.exact(k,cue.left);
    if(model==null&&!cue.possibleSurname(k))return word;
    char[] result=word.toCharArray();
    for(int i=0;i<result.length;i++){
      boolean upper=model!=null&&model.length()==result.length?Character.isUpperCase(model.charAt(i)):
          i==0||separator(word.charAt(i-1));
      if(upper)result[i]=Character.toUpperCase(result[i]);
    }
    return new String(result);
  }
  private static final class Choice {
    String best;
    int score=Integer.MIN_VALUE;
    boolean explicitOnly;
    void consider(Index index,String p,Cue cue,boolean contact){
      int from=index.lower(p);
      for(int i=from;i<index.rows.length&&i<from+64;i++){
        Row row=index.rows[i];
        String word=row.text(),k=key(word);
        if(!k.startsWith(p))break;
        if(!row.follows(cue.left))continue;
        boolean explicit=cue.uncertain(k);
        if(explicit&&(!contact||!cue.allowExplicit(k)))continue;
        int s=(contact?100:0)-(explicit?25:0)+(row.start>0?220:0)+(k.equals(p)?80:0)-Math.min(word.length(),60);
        if(cue.title||cue.afterFirst)s+=row.first?0:30;
        else if(row.first)s+=20;
        if(s>score){best=word;score=s;explicitOnly=explicit;}
      }
    }
  }
  private static void append(List<String> out,String word){
    if(word==null||word.isEmpty()||out.size()>=3)return;
    for(String existing:out)if(existing.equalsIgnoreCase(word))return;
    out.add(word);
  }
  static String[] merge(String[] typed,String left,String prefix,List<String> names,Set<String> given){
    if(typed==null)typed=new String[0];
    if(prefix==null||prefix.isEmpty())return Arrays.copyOf(typed,Math.min(3,typed.length));
    Index contacts=index(names,given);
    Cue cue=new Cue(left,contacts);
    String p=key(prefix);
    boolean strong=cue.address||cue.afterFirst;
    Choice pick=new Choice();
    if(p.length()>=2||strong){
      pick.consider(contacts,p,cue,true);
      pick.consider(BUILTIN,p,cue,false);
    }
    if(pick.explicitOnly){
      List<String> options=new ArrayList<>(3);
      for(String s:typed)if(options.size()<2)append(options,s);
      if(!options.contains(pick.best))options.add(pick.best);
      for(String s:typed)append(options,s);
      return options.toArray(new String[0]);
    }
    int position="a".equals(p)?2:strong||pick.score>=160?0:p.length()>=3?1:2;
    List<String> out=new ArrayList<>(3);
    for(int i=0;i<typed.length&&out.size()<3;i++){
      if(i==position)append(out,pick.best);
      String s=typed[i];
      if(pick.best!=null&&pick.best.equalsIgnoreCase(s))s=pick.best;
      append(out,s);
    }
    append(out,pick.best);
    return out.toArray(new String[0]);
  }
}
