package org.diclair.ime;

import android.text.InputType;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Sentence boundaries in the small window immediately before the cursor. No text is retained. */
final class SentenceCase {
  static final int WINDOW=96;
  private static final List<String> ABBREVIATIONS=Arrays.asList(
      "m","mm","mme","mmes","mlle","mlles","dr","dre","drs","pr","prof","st","ste",
      "cf","ex","p","av","bd","env","fig","réf","réfs","tél","tel","vol","chap",
      "antéc","cp","cpr","posol","ord","trait","ttt","inj","sol","gél","amp","min");
  private static final List<String> UNITS=Arrays.asList("mg","mcg","µg","μg","kg","g","ng","mg/dl",
      "mL","ml","dL","dl","cm","mm","mmol","mmHg","bpm","pH","hPa","kPa","mEq","mUI");

  static boolean eligible(int type){
    if(EditorRules.protectedField(type))return false;
    return switch(type&InputType.TYPE_MASK_VARIATION){
      case InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
          InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_FILTER,
          InputType.TYPE_TEXT_VARIATION_PHONETIC -> false;
      default -> true;
    };
  }
  private static boolean space(char c){
    return Character.isWhitespace(c)||Character.isSpaceChar(c);
  }
  static boolean begins(CharSequence left,boolean insertsSpace){
    if(left==null)return false;
    int i=left.length();
    boolean separator=insertsSpace;
    while(i>0){
      char c=left.charAt(i-1);
      if(c=='\n'||c=='\r'||c=='\u2028'||c=='\u2029')return true;
      if(space(c))separator=true;
      else if("«“\"‘([{\u2014".indexOf(c)<0)break;
      i--;
    }
    if(i==0)return left.length()<WINDOW;
    if(!separator)return false;
    // Closing quotes and brackets may follow sentence punctuation.
    while(i>0&&"»”\"’)]}".indexOf(left.charAt(i-1))>=0){
      i--;
      while(i>0&&space(left.charAt(i-1))){
        if(left.charAt(i-1)=='\n'||left.charAt(i-1)=='\r')return true;
        i--;
      }
    }
    if(i==0)return false;
    char mark=left.charAt(--i);
    if(mark=='!'||mark=='?'||mark=='…')return true;
    if(mark!='.')return false;
    if(i>0&&left.charAt(i-1)=='.')return true;
    int end=i;
    while(i>0&&Character.isLetter(left.charAt(i-1)))i--;
    if(end-i==1&&Character.isUpperCase(left.charAt(i)))return false;
    if(i>0&&left.charAt(i-1)=='.'&&end-i==1)return false;
    String previous=left.subSequence(i,end).toString().toLowerCase(Locale.FRANCE);
    return !ABBREVIATIONS.contains(previous);
  }
  static String word(String s,int mode,boolean automatic){
    if(mode==0||s.isEmpty())return s;
    if(mode==2)return s.toUpperCase(Locale.FRANCE);
    if(automatic&&UNITS.contains(s))return s;
    return s.substring(0,1).toUpperCase(Locale.FRANCE)+s.substring(1);
  }

  // Manual lowercase is a real override even if Android repeats a selection update.
  private int manual=-1;
  private boolean automatic;
  private long lastTap=-360;
  int mode(){return manual>=0?manual:automatic?1:0;}
  boolean manual(){return manual>=0;}
  void update(boolean value){automatic=value;}
  void reset(){manual=-1;consumed();}
  void consumed(){
    automatic=false;
    if(manual!=2)manual=-1;
    lastTap=-360;
  }
  void toggle(long now){
    if(mode()!=2&&now-lastTap<360){manual=2;lastTap=-360;}
    else {
      boolean locked=mode()==2;
      manual=mode()==0?1:0;
      lastTap=locked?-360:now;
    }
  }
}
