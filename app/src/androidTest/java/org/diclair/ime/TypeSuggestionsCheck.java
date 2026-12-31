package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.util.*;

/** Exercise packaged assets without reading an editor or changing preferences. */
final class TypeSuggestionsCheck {
  static void run(Instrumentation test,Bundle out){
    Context app=test.getTargetContext();
    long t=System.nanoTime();
    TypeSuggestions.prepare(app);
    out.putLong("typing_prepare_ms",(System.nanoTime()-t)/1_000_000);
    List<String> custom=Arrays.asList("ACFA","mL");
    for(String left:new String[]{"il ","elle ","on ","Il y ","la patiente ","mal ","je vais ","rendez-vous ","traitement ",""}){
      String[] actual=TypeSuggestions.suggest(app,left,"a",custom);
      boolean verb=Arrays.asList("il ","elle ","on ","Il y ","la patiente ").contains(left);
      if(!Arrays.equals(actual,new String[]{verb?"a":"à",verb?"à":"a","ACFA"}))
        throw new AssertionError("Choix a/à : "+left+Arrays.toString(actual));
    }
    String[][] checks={{"","medec","médecin"},{"","ac","ACFA"},{"","ml","mL"},{"","coeu","cœur"},
        {"","pati","patients"},{"Le ","pati","patient"},{"La ","pati","patiente"},{"","Bonj","Bonjour"}};
    for(String[] row:checks){
      String[] actual=TypeSuggestions.suggest(app,row[0],row[1],custom);
      if(actual.length==0||actual.length>3||!row[2].equals(actual[0]))
        throw new AssertionError("Suggestion : "+row[1]+Arrays.toString(actual));
    }
    String[] queries={"p","pa","pat","pati","patient","a","co","con","med","dou","metfo","parac"};
    long[] samples=new long[120];
    for(int i=0;i<samples.length;i++){
      t=System.nanoTime();
      TypeSuggestions.suggest(app,"Le ",queries[i%queries.length],custom);
      samples[i]=(System.nanoTime()-t)/1000;
    }
    Arrays.sort(samples);
    out.putLong("typing_suggest_median_us",samples[60]);
    out.putLong("typing_suggest_p95_us",samples[113]);
    out.putString("type_suggestions","PASS");
  }
}
