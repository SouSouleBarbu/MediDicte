package org.diclair.ime;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only use the metadata supplied for this editor. Never inspect a message or the typed value. */
enum EditorMode {
  TEXT, EMAIL, URL, PHONE, NUMBER, OTP, DATE, TIME, DATETIME, PASSWORD, PIN;

  boolean literal(){return this!=TEXT;}
  boolean sensitive(){return this==PASSWORD||this==PIN||this==OTP;}
  boolean keypad(){
    return switch(this){
      case PHONE,NUMBER,OTP,DATE,TIME,DATETIME,PIN -> true;
      default -> false;
    };
  }
  boolean signed(EditorInfo f){return f!=null&&signed(f.inputType);}
  boolean decimal(EditorInfo f){return f!=null&&decimal(f.inputType);}
  boolean signed(int type){return this==NUMBER&&(type&InputType.TYPE_NUMBER_FLAG_SIGNED)!=0;}
  boolean decimal(int type){return this==NUMBER&&(type&InputType.TYPE_NUMBER_FLAG_DECIMAL)!=0;}

  static boolean supported(int type){
    return switch(type&InputType.TYPE_MASK_CLASS){
      case InputType.TYPE_CLASS_TEXT,InputType.TYPE_CLASS_PHONE,InputType.TYPE_CLASS_NUMBER,
        InputType.TYPE_CLASS_DATETIME -> true;
      default -> false;
    };
  }
  static EditorMode detect(EditorInfo f){
    if(f==null)return TEXT;
    return classify(f.inputType,f.hintText,f.label,f.fieldName);
  }
  static EditorMode classify(int type,CharSequence hint,CharSequence label,CharSequence fieldName){
    int variation=type&InputType.TYPE_MASK_VARIATION;
    switch(type&InputType.TYPE_MASK_CLASS){
      case InputType.TYPE_CLASS_PHONE: return PHONE;
      case InputType.TYPE_CLASS_DATETIME:
        return switch(variation){
          case InputType.TYPE_DATETIME_VARIATION_DATE -> DATE;
          case InputType.TYPE_DATETIME_VARIATION_TIME -> TIME;
          default -> DATETIME;
        };
      case InputType.TYPE_CLASS_NUMBER:
        if(variation==InputType.TYPE_NUMBER_VARIATION_PASSWORD)return PIN;
        if((type&(InputType.TYPE_NUMBER_FLAG_SIGNED|InputType.TYPE_NUMBER_FLAG_DECIMAL))!=0)return NUMBER;
        return verification(hint,label,fieldName)?OTP:NUMBER;
      case InputType.TYPE_CLASS_TEXT:
        return switch(variation){
          case InputType.TYPE_TEXT_VARIATION_PASSWORD,InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
              InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> PASSWORD;
          case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> EMAIL;
          case InputType.TYPE_TEXT_VARIATION_URI -> URL;
          default -> verification(hint,label,fieldName)?OTP:TEXT;
        };
      default:return TEXT;
    }
  }

  private static final Pattern CODE=Pattern.compile(
      "\\b(?:otp(?:code)?|2fa|mfa|totp|one time (?:code|password|passcode)|onetimecode|"+
      "(?:verification|security|confirmation|authentication|auth|sms|login|validation) ?code|"+
      "code (?:de |d |a |par |recu par |envoye par )?(?:validation|verification|confirmation|authentification|securite|connexion|usage unique|sms|unique)|"+
      "mot de passe a usage unique)\\b");
  private static final Pattern MARKS=Pattern.compile("\\p{M}+"),OTHER=Pattern.compile("[^a-z0-9]+");
  private static boolean verification(CharSequence hint,CharSequence label,CharSequence name){
    return isCode(hint)||isCode(label)||isCode(name);
  }
  private static boolean isCode(CharSequence s){
    if(s==null||s.length()==0||s.length()>256)return false;
    String lowered=s.toString().toLowerCase(Locale.ROOT);
    String latin=MARKS.matcher(Normalizer.normalize(lowered,Normalizer.Form.NFD)).replaceAll("");
    return CODE.matcher(OTHER.matcher(latin).replaceAll(" ")).find();
  }
}
