package org.diclair.ime;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Word/character edit counts. Accents, numbers and decimal points are significant. */
final class SpeechScore {
  final int words,chars,we,ce;
  static String normalized(String text){
    return Normalizer.normalize(text,Normalizer.Form.NFC).toLowerCase(Locale.FRANCE)
      .replaceAll("(?<=\\d),(?=\\d)",".").replaceAll("(?<![0-9])\\.|\\.(?![0-9])|[^\\p{L}\\p{M}\\p{N}.%]+"," ").trim().replaceAll(" +"," ");
  }
  static int distance(String[] a,String[] b){
    int[] d=new int[b.length+1];
    for(int j=0;j<=b.length;j++)d[j]=j;
    for(int i=1;i<=a.length;i++){
      int prev=d[0];d[0]=i;
      for(int j=1;j<=b.length;j++){
        int cur=d[j];
        d[j]=Math.min(1+Math.min(cur,d[j-1]),prev+(a[i-1].equals(b[j-1])?0:1));prev=cur;
      }
    }
    return d[b.length];
  }
  private static String[] tokens(String s,boolean letters){
    if(s.isEmpty())return new String[0];
    if(!letters)return s.split(" ");
    String[] t=new String[s.length()];for(int i=0;i<t.length;i++)t[i]=s.substring(i,i+1);return t;
  }
  SpeechScore(String expected,String got){
    String a=normalized(expected),b=normalized(got);
    String[] w=tokens(a,false);words=w.length;chars=a.length();
    we=distance(w,tokens(b,false));ce=distance(tokens(a,true),tokens(b,true));
  }
}
