package org.diclair.ime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static java.lang.Math.*;

/** Optional third suggestion. Never edits the engine result or retains names or gesture data. */
final class ContactGlide {
  private ContactGlide(){}
  private static final int SAMPLES=40,BAND=4;
  private static final double MAX_COST=.155, MARGIN=.023;
  private static final double[] X=SwipeMotion.X,Y=SwipeMotion.Y;
  private static volatile Lexicon lexicon;
  static void prepare(File file){lexicon=new Lexicon(file);}

  /** Only the generic bundled vocabulary is indexed. Hash collisions suppress a suggestion. */
  static final class Lexicon {
    private final File file;
    private int[] hashes;
    Lexicon(File file){this.file=file;}
    Lexicon(Reader fixture) throws IOException{file=null;hashes=read(fixture);}
    private static int[] read(Reader source) throws IOException {
      BufferedReader input=new BufferedReader(source,65536);
      int[] result=new int[150000];int size=0;
      for(String line;(line=input.readLine())!=null;){
        int tab=line.indexOf('\t');
        if(tab<1)throw new IOException("Lexique indisponible");
        if(size==result.length)result=Arrays.copyOf(result,size*2);
        result[size++]=fold(line.substring(0,tab)).hashCode();
      }
      result=Arrays.copyOf(result,size);
      Arrays.sort(result);
      return result;
    }
    synchronized boolean excludes(String word){
      if(hashes==null){
        try(Reader input=new InputStreamReader(new FileInputStream(file),StandardCharsets.UTF_8)){
          hashes=read(input);
        }catch(IOException|SecurityException ignored){hashes=new int[0];}
      }
      return hashes.length==0||Arrays.binarySearch(hashes,word.hashCode())>=0;
    }
  }
  private static char base(char c){
    if(c>='A'&&c<='Z')return (char)(c+32);
    if(c>='a'&&c<='z')return c;
    return switch(Character.toLowerCase(c)){
      case 'à','á','â','ä','ã','å','æ'->'a';case 'ç'->'c';
      case 'é','è','ê','ë'->'e';case 'í','ì','î','ï'->'i';
      case 'ñ'->'n';case 'ó','ò','ô','ö','õ','œ'->'o';
      case 'ú','ù','û','ü'->'u';case 'ý','ÿ'->'y';default->0;
    };
  }
  private static String fold(String name){
    if(name==null||name.isEmpty()||name.length()>48)return "";
    StringBuilder s=new StringBuilder(name.length());
    for(int i=0;i<name.length();i++){
      char c=name.charAt(i),key=base(c);
      if(key!=0){
        s.append(key);
        if(c=='œ'||c=='Œ'||c=='æ'||c=='Æ')s.append('e');
      }else if(c!='-'&&c!='’'&&c!='\''&&Character.getType(c)!=Character.NON_SPACING_MARK)return "";
    }
    return s.toString();
  }
  private static double distance2(double x,double y,double u,double v){
    double dx=x-u,dy=y-v;return dx*dx+dy*dy;
  }
  private static final class Shape {
    final double[] x=new double[SAMPLES],y=new double[SAMPLES];
    double length;
    void sample(double[] px,double[] py,int size){
      length=0;
      for(int i=1;i<size;i++)length+=hypot(px[i]-px[i-1],py[i]-py[i-1]);
      if(length<.01)return;
      double offset=0;int b=1;
      double edge=hypot(px[1]-px[0],py[1]-py[0]);
      for(int j=0;j<SAMPLES;j++){
        double d=j*length/(SAMPLES-1);
        while(b<size-1&&offset+edge<d){
          offset+=edge;b++;
          edge=hypot(px[b]-px[b-1],py[b]-py[b-1]);
        }
        double frac=edge>0?min(1,(d-offset)/edge):0;
        x[j]=px[b-1]+frac*(px[b]-px[b-1]);
        y[j]=py[b-1]+frac*(py[b]-py[b-1]);
      }
    }
    boolean fromTrace(float[] points){
      if(points==null||points.length<9||points.length>12000||points.length%3!=0)return false;
      double[] px=new double[points.length/3],py=new double[px.length];int size=0;
      for(int i=0;i<points.length;i+=3){
        double xx=points[i]/108.,yy=points[i+1]/108.;
        if(!Double.isFinite(xx)||!Double.isFinite(yy)||!Float.isFinite(points[i+2]))return false;
        if(size>0&&i+3<points.length&&distance2(xx,yy,px[size-1],py[size-1])<.0036)continue;
        px[size]=xx;py[size++]=yy;
      }
      if(size<2)return false;
      sample(px,py,size);
      return length>=1.8&&length<200;
    }
    boolean near(int key,int i){
      return key>=0&&key<26&&distance2(x[i],y[i],X[key],Y[key])<=.42;
    }
  }

