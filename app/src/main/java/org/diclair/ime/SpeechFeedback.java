package org.diclair.ime;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Device-local vetoes on a particular direction of a dictated replacement. */
final class SpeechFeedback {
  private static final String VETOES="dictation-vetoes-v1";
  private static final String ENABLED="automaticSpeechCorrections";
  private static final Pattern SPACES=Pattern.compile("[\\p{Z}\\s]+");
  private static final char[] HEX="0123456789abcdef".toCharArray();
  private SpeechFeedback(){}

  static boolean enabled(Context c){
    return c.getSharedPreferences(SpeechConfig.STORE,Context.MODE_PRIVATE).getBoolean(ENABLED,true);
  }
  static void setEnabled(Context c,boolean on){
    c.getSharedPreferences(SpeechConfig.STORE,Context.MODE_PRIVATE).edit().putBoolean(ENABLED,on).apply();
  }
  private static SharedPreferences vetoes(Context c){
    return c.getSharedPreferences(VETOES,Context.MODE_PRIVATE);
  }
  private static String normalize(String s){
    if(s==null)return "";
    // Keep accents and word boundaries. Fold typographical variants only.
    String lower=Normalizer.normalize(s.toLowerCase(Locale.FRANCE),Normalizer.Form.NFC)
        .replace('’','\'').replace('‐','-').replace('‑','-');
    return SPACES.matcher(lower).replaceAll(" ").trim();
  }
  private static String fingerprint(String from,String to){
    String source=normalize(from),target=normalize(to);
    if(source.isEmpty()||target.isEmpty()||source.equals(target))return null;
    try{
      MessageDigest digest=MessageDigest.getInstance("SHA-256");
      byte[] first=source.getBytes(StandardCharsets.UTF_8);
      // Prefix the length so that the pair cannot alias a different split.
      for(int shift=24;shift>=0;shift-=8)digest.update((byte)(first.length>>>shift));
      digest.update(first);
      byte[] bytes=digest.digest(target.getBytes(StandardCharsets.UTF_8));
      char[] out=new char[bytes.length*2];
      for(int i=0;i<bytes.length;i++){
        out[2*i]=HEX[(bytes[i]&255)>>>4];
        out[2*i+1]=HEX[bytes[i]&15];
      }
      return new String(out);
    }catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
  }
  static boolean rejected(Context c,String from,String to){
    String key=fingerprint(from,to);
    return key!=null&&vetoes(c).contains(key);
  }
  static void reject(Context c,String from,String to){
    String key=fingerprint(from,to);
    if(key!=null)vetoes(c).edit().putBoolean(key,true).apply();
  }
  static int count(Context c){return vetoes(c).getAll().size();}
  static void clear(Context c){vetoes(c).edit().clear().apply();}
}
