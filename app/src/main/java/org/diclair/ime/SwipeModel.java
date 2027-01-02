package org.diclair.ime;

import java.io.*;
import java.util.*;
import java.text.Normalizer;
import java.util.regex.Pattern;
import static java.lang.Math.*;

/** The same on-device ranking for the real IME and the evaluation harness. */
final class SwipeModel {
  enum Profile {
    // Device-specific calibration coefficients are deliberately absent.
    SAMSUNG(), PIXEL(), NONE();

    private final double[] c;
    Profile(double... coefficients) { c=coefficients; }
    private static double clip(double x,double limit) {return max(-limit,min(x,limit));}
    private static double significant(double value) {
      if(value==0)return 0;
      double scale=pow(10,5-floor(log10(abs(value))));
      return rint(value*scale)/scale;
    }
    double[] path(float[] raw,boolean ref){
      double[] out=new double[raw.length];
      double last=max(1.,raw[raw.length-1]);
      for(int i=0;i<raw.length;i+=3) {
        double x=raw[i], y=raw[i+1], t=raw[i+2];
        if (!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(t)) throw new IllegalArgumentException();
        if(c.length==12) {
          if(ref){
            x=significant(x-c[0]);
            y=significant(y-c[1]);
          } else {
            x-=c[2];
            y-=c[3];
            double a=clip((x-534)/485,1),b=clip((y-230)/161,1),d=1-2*t/last;
            x=rint(1000*(x-clip(c[4]+c[5]*a+c[6]*b+c[7]*d,42)))/1000;
            y=rint(1000*(y-clip(c[8]+c[9]*a+c[10]*b+c[11]*d,42)))/1000;
          }
        }
        out[i]=x;
        out[i+1]=y;
        out[i+2]=t;
      }
      return out;
    }
  }

  interface Decoder {
    String predict(double[] points,boolean reference);
  }

  static final class Result {
    final String[] words;
    final boolean warning;
    Result(String[] words,boolean warning) {
      this.words=words;
      this.warning=warning;
    }
  }

  static final class Pool {
    final String[] words;
    final double[] scores;
    final boolean warning;
    Pool(String[] words,double[] scores,boolean warning){
      this.words=words;this.scores=scores;this.warning=warning;
    }
    Result firstThree(){return new Result(Arrays.copyOf(words,Math.min(3,words.length)),warning);}
  }
  private static final Pool EMPTY=new Pool(new String[0],new double[0],false);
  private final SwipeContext context;
  private final Map<String,String> aliases=new HashMap<>();
  private final SwipeRescue rescue;
  private final Decoder decoder;

  SwipeModel(File folder,Decoder decoder) throws IOException {
    this.decoder=decoder;
    context=new SwipeContext(folder);
    Pattern combining = Pattern.compile("\\p{M}+");
    Pattern eligible = Pattern.compile("[a-z]{6,}");
    try (BufferedReader input = new BufferedReader(new InputStreamReader(new FileInputStream(new File(folder,"substances.txt")),"UTF-8"))) {
      for (String word; (word=input.readLine())!=null;) {
        String basic=combining.matcher(Normalizer.normalize(word,Normalizer.Form.NFD)).replaceAll("");
        if(eligible.matcher(basic).matches()) aliases.merge(basic,word,(a,b)->a.equals(b)?a:"");
      }
    }
    rescue=new SwipeRescue(new File(folder,"lex.tsv"));
    FrenchCompounds.prepare();
  }

  Result rank(Pool candidates,SwipeContext.Hint hint){return context.apply(candidates,hint);}
  Pool pool(float[] points,Profile profile) {
    if (points.length<6 || points.length>15000 || points.length%3!=0) return EMPTY;
    double[] p=profile.path(points,false);
    String candidates=decoder.predict(p,false);
    if(candidates==null) return FrenchCompounds.swipe(EMPTY,points);
    SwipeMotion motion=new SwipeMotion(p);
    LinkedHashMap<String,Double> ranks=motion.rank(candidates,aliases);
    List<String> trio=new ArrayList<>(ranks.keySet());
    boolean uncertain=trio.size()>1 && ranks.get(trio.get(0))-ranks.get(trio.get(1))<=.5;
    if(uncertain) {
      String word=rescue.confidentWord(motion);
      if (word!=null && !word.equals(trio.get(0)) && (trio.subList(0,Math.min(3,trio.size())).contains(word) || referenceContains(points,profile,word))) {
        ranks.put(word,ranks.get(trio.get(0))+.001);
        trio.remove(word);
        trio.add(0,word);

      }
    }
    double[] scores=new double[trio.size()];
    for(int i=0;i<scores.length;i++)scores[i]=ranks.get(trio.get(i));
    return FrenchCompounds.swipe(new Pool(trio.toArray(new String[0]),scores,uncertain),points);
  }

  private boolean referenceContains(float[] points,Profile profile,String word){
    String baseline=decoder.predict(profile.path(points,true),true);
    return baseline!=null && Arrays.asList(baseline.split(" ")).contains(word);
  }
}