  /** Arc-length resampling ignores drawing speed. A narrow DTW band tolerates rounded bends. */
  private static final class Match {
    final Shape trace=new Shape(),template=new Shape();
    final double[] px=new double[64],py=new double[64];
    final double[] cost=new double[SAMPLES+1];
    double score(String key){
      if(key.length()<3||key.length()>px.length||!trace.near(key.charAt(0)-'a',0)
          ||!trace.near(key.charAt(key.length()-1)-'a',SAMPLES-1))return Double.POSITIVE_INFINITY;
      int n=0;
      for(int i=0;i<key.length();i++){
        if(i>0&&key.charAt(i)==key.charAt(i-1))continue;
        int letter=key.charAt(i)-'a';px[n]=X[letter];py[n++]=Y[letter];
      }
      if(n<3)return Double.POSITIVE_INFINITY;
      template.sample(px,py,n);
      double ratio=trace.length/template.length;
      if(ratio<.76||ratio>1.24)return Double.POSITIVE_INFINITY;
      Arrays.fill(cost,Double.POSITIVE_INFINITY);cost[0]=0;
      for(int i=1;i<=SAMPLES;i++){
        int lo=max(1,i-BAND),hi=min(SAMPLES,i+BAND);
        double diagonal=cost[lo-1];cost[lo-1]=Double.POSITIVE_INFINITY;
        double minimum=Double.POSITIVE_INFINITY;
        for(int j=lo;j<=hi;j++){
          double up=cost[j];
          double gap=distance2(trace.x[i-1],trace.y[i-1],template.x[j-1],template.y[j-1]);
          cost[j]=gap>1.10?Double.POSITIVE_INFINITY:gap+min(diagonal,.035+min(up,cost[j-1]));
          minimum=min(minimum,cost[j]);
          diagonal=up;
        }
        if(minimum>(MAX_COST+MARGIN)*SAMPLES)return Double.POSITIVE_INFINITY;
      }
      return cost[SAMPLES]/SAMPLES+.3*abs(1-ratio);
    }
  }

  // A personal spelling may be absent from the bundled vocabulary. Consider its
  // shape only when both endpoints and the path match, with no close competitor.
  static String ruleSource(float[] coords,List<String> sources,String[] words){
    if(sources.isEmpty())return "";
    Match m=new Match();
    if(!m.trace.fromTrace(coords))return "";
    String winner="",bestKey="";
    double best=Double.POSITIVE_INFINITY,second=Double.POSITIVE_INFINITY;
    for(String source:sources){
      String k=fold(source);
      double score=m.score(k);
      if(score<best){
        second=best;best=score;winner=source;bestKey=k;
      }else second=min(second,score);
    }
    if(best>.070||second-best<MARGIN)return "";
    for(String word:words){
      String k=fold(word);
      if(!k.equals(bestKey)&&m.score(k)<=best+MARGIN)return "";
    }
    return winner;
  }

  /** Worker only. Caller keeps results[0..1], and may present the returned string in slot 3. */
  static String candidate(float[] coords,List<String> names,String[] results){
    return candidate(coords,names,results,lexicon);
  }
  static String candidate(float[] coords,List<String> names,String[] results,Lexicon vocabulary){
    if(vocabulary==null||results==null||results.length<2||names==null||names.isEmpty())return "";
    Match m=new Match();
    if(!m.trace.fromTrace(coords))return "";
    String winner="",bestKey="";
    double best=Double.POSITIVE_INFINITY,second=Double.POSITIVE_INFINITY;
    for(String name:names){
      if(name==null||name.length()<3||name.length()>48||!m.trace.near(base(name.charAt(0))-'a',0))continue;
      char end=name.charAt(name.length()-1);
      if(end<128&&!m.trace.near(base(end)-'a',SAMPLES-1))continue;
      String key=fold(name);
      if(key.equals(bestKey))continue;
      double score=m.score(key);
      if(score>MAX_COST+MARGIN||vocabulary.excludes(key))continue;
      if(score<best){
        second=best;best=score;winner=name;bestKey=key;
      }else second=min(second,score);
    }
    if(best>MAX_COST||second-best<MARGIN)return "";
    // Keep all engine choices if a native candidate explains the gesture just as well.
    for(String result:results){
      String key=fold(result);
      if(key.equals(bestKey)||m.score(key)<=best+MARGIN)return "";
    }
    return winner;
  }
}
