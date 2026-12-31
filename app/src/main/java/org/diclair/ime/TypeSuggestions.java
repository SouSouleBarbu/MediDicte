package org.diclair.ime;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Tap completions only. No editor access, insertion or retention of user input. */
final class TypeSuggestions {
  private TypeSuggestions() {}
  private static final String[] NONE=new String[0];
  private static volatile Index dictionary;

  /** Optional warm-up on the typing worker, never on the UI thread. */
  static synchronized void prepare(Context c) {
    if(dictionary!=null||c==null)return;
    try(InputStream lex=c.getAssets().open("glide/lex.tsv");
        InputStream grams=c.getAssets().open("glide/grams.bin")){
      dictionary=new Index(lex,grams);
    }catch(IOException ignored){
      dictionary=Index.EMPTY; // The personal dictionary and a/à remain usable.
    }
  }

  static String[] suggest(Context c,String left,String prefix,List<String> personal){
    if(prefix==null||prefix.isEmpty()||prefix.length()>64)return NONE;
    if(dictionary==null)prepare(c);
    return complete(dictionary,left,prefix,personal);
  }

  // The glide lexicon and the n-gram targets omit single-letter words.
  // In an ambiguous context keep the preposition first. Always offer both.
  private static final Set<String> SUBJECTS=new HashSet<>(Arrays.asList(
    "il","elle","on","qui","ça","cela","ceci","personne","chacun","chacune",
    "patient","patiente","médecin","docteur","enfant","père","mère","femme","homme",
    "infirmier","infirmière","équipe","famille","bilan","examen","scanner","irm"));
  private static boolean verb(SwipeContext.Hint h,String left){
    String y=h.y;
    if(SUBJECTS.contains(y))return true;
    if("en".equals(y)||"y".equals(y))return SUBJECTS.contains(h.x)||"n".equals(h.x);
    if("un".equals(y)&&"quelqu".equals(h.x))return true;
    // The host can split the prefix immediately after an apostrophe.
    return (left.endsWith("'")||left.endsWith("’"))&&
        ("n".equals(y)||"l".equals(y)||"m".equals(y)||"t".equals(y)||"s".equals(y));
  }

  private static final Pattern MARKS=Pattern.compile("\\p{M}+");
  private static String folded(String text){
    String lower=text.toLowerCase(Locale.FRENCH);
    for(int i=0;i<lower.length();i++)if(lower.charAt(i)>127){
      lower=lower.replace('’','\'').replace("œ","oe").replace("æ","ae");
      return MARKS.matcher(Normalizer.normalize(lower,Normalizer.Form.NFD)).replaceAll("");
    }
    return lower;
  }
  private static String cased(String word,String prefix){
    if(prefix.length()>1&&prefix.equals(prefix.toUpperCase(Locale.FRENCH)))
      return word.toUpperCase(Locale.FRENCH);
    if(Character.isUpperCase(prefix.charAt(0)))
      return word.substring(0,1).toUpperCase(Locale.FRENCH)+word.substring(1);
    return word;
  }
  static String[] complete(Index index,String left,String prefix,List<String> personal){
    if(prefix==null||prefix.isEmpty()||prefix.length()>64)return NONE;
    if(left==null)left="";
    prefix=Normalizer.normalize(prefix,Normalizer.Form.NFC);
    String key=folded(prefix);
    if(key.isEmpty())return NONE;
    SwipeContext.Hint hint=new SwipeContext.Hint(left,Collections.emptySet(),SwipeContext.PHRASE);
    Top top=new Top();
    if(key.equals("a")){
      boolean auxiliary=!"à".equalsIgnoreCase(prefix)&&verb(hint,left);
      top.add(cased("a",prefix),auxiliary?501:500);
      top.add(cased("à",prefix),auxiliary?500:501);
    }
    if(personal!=null){
      for(String word:personal){
        if(word==null||word.isEmpty()||word.length()>128)continue;
        String basic=folded(word);
        if(!basic.startsWith(key))continue;
        // Preserve the saved spelling, including mixed-case units such as mL.
        top.add(word,basic.equals(key)?450:400-Math.min(60,word.length()));
      }
    }
    if(index!=null)index.find(key,prefix,hint,top);
    return Arrays.copyOf(top.words,top.size);
  }

  private static final class Top {
    final String[] words=new String[3];
    final double[] scores=new double[3];
    int size;
    void add(String word,double score){
      int at=0;
      while(at<size&&scores[at]>=score)at++;
      if(at==3)return;
      for(int i=0;i<size;i++)if(word.equalsIgnoreCase(words[i]))return;
      if(size<3)size++;
      for(int i=size-1;i>at;i--){words[i]=words[i-1];scores[i]=scores[i-1];}
      scores[at]=score;words[at]=word;
    }
  }

