package org.diclair.ime;

import android.content.Context;
import java.io.*;
import java.util.*;

final class Predictions {
  private Predictions(){}
  private static volatile NextWords current=new NextWords();
  private static volatile boolean ready;
  static NextWords model(){return current;}
  static synchronized void prepare(Context c){
    if(ready)return;
    try(InputStream in=c.getAssets().open("glide/next.tsv")){current=new NextWords(in);}
    catch(IOException|RuntimeException ignored){/* Keep offline built-in contexts available. */}
    ready=true;
  }
  static String[] merge(String[] originals,String[] likely,String prefix,List<String> dictionary){
    if(likely.length==0)return originals;
    if(!prefix.isEmpty()&&Character.isUpperCase(prefix.charAt(0))){
      likely=likely.clone();
      for(int i=0;i<likely.length;i++)likely[i]=TypeSuggestions.cased(likely[i],prefix);
    }
    List<String> out=new ArrayList<>(3);
    if(prefix.equalsIgnoreCase("a")||prefix.equalsIgnoreCase("à")){
      // Keep direct access to both a and à, even after a manual reversal.
      for(int i=0;i<Math.min(2,originals.length);i++)add(out,originals[i]);
    }else if(originals.length>0&&(originals[0].equalsIgnoreCase(prefix)||dictionary.contains(originals[0]))){
      add(out,originals[0]);
    }
    for(String w:likely){
      if(out.size()>=2&&originals.length>0)break;
      add(out,w);
    }
    for(String w:originals)add(out,w);
    for(String w:likely)add(out,w);
    return out.toArray(new String[0]);
  }
  private static void add(List<String> values,String word){
    if(values.size()>=3||word==null||word.isEmpty())return;
    for(String s:values)if(s.equalsIgnoreCase(word))return;
    values.add(word);
  }
}
