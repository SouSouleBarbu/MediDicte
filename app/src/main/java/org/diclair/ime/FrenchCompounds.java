package org.diclair.ime;

import java.util.*;

/** One spelling index, two representations: literal keyboard letters and gesture paths. */
final class FrenchCompounds {
  private FrenchCompounds(){}
  static boolean hyphen(char c){return c=='-'||c=='‐'||c=='‑';}
  static boolean dashed(String text){
    for(int i=0;i<text.length();i++)if(hyphen(text.charAt(i)))return true;
    return false;
  }
  private static String normalize(String s){return s.replace('‐','-').replace('‑','-').replace('’','\'');}
  private static String render(String word,String raw){
    if(raw.indexOf('’')>=0)word=word.replace('\'','’');
    if(raw.indexOf('‑')>=0)word=word.replace('-','‑');
    else if(raw.indexOf('‐')>=0)word=word.replace('-','‐');
    return TypeSuggestions.cased(word,raw);
  }
  private static final class Entry {
    final String word,spelling,letters;
    final char kind;
    Entry(String encoded){
      kind=encoded.charAt(0);
      word=encoded.substring(1);
      spelling=TypeSuggestions.folded(word);
      letters=ContactGlide.fold(word);
    }
  }
  // Lazy holder: using hyphen() while typing never blocks on a cold model load.
  private static final class Index {
    static final Map<String,List<Entry>> letters=new HashMap<>(),paths=new HashMap<>();
    static final List<List<String>> buckets=new ArrayList<>(676);
    static final List<Entry> all=new ArrayList<>(),core=new ArrayList<>();
    static {
      for(int i=0;i<676;i++)buckets.add(new ArrayList<>());
      for(String group:CompoundLexicon.GROUPS)for(String token:group.split(" ")){
        Entry e=new Entry(token);
        if(e.letters.length()<3)continue;
        all.add(e);
        if(e.kind=='C')core.add(e);
        letters.computeIfAbsent(e.letters,k->new ArrayList<>()).add(e);
        String path=SwipeMotion.fold(e.word);
        if(!paths.containsKey(path)){
          int bucket=26*(path.charAt(0)-'a')+path.charAt(path.length()-1)-'a';
          buckets.get(bucket).add(path);
          paths.put(path,new ArrayList<>());
        }
        paths.get(path).add(e);
      }
    }
  }
  static void prepare(){Index.all.size();}

  // Keep the article in l'après-midi, but include qu' in qu'est-ce.
  static String tail(String s){
    int i=s.length();
    while(i>0){
      int c=s.codePointBefore(i);
      if(!Character.isLetterOrDigit(c)&&Character.getType(c)!=Character.NON_SPACING_MARK&&
         !(hyphen((char)c)&&i>1&&Character.isLetter(s.codePointBefore(i-1))))break;
      i-=Character.charCount(c);
    }
    if(i>1&&i<s.length()&&"'’".indexOf(s.charAt(i-1))>=0){
      int j=i-1;
      while(j>0&&Character.isLetter(s.charAt(j-1)))j--;
      String head=s.substring(j,i-1).toLowerCase(Locale.FRENCH);
      if(dashed(s.substring(i))&&(head.equals("qu")||head.equals("c")))i=j;
      else if(head.equals("d")&&j>0&&hyphen(s.charAt(j-1))){
        i=j-1;
        while(i>0&&Character.isLetter(s.charAt(i-1)))i--;
      }
    }
    return s.substring(i);
  }
  private static boolean matches(Entry e,String spelling){
    return spelling.indexOf('-')>=0?e.spelling.equals(spelling)
        :spelling.indexOf('\'')<0||e.spelling.replace("-","").equals(spelling);
  }
  // Only for two consecutive gestures without a user-entered space.
  // Never join a grammatical pair such as "peut être" or "bien être".
  static String pair(String first,String second,boolean accents){
    String raw=first+"-"+second;
    if(!second.equals(second.toLowerCase(Locale.FRENCH)))return "";
    String candidate=correct(raw,accents);
    return switch(candidate.toLowerCase(Locale.FRENCH)){
      case "là-bas","là-haut","là-dedans","là-dessous","là-dessus","là-dehors",
           "après-midi","après-demain","avant-hier","grand-mère","grand-père",
           "sous-cutané","sous-cutanée","sous-cutanés","sous-cutanées",
           "anti-inflammatoire","anti-inflammatoires","contre-indication","contre-indications"
          ->candidate;
      default->"";
    };
  }
  static String correct(String raw,boolean accents){
    if(raw.length()<4||raw.length()>48)return raw;
    String normalized=normalize(raw);
    List<Entry> found=Index.letters.get(ContactGlide.fold(normalized));
    if(found==null)return raw;
    String spelling=TypeSuggestions.folded(normalized);
    String choice=null;
    for(Entry e:found){
      if(!matches(e,spelling)||e.kind!='C'&&spelling.indexOf('-')<0)continue;
      if(!accents&&!normalized.replace("-","").equalsIgnoreCase(e.word.replace("-","")))continue;
      if(choice!=null)return raw;
      choice=e.word;
    }
    return choice==null?raw:render(choice,raw);
  }