  /** Compact buckets for one, two or three folded letters. Rank by frequency
   * before contextual scoring, so a common prefix never scans the full lexicon. */
  static final class Index {
    static final Index EMPTY=new Index();
    private static final int RADIX=28, OFFSET_BITS=23, OFFSET_MASK=(1<<OFFSET_BITS)-1;
    private static final int LIMIT=96;
    private final String raw;
    private final SwipeContext context;
    private final int[][] groups;
    private Index(){raw="";groups=null;context=null;}

    Index(InputStream lex,InputStream grams)throws IOException{
      context=new SwipeContext(grams,Collections.emptySet(),Collections.emptySet());
      ByteArrayOutputStream data=new ByteArrayOutputStream(2_000_000);
      byte[] buf=new byte[32768];
      for(int n;(n=lex.read(buf))!=-1;)data.write(buf,0,n);
      raw=data.toString(StandardCharsets.UTF_8.name());
      if(raw.length()>OFFSET_MASK)throw new IOException("Lexique trop grand");
      groups=new int[RADIX*RADIX*RADIX][];
      int[] used=new int[groups.length];
      int start=0;
      while(start<raw.length()){
        int tab=raw.indexOf('\t',start),end=raw.indexOf('\n',start);
        if(end<0)end=raw.length();
        if(tab<start||tab>=end)throw new IOException("Ligne du lexique");
        int weight=0;
        for(int i=tab+1;i<end&&raw.charAt(i)!='\r';i++){
          int d=raw.charAt(i)-'0';
          if(d<0||d>9||(weight=weight*10+d)>255)throw new IOException("Fréquence");
        }
        int entry=((255-weight)<<OFFSET_BITS)|start;
        int bucket=0;
        for(int i=start;i<tab&&bucket<RADIX*RADIX;i++){
          char c=raw.charAt(i);
          int digit=digit(c);
          if(digit==0)break;
          bucket=bucket*RADIX+digit;
          add(bucket,entry,used);
          if((c=='œ'||c=='æ')&&bucket<RADIX*RADIX){
            bucket=bucket*RADIX+digit('e');
            add(bucket,entry,used);
          }
        }
        start=end+1;
      }
      for(int i=0;i<groups.length;i++)if(used[i]>0){
        int[] group=groups[i];
        Arrays.sort(group,0,used[i]);
        groups[i]=Arrays.copyOf(group,i<RADIX*RADIX?Math.min(LIMIT,used[i]):used[i]);
      }
    }
    private void add(int bucket,int entry,int[] used){
      int pos=used[bucket]++;
      if(pos==0)groups[bucket]=new int[8];
      else if(pos==groups[bucket].length)groups[bucket]=Arrays.copyOf(groups[bucket],pos*2);
      groups[bucket][pos]=entry;
    }
    // Single pass over the existing lower-case French lexicon, without
    // allocating a separate Java String for every indexed form.
    private static int digit(char c){
      return switch(c){
        case 'à','â','ä','á','å','æ'->1;
        case 'ç'->3;
        case 'é','è','ê','ë'->5;
        case 'î','ï'->9;
        case 'ñ'->14;
        case 'ô','ö','ó','œ'->15;
        case 'ù','û','ü','ú'->21;
        case 'ÿ'->25;
        case '\'','’'->27;
        default->c>='a'&&c<='z'?c-'a'+1:0;
      };
    }
    private boolean matches(int offset,String key){
      for(int j=0;j<key.length();j++){
        char c=raw.charAt(offset++);
        if(digit(c)==0||digit(c)!=digit(key.charAt(j)))return false;
        if((c=='œ'||c=='æ')&&j+1<key.length()&&key.charAt(++j)!='e')return false;
      }
      return true;
    }
    void find(String key,String prefix,SwipeContext.Hint hint,Top top){
      if(groups==null)return;
      int bucket=0;
      for(int i=0;i<Math.min(key.length(),3);i++){
        int d=digit(key.charAt(i));
        if(d==0)return;
        bucket=bucket*RADIX+d;
      }
      if(groups[bucket]==null)return;
      int n=0;
      for(int entry:groups[bucket]){
        int start=entry&OFFSET_MASK;
        if(key.length()>3&&!matches(start,key))continue;
        String w=raw.substring(start,raw.indexOf('\t',start));
        // A strong immediate association can outweigh a 40-point frequency
        // gap (e.g. "la patiente" instead of the more common "patients").
        double score=255-(entry>>>OFFSET_BITS)+36*context.bonus(hint,w);
        if(w.length()==prefix.length())score+=10;
        if(w.regionMatches(true,0,prefix,0,prefix.length()))score+=3;
        if(prefix.indexOf('’')>=0)w=w.replace('\'','’');
        top.add(cased(w,prefix),score);
        if(++n>=LIMIT)break;
      }
    }
  }
}
