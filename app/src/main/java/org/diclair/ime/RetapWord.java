package org.diclair.ime;

/** A single editable French word. Offsets are Android UTF-16 indices, not code point counts. */
final class RetapWord {
  final int start,end,cursor;
  final String left,raw,right;
  private RetapWord(String text,int a,int b,int pos){
    start=a;end=b;cursor=pos;
    raw=text.substring(a,b);
    left=text.substring(Math.max(0,a-140),a);
    right=text.substring(b,Math.min(text.length(),b+100));
  }
  private static boolean letter(int cp){
    int type=Character.getType(cp);
    return Character.isLetter(cp)||type==Character.NON_SPACING_MARK||type==Character.COMBINING_SPACING_MARK;
  }
  private static boolean part(String text,int i){
    return letter(text.codePointAt(i))||
        FrenchCompounds.hyphen(text.charAt(i))&&i>0&&i+1<text.length()&&
        letter(text.codePointBefore(i))&&Character.isLetter(text.codePointAt(i+1));
  }
  private static boolean joined(String text,int i,int step){
    if(i<0||i>=text.length())return false;
    char c=text.charAt(i);
    // A hyphen left outside the span can join an identifier such as COVID-19.
    if(FrenchCompounds.hyphen(c)||Character.isDigit(c)||"@_/#\\=+%".indexOf(c)>=0)return true;
    if(c!='.'&&c!=':')return false;
    int j=i+step;
    return j>=0&&j<text.length()&&(Character.isLetterOrDigit(text.charAt(j))||text.charAt(j)=='/');
  }
  static RetapWord at(String text,int pos){
    if(pos<0||pos>text.length()||pos>0&&pos<text.length()&&
        Character.isSurrogatePair(text.charAt(pos-1),text.charAt(pos)))return null;
    int a=pos,b=pos;
    while(a>0){
      int previous=a-Character.charCount(text.codePointBefore(a));
      if(!part(text,previous))break;
      a=previous;
      if(b-a>60)return null;
    }
    while(b<text.length()&&part(text,b)){
      b+=Character.charCount(text.codePointAt(b));
      if(b-a>60)return null;
    }
    if(a==b||!Character.isLetter(text.codePointAt(a))||joined(text,a-1,-1)||joined(text,b,1))return null;
    // Keep the elision outside the span, e.g. l’ in l’après-midi.
    if(b-a<=2&&b<text.length()&&"’'".indexOf(text.charAt(b))>=0&&
        b+1<text.length()&&letter(text.codePointAt(b+1)))return null;
    // Check the whole non-space token to reject e-mail, URLs and linked identifiers.
    for(int dir:new int[]{-1,1}){
      int i=dir<0?a-1:b;
      for(int n=0;i>=0&&i<text.length()&&n<256;i+=dir,n++){
        char c=text.charAt(i);
        if(Character.isSpaceChar(c)||Character.isWhitespace(c)||",;!?()«»[]".indexOf(c)>=0)break;
        if(c=='@'||c=='_'||c=='/'||c=='\\'||c=='#')return null;
      }
    }
    return new RetapWord(text,a,b,pos);
  }
  boolean same(RetapWord other){
    return other!=null&&cursor==other.cursor&&start==other.start&&raw.equals(other.raw)
        &&left.equals(other.left)&&right.equals(other.right);
  }
}