  static String[] complete(String raw,String[] existing){
    if(raw==null||raw.isEmpty()||raw.length()>48)return existing;
    boolean dash=dashed(raw);
    if(!dash&&raw.length()<4)return existing;
    String normalized=normalize(raw),key=ContactGlide.fold(normalized);
    if(key.isEmpty())return existing;
    String spelling=TypeSuggestions.folded(normalized);
    LinkedHashSet<String> choices=new LinkedHashSet<>();
    List<Entry> exact=Index.letters.get(key);
    if(exact!=null)for(Entry e:exact){
      if(matches(e,spelling)){
        if(!dash&&e.kind!='C'&&existing!=null&&existing.length>0)choices.add(existing[0]);
        choices.add(render(e.word,raw));
      }
    }
    if(!dash&&existing!=null){
      if(choices.isEmpty()&&existing.length>=3){
        boolean prefix=false;
        for(Entry e:Index.core)if(key.length()>e.spelling.indexOf('-')&&e.letters.startsWith(key)){
          prefix=true;break;
        }
        if(!prefix)return existing;
      }
      for(String prior:existing)if(choices.size()<2)choices.add(prior);
    }
    for(Entry e:dash?Index.all:Index.core){
      if(choices.size()>=3)break;
      if(dash?e.spelling.startsWith(spelling):key.length()>e.spelling.indexOf('-')&&e.letters.startsWith(key))
        choices.add(render(e.word,raw));
    }
    if(choices.isEmpty())return existing;
    if(existing!=null)for(String prior:existing)if(choices.size()<3)choices.add(prior);
    String[] words=choices.toArray(new String[0]);
    return words.length>3?Arrays.copyOf(words,3):words;
  }

  static SwipeModel.Pool swipe(SwipeModel.Pool pool,float[] points){
    ContactGlide.CompoundMatch match=ContactGlide.compoundPath(points,Index.buckets,pool.words);
    if(match==null)return pool;
    // A competing native path (e.g. mallette / mal-être) can only get a secondary choice.
    String path=match.path;
    List<Entry> entries=Index.paths.get(path);
    Entry first=entries.get(0);
    // Inflection can share a path (contre-indique, contre-indiqué, contre-indiquée).
    boolean alternate=match.competing||first.kind=='A'&&pool.words.length>0&&
        (entries.size()<3||SwipeMotion.fold(pool.words[0]).equals(path));
    int offset=alternate?1:0;
    int added=Math.min(3-offset,entries.size());
    String[] words=new String[pool.words.length+added];
    double[] scores=new double[words.length];
    double top=pool.words.length==0?0:pool.scores[0];
    if(alternate){words[0]=pool.words[0];scores[0]=top;}
    for(int i=0;i<added;i++){
      words[offset+i]=entries.get(i).word;
      scores[offset+i]=alternate?
          top-(pool.scores.length>1?Math.min(.4,(top-pool.scores[1])/(added+1)): .4)*(i+1):
          top+(first.kind=='R'?1.0:2.5)-i*.45;
    }
    System.arraycopy(pool.words,offset,words,offset+added,pool.words.length-offset);
    System.arraycopy(pool.scores,offset,scores,offset+added,pool.words.length-offset);
    return new SwipeModel.Pool(words,scores,pool.warning||alternate||added>1);
  }
}
