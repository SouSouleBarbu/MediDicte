package org.diclair.ime;

import android.content.res.AssetManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One-key spelling errors only. The shared index contains no editor or user data. */
final class TypoCorrector {
  private static volatile TypoCorrector ready;
  static TypoCorrector current(){return ready;}
  static synchronized TypoCorrector load(AssetManager assets)throws IOException{
    if(ready==null){
      try(InputStream words=assets.open("glide/lex.tsv");
          InputStream clinical=assets.open("glide/clinical.txt");
          InputStream drugs=assets.open("glide/substances.txt")){
        ready=new TypoCorrector(words,clinical,drugs);
      }
    }
    return ready;
  }

  // Supplement the local substance list with common brands, classes and units.
  private static final String KEEP=
    "doliprane dafalgan efferalgan paracétamol aspirine aspegic aspégic cortisone insuline "+
    "ozempic wegovy smecta spasfon kardégic plavix xarelto eliquis previscan coumadine "+
    "augmentin clamoxyl amoxil zithromax bactrim monuril rocephine amlor ventoline "+
    "symbicort seretide solupred cortancyl levothyrox metformine glucophage lantus "+
    "humalog novorapid jardiance forxiga mounjaro trulicity lyrica tramadol contramal "+
    "kétoprofène ibuprofène advil nurofen voltarène voltarene inexium gaviscon mopral "+
    "tahor crestor lasilix bisoprolol cardensiel coversyl triatec lopressor lovenox "+
    "xanax valium seresta temesta lexomil stilnox imovane deroxat prozac zoloft "+
    "antibiotiques pénicilline morphine codéine vitamine magnésium potassium sodium "+
    "milligrammes microgrammes mmol mmhg acfa ains atcd hba1c covid amiodarone calciparine cetirizine cialis clavulanate daonil keppra statine zolpidem imodium skenan";
  private static final int BLOCK=512,CLINICAL=256,MASK=(1<<18)-1,MAX=28;
  private static final String ROWS="azertyuiopqsdfghjklmwxcvbn";
  // A single UTF-16 table, offsets and weights. Verify characters after every hash lookup.
  private final String table;
  private final int[] locations=new int[MASK+1];
  private final byte[] plainWeights=new byte[MASK+1];
  private final short[] flags=new short[MASK+1];
  private int size;
  private static String read(InputStream file)throws IOException{
    ByteArrayOutputStream data=new ByteArrayOutputStream();
    byte[] buf=new byte[32768];
    for(int n;(n=file.read(buf))!=-1;){
      if(data.size()+n>4000000)throw new IOException("Lexique trop grand");
      data.write(buf,0,n);
    }
    return data.toString(StandardCharsets.UTF_8.name());
  }
  TypoCorrector(InputStream words,InputStream clinical,InputStream drugs)throws IOException{
    String lex=read(words)+"\n",protectedWords=read(drugs)+"\n"+KEEP.replace(' ','\n')+"\n";
    table=lex+protectedWords;
    char[] buffer=new char[MAX+2];
    for(int start=0,end;start<table.length();start=end+1){
      end=table.indexOf('\n',start);
      boolean block=start>=lex.length();
      if(end==start)continue;
      int stop=block?end:table.indexOf('\t',start);
      if(stop<start||stop>end)throw new IOException("Entrée de fréquence");
      int n=key(table,start,stop,buffer);
      if(n<3)continue;
      int i=lookup(buffer,n),weight=0;
      if(!block){
        for(int p=stop+1;p<end;p++){
          char digit=table.charAt(p);
          if(digit=='\r')continue;
          if(digit<'0'||digit>'9'||(weight=10*weight+digit-'0')>255)throw new IOException("Fréquence");
        }
      }
      if(locations[i]==0){
        if(++size>200000)throw new IOException("Table trop remplie");
        locations[i]=start+1;
      }
      if(!block){
        int j=0;
        while(j<n&&buffer[j]==table.charAt(start+j))j++;
        if(j==n)plainWeights[i]=(byte)weight;
      }
      if(block)flags[i]|=BLOCK;
      else if(weight>flags[i]){locations[i]=start+1;flags[i]=(short)weight;}
    }
    String med=read(clinical);
    for(int start=0,end;start<med.length();start=end+1){
      end=med.indexOf('\n',start);
      if(end<0)end=med.length();
      int n=key(med,start,end,buffer);
      if(n>=3){
        int i=lookup(buffer,n);
        if(locations[i]!=0)flags[i]|=CLINICAL;
      }
    }
  }
  private static char fold(char c){
    return switch(c){
      case 'à','â','ä','á','å'->'a';
      case 'ç'->'c';
      case 'é','è','ê','ë'->'e';
      case 'î','ï','í','ì'->'i';
      case 'ô','ö','ó','ò','œ'->'o';
      case 'ù','û','ü','ú'->'u';
      case 'ÿ'->'y';
      default->c;
    };
  }
  private static int key(String s,int start,int stop,char[] buf){
    if(stop-start>MAX+1)return 0;
    for(int i=start;i<stop;i++){
      char c=fold(s.charAt(i));
      if(c<'a'||c>'z')return 0;
      buf[i-start]=c;
    }
    return stop-start;
  }
  private boolean matches(int p,char[] word,int n){
    for(int i=0;i<n;i++)if(fold(table.charAt(p++))!=word[i])return false;
    char end=table.charAt(p);
    return end=='\t'||end=='\n';
  }
  private int lookup(char[] word,int n){
    int h=0;
    for(int j=0;j<n;j++)h=h*31+word[j];
    int i=(h^(h>>>16))&MASK;
    while(locations[i]!=0&&!matches(locations[i]-1,word,n))i=(i+1)&MASK;
    return i;
  }
  private String form(int i){
    int start=locations[i]-1;
    return table.substring(start,table.indexOf('\t',start));
  }
  private static boolean adjacent(char a,char b){
    int x=ROWS.indexOf(a),y=ROWS.indexOf(b);
    if(x<0||y<0)return false;
    return Math.abs(x/10-y/10)<=1&&Math.abs(x%10+(x>=20?1:0)-y%10-(y>=20?1:0))<=1;
  }
  // Read-only lookup for explicit, user-initiated corrections. This search has
  // its own thresholds and never feeds back into the automatic correction path.
  interface Alternative {
    void accept(String word,int evidence,int frequency,boolean clinical);
  }
  private void offer(char[] letters,int n,int evidence,Alternative sink){
    if(n<3||n>MAX)return;
    int i=lookup(letters,n);
    if(locations[i]==0||(flags[i]&BLOCK)!=0)return;
    sink.accept(form(i),evidence,flags[i]&255,(flags[i]&CLINICAL)!=0);
  }
  void spelling(String lower,int evidence,Alternative sink){
    char[] letters=new char[MAX+1];
    int n=key(lower,0,lower.length(),letters);
    if(n>0)offer(letters,n,evidence,sink);
  }
  boolean knownSpelling(String lower){
    char[] letters=new char[MAX+1];
    int n=key(lower,0,lower.length(),letters);
    return n>=3&&n<=MAX&&locations[lookup(letters,n)]!=0;
  }
  void neighbours(String lower,Alternative sink){
    char[] w=new char[MAX+1];
    int n=key(lower,0,lower.length(),w);
    if(n<3||n>MAX)return;
    int source=lookup(w,n);
    if((flags[source]&BLOCK)!=0)return;
    offer(w,n,200,sink); // Same folded spelling, including missing accents.
    for(int i=0;i<n;i++){
      char old=w[i];
      if(i+1<n&&old!=w[i+1]){
        w[i]=w[i+1];w[i+1]=old;
        offer(w,n,110,sink);
        w[i+1]=w[i];w[i]=old;
      }
      if(n>3){
        boolean repeat=i>0&&w[i-1]==old||i+1<n&&w[i+1]==old;
        System.arraycopy(w,i+1,w,i,n-i-1);
        offer(w,n-1,repeat?105:45,sink);
        System.arraycopy(w,i,w,i+1,n-i-1);
      }
      for(char x='a';x<='z';x++)if(x!=old){
        w[i]=x;
        offer(w,n,adjacent(old,x)?65:15,sink);
      }
      w[i]=old;
    }
    if(n<MAX)for(int i=n;i>=0;i--){
      for(char x='a';x<='z';x++){
        w[i]=x;offer(w,n+1,60,sink);
      }
      if(i>0)w[i]=w[i-1];
    }
  }
  private final class Search {
    final String[] predicted;
    final int length;
    int first=-1,best=-1,second=-1,competing=-1,decisive=-1;
    boolean protectedTerm;
    // Keep plausible alternatives before applying the stricter short-word threshold.
    // An infrequent word may be the intended one even when it cannot win outright.
    int shortOption=-1,shortPeer=-1,repeat=-1;
    boolean confirmed(String word){
      for(String likely:predicted)if(likely.equals(word))return true;
      return false;
    }
    Search(int n,String[] likely){length=n;predicted=likely;}
    void test(char[] key,int n,int evidence){
      int i=lookup(key,n);
      if(locations[i]==0)return;
      int f=flags[i];
      if((f&BLOCK)!=0){protectedTerm=true;return;}
      if(n<4||evidence==0)return;
      int weight=f&255;
      boolean clinical=(f&CLINICAL)!=0;
      int context=0;
      for(int k=0;k<predicted.length;k++)if(table.regionMatches(locations[i]-1,predicted[k],0,n)&&predicted[k].length()==n){
        context=36-4*k;break;
      }
      int min=clinical?56:78;
      if(length==4&&n==4&&weight+context>=85){
        if(shortPeer==-1)shortPeer=i;
        else if(shortPeer!=i)shortPeer=-2;
      }
      if(evidence==42&&weight>=80){
        if(repeat==-1)repeat=i;
        else if(repeat!=i)repeat=-2;
        min=80;
      }
      if(length==4&&n==length+1&&weight+context>=70){
        if(shortOption==-1)shortOption=i;
        else if(shortOption!=i)shortOption=-2;
      }
      if((n==4||length==4)&&evidence!=42)min=Math.max(min,116);
      if(evidence<20)min+=9;
      if(weight+context<min)return;
      // Word frequency alone is not reliable when two plausible corrections compete.
      int score=Math.min(weight,156)+evidence+context;
      if(competing==-1)competing=i;
      else if(i!=competing)competing=-2;
      if(context>0||length>=7&&evidence>=40){
        if(decisive==-1)decisive=i;
        else if(i!=decisive)decisive=-2;
      }
      if(i==first){best=Math.max(best,score);return;}
      if(score>best){second=best;first=i;best=score;}
      else if(score>second){second=score;}
    }
    String result(String raw){
      if(protectedTerm||first<0||best-second<(length<6?22:14))return raw;
      if(competing==-2&&first!=decisive)return raw;
      if(repeat!=-1&&first!=repeat)return raw;
      String word=form(first);
      if(shortPeer==-2&&word.length()==length&&!confirmed(word))return raw;
      // Preserve explicit accents even when the folded key matched a more frequent word.
      for(int k=0;k<raw.length();k++){
        char c=Character.toLowerCase(raw.charAt(k));
        if(c!=fold(c)&&word.indexOf(c)<0)return raw;
      }
      int plain=plainWeights[first]&255;
      if(plain>0&&plain+15>=(flags[first]&255)&&!confirmed(word)){
        for(int k=0;k<word.length();k++){
          char c=word.charAt(k);
          if(c!=fold(c)&&raw.toLowerCase(Locale.FRENCH).indexOf(c)<0)return raw;
        }
      }
      // Do not invent a leading letter when several five-letter words fit.
      if(shortOption==-2&&word.length()>length&&
          fold(word.charAt(0))!=fold(Character.toLowerCase(raw.charAt(0))))return raw;
      return Character.isUpperCase(raw.charAt(0))?Character.toUpperCase(word.charAt(0))+word.substring(1):word;
    }
  }
  String correct(String left,String raw){return correct(left,raw,true);}
  String correct(String left,String raw,boolean contextual){
    int n=raw.length();
    if(n<4||n>MAX)return raw;
    if(Character.isUpperCase(raw.charAt(0))&&!SentenceCase.begins(left,false))return raw;
    for(int i=1;i<n;i++)if(!Character.isLowerCase(raw.charAt(i)))return raw;
    char[] w=new char[n+1];
    if(key(raw.toLowerCase(Locale.FRENCH),0,n,w)!=n||locations[lookup(w,n)]!=0)return raw;
    if(!left.isEmpty()){
      char c=left.charAt(left.length()-1);
      if(!Character.isWhitespace(c)&&!Character.isSpaceChar(c)&&"«([\"“".indexOf(c)<0)return raw;
      SwipeContext.Hint h=new SwipeContext.Hint(left,Collections.emptySet(),SwipeContext.MEDICAL);
      if(h.kind==2||h.y.equals("dr")||h.y.equals("mme")||h.y.equals("monsieur")||h.y.equals("madame"))return raw;
    }
    Search s=new Search(n,!contextual||left.isEmpty()?new String[0]:Predictions.model().predict(left));
    // Adjacent swaps, one adjacent key, or an accidental keystroke.
    for(int i=0;i<n;i++){
      char c=w[i];
      if(i+1<n&&w[i+1]!=c){
        w[i]=w[i+1];w[i+1]=c;s.test(w,n,45);w[i+1]=w[i];w[i]=c;
      }
      for(char x='a';x<='z';x++)if(x!=c){
        w[i]=x;
        s.test(w,n,adjacent(c,x)?24:0);
      }
      w[i]=c;
      boolean doubled=i>0&&c==w[i-1]||i+1<n&&c==w[i+1];
      System.arraycopy(w,i+1,w,i,n-1-i);
      s.test(w,n-1,doubled?42:14);
      System.arraycopy(w,i,w,i+1,n-1-i);w[i]=c;
    }
    // One missing letter. Reuse the buffer, no formatted strings or per-edit lists.
    for(int i=n;i>=0;i--){
      for(char x='a';x<='z';x++){
        w[i]=x;s.test(w,n+1,22);
      }
      if(i>0)w[i]=w[i-1];
    }
    return s.result(raw);
  }
}
