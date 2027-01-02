package org.diclair.ime;

import java.util.Locale;
import java.util.regex.Pattern;

/** Only the newly typed key and horizontal spaces immediately before it may be edited. */
final class FrenchSpacing {
  static final String SETTING="frenchSpacing";
  static final String NARROW="\u202f", NBSP="\u00a0";
  static final int WINDOW=140;
  private static final String PUNCT=",.;:!?…«»";
  private static final Pattern ADDRESS=Pattern.compile(
      "(?:https?|ftps?|file|content|geo|market|tel|mailto|sms|sftp):?|www\\.|localhost:?|"+
      "[^\\s.]+(?:\\.[\\p{L}\\p{N}-]+)+[/:?#].*");
  static final class Change {
    final int remove;
    final String insert;
    Change(int n,String s){remove=n;insert=s;}
  }
  static boolean pad(char c){return c==' '||c=='\u202f'||c=='\u00a0';}
  static boolean padded(String s){return !s.isEmpty()&&pad(s.charAt(0));}
  static String bare(String s){return padded(s)?s.substring(1):s;}
  private static boolean whitespace(char c){return Character.isWhitespace(c)||Character.isSpaceChar(c);}
  private static boolean address(String s,int end){
    int i=end;
    while(i>0&&!whitespace(s.charAt(i-1))&&"«»([{\"".indexOf(s.charAt(i-1))<0)i--;
    String t=s.substring(i,end).toLowerCase(Locale.ROOT);
    return t.indexOf('@')>=0||t.contains("://")||t.startsWith("www.")||t.startsWith("//")
        ||t.startsWith("mailto:")||t.startsWith("tel:")||ADDRESS.matcher(t).matches();
  }
  static String glidePrefix(String left,boolean active){
    if(left.isEmpty())return "";
    char last=left.charAt(left.length()-1);
    if(active&&last=='«')return NBSP;
    return whitespace(last)||"([«’'-‐‑/".indexOf(last)>=0?"":" ";
  }
  /** No phantom space in the editor. Tell the shift key when the next letter will be separated. */
  static boolean endsSentence(CharSequence left){
    int end=left.length();
    if(end==0||"!?…»".indexOf(left.charAt(end-1))<0)return false;
    return !address(left.toString(),end);
  }
  static Change plan(String left,String key){
    Change literal=new Change(0,key);
    if(left.isEmpty()||key.codePointCount(0,key.length())!=1)return literal;
    int end=left.length(),cp=key.codePointAt(0);
    char last=left.charAt(end-1);
    if(PUNCT.indexOf(cp)<0){
      if(last=='«'&&(cp==' '||Character.isLetterOrDigit(cp)||"([\"".indexOf(cp)>=0))
        return new Change(0,cp==' '?NBSP:NBSP+key);
      if(!Character.isLetterOrDigit(cp)&&"([\"".indexOf(cp)<0)return literal;
      if(",;:!?…».".indexOf(last)<0||address(left,end))return literal;
      // Preserve decimal separators, times, ratios and medical notation.
      if(end>1&&Character.isDigit(left.charAt(end-2))&&",.:".indexOf(last)>=0
          &&Character.isDigit(cp))return literal;
      // A lowercase continuation of a single dot may be a bare host, a mailbox or an abbreviation.
      if(last=='.'&&!left.endsWith("..")&&!Character.isUpperCase(cp))return literal;
      if(last==':'&&end==1)return literal;
      return new Change(0," "+key);
    }
    int stop=end;
    while(stop>0&&pad(left.charAt(stop-1)))stop--;
    // Keep indentation intact, even on a line containing only whitespace.
    if(stop==0||whitespace(left.charAt(stop-1)))return literal;
    char prev=left.charAt(stop-1);
    if(cp=='«'){
      if(stop!=end||"([{'’".indexOf(prev)>=0)return literal;
      return new Change(0,(prev=='«'?NBSP:" ")+key);
    }
    String space="";
    if(cp=='»'){
      if(prev!='«')space=NBSP;
    }else if(cp==':'||cp=='!'||cp=='?'||cp==';'){
      if(stop==end&&(address(left,end)||cp==':'&&Character.isDigit(prev)))return literal;
      if("([{'’".indexOf(prev)>=0)return literal;
      if(prev=='«')space=NBSP;
      else if("!?;:".indexOf(prev)<0)space=cp==':'?NBSP:NARROW;
    }
    int n=end-stop;
    if(n==space.length()&&left.endsWith(space))return literal;
    return new Change(n,space+key);
  }
  private FrenchSpacing(){}
}
