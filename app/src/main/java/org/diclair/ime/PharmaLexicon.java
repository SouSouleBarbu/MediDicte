package org.diclair.ime;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.*;
import java.util.*;

/** Thread-safe publication. The decoder owns the initial load. This code never writes a transcript. */
final class PharmaLexicon {
  private static volatile PharmaCatalog active;
  private static synchronized PharmaCatalog load(Context c){
    if(active!=null)return active;
    AssetManager a=c.getAssets();
    PharmaCatalog data=new PharmaCatalog();
    try(InputStream names=a.open("pharma/terms.tsv")){
      data.readNames(names);
    }catch(IOException unavailable){
      // A broken deployment cannot safely supply a boost without the corresponding guard.
      return active=new PharmaCatalog();
    }
    try(InputStream phrases=a.open("pharma/private.tsv")){
      data.readPrivate(phrases);
    }catch(IOException optionalPackAbsent){
      data.dropPrivatePhrases();
    }
    return active=data;
  }
  private static PharmaCatalog catalog(Context c){
    PharmaCatalog data=active;
    return data==null?load(c):data;
  }
  // The optional rules occupy ~14 MB. Boosting alone need not pay this cost.
  static void prepareRules(Context c){
    PharmaCatalog data=catalog(c);
    if(data.rulesLoaded||data.privatePhrases.isEmpty())return;
    synchronized(data){
      if(data.rulesLoaded)return;
      try(InputStream in=c.getAssets().open("pharma/rules.bin",AssetManager.ACCESS_STREAMING)){
        data.rules=new PharmaRules(in);
      }catch(IOException unavailable){
        // Keep the independent lexical suggestions and the drug guard active.
      }finally{data.rulesLoaded=true;}
    }
  }
  static Map<String,Float> phrases(Context c){return catalog(c).baseView;}
  static Map<String,Float> plumed(Context c){return catalog(c).privateView;}
  static Set<String> medicines(Context c){return catalog(c).guardView;}
  static boolean isDrug(String word){
    PharmaCatalog p=active;
    return p!=null&&p.drug(word);
  }
  static List<String> alternatives(String word){
    PharmaCatalog p=active;
    return p==null?Collections.emptyList():p.alternatives(word);
  }
  static final class Review {
    final int start,end;
    final String original;
    final List<String> options;
    final boolean drug;
    Review(int start,int end,String original,List<String> options,boolean drug){
      this.start=start;this.end=end;this.original=original;
      this.options=Collections.unmodifiableList(options);this.drug=drug;
    }
  }
  static Review review(Context c,String baseline,List<String> hypotheses){
    return review(c,baseline,hypotheses,true,true);
  }
  static Review review(Context c,String baseline,List<String> hypotheses,boolean medicines,boolean terms){
    if((!medicines&&!terms)||baseline==null||baseline.isEmpty())return null;
    prepareRules(c);
    return catalog(c).review(baseline,hypotheses,medicines,terms);
  }
}
