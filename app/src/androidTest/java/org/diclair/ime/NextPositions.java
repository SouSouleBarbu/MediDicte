package org.diclair.ime;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared by the offline corpus builder and the instrumented next-word replay. */
final class NextPositions {
  private NextPositions() {}

  interface Visit {
    void at(String left,String target);
  }

  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+(?:[-'’][\\p{L}\\p{M}]+)*");

  static String key(String text){
    return Normalizer.normalize(text.replace('’','\'').toLowerCase(Locale.FRENCH),Normalizer.Form.NFC);
  }

  static void each(String text,Visit visit){
    Matcher m=WORD.matcher(text);
    while(m.find()){
      int pos=m.start();
      if(pos==0||m.end()-pos>60||!Character.isLetter(text.codePointAt(pos)))continue;
      char sep=text.charAt(pos-1);
      if(sep!='\t'&&Character.getType(sep)!=Character.SPACE_SEPARATOR)continue;
      if(m.end()<text.length()){
        char next=text.charAt(m.end());
        if(Character.isDigit(next)||"@_/#=\\+’'-".indexOf(next)>=0)continue;
      }
      // Same 140-character prefix as Typing.before. Never cross a message,
      // use the target as prefix, or require it to be in the model lexicon.
      String left=text.substring(Math.max(0,pos-140),pos);
      String ctx=NextWords.context(left);
      if(ctx.isEmpty())continue;
      visit.at(left,key(m.group()));
    }
  }
}
