package org.diclair.ime;

import static android.text.InputType.*;
import static org.diclair.ime.EditorMode.*;
import static org.junit.Assert.*;
import org.junit.Test;

public class EditorModeTest {
  private EditorMode mode(int type,String hint){return classify(type,hint,null,null);}

  @Test public void keysAndRecordingAreIndependent(){
    for(int t:new int[]{TYPE_CLASS_NUMBER,TYPE_CLASS_PHONE,TYPE_CLASS_DATETIME,
        TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD}){
      assertTrue(supported(t));
      assertTrue(EditorRules.protectedField(t));
      assertTrue(mode(t,null).literal());
      assertFalse(CorrectionBook.allowed(t,0));
    }
    assertFalse(supported(TYPE_NULL));assertFalse(supported(15));
  }
  @Test public void addressesWinOverHints(){
    assertEquals(EMAIL,mode(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_ADDRESS|TYPE_TEXT_FLAG_CAP_SENTENCES,"OTP"));
    assertEquals(EMAIL,mode(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,null));
    assertEquals(URL,mode(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_URI,"Code de validation"));
    assertEquals(TEXT,mode(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_SUBJECT,null));
  }
  @Test public void dateTimeAndPhone(){
    assertEquals(DATE,mode(TYPE_CLASS_DATETIME|TYPE_DATETIME_VARIATION_DATE,null));
    assertEquals(TIME,mode(TYPE_CLASS_DATETIME|TYPE_DATETIME_VARIATION_TIME,null));
    assertEquals(DATETIME,mode(TYPE_CLASS_DATETIME,null));
    assertEquals(PHONE,mode(TYPE_CLASS_PHONE,"Téléphone"));
  }
  @Test public void onlyNumbersWithMatchingFlagsGetExtraKeys(){
    for(int flag:new int[]{0,TYPE_NUMBER_FLAG_DECIMAL,TYPE_NUMBER_FLAG_SIGNED,
        TYPE_NUMBER_FLAG_DECIMAL|TYPE_NUMBER_FLAG_SIGNED}){
      int t=TYPE_CLASS_NUMBER|flag;
      assertEquals(NUMBER,mode(t,null));
      assertEquals((flag&TYPE_NUMBER_FLAG_SIGNED)!=0,NUMBER.signed(t));
      assertEquals((flag&TYPE_NUMBER_FLAG_DECIMAL)!=0,NUMBER.decimal(t));
      assertFalse(PIN.decimal(t));assertFalse(PIN.signed(t));
    }
  }
  @Test public void passwordAndPinOverrideAllOtherHints(){
    for(int flag:new int[]{TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_VARIATION_WEB_PASSWORD,
        TYPE_TEXT_VARIATION_VISIBLE_PASSWORD}){
      assertEquals(PASSWORD,mode(TYPE_CLASS_TEXT|flag,"SMS code"));
    }
    assertEquals(PIN,mode(TYPE_CLASS_NUMBER|TYPE_NUMBER_VARIATION_PASSWORD|TYPE_NUMBER_FLAG_SIGNED,"OTP"));
    assertTrue(OTP.sensitive()&&PASSWORD.sensitive()&&PIN.sensitive());
    assertTrue(PIN.keypad()&&OTP.keypad()&&!PASSWORD.keypad());
  }
  @Test public void verificationCodeMetadata(){
    for(String hint:new String[]{"Votre code de vérification","code de validation","OTP","Code SMS",
        "Code à usage unique","one-time-code","code d’authentification","Verification code","Code reçu par SMS"}){
      assertEquals(hint,OTP,mode(TYPE_CLASS_TEXT,hint));assertEquals(OTP,mode(TYPE_CLASS_NUMBER,hint));
    }
    assertEquals(OTP,classify(TYPE_CLASS_TEXT,null,null,"otp_code"));
    assertEquals(OTP,classify(TYPE_CLASS_TEXT,null,"2FA",null));
  }
  @Test public void doNotMistakeOrdinaryMessagesForCodes(){
    for(String hint:new String[]{null,"Code postal","Message SMS","Message RCS","Code patient","Compte rendu","mot de passe oublié ?","Code CIM-10","Photo","SMS"}){
      assertEquals(TEXT,mode(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_SHORT_MESSAGE,hint));
    }
    assertEquals(NUMBER,mode(TYPE_CLASS_NUMBER,"Code postal"));
  }
  @Test public void websiteShortcutsDoNotDoubleThePeriodOrProtocol(){
    assertEquals("https://",FieldShortcut.suffix(URL,"https://",""));
    assertEquals("//",FieldShortcut.suffix(URL,"https://","https:"));
    assertEquals("",FieldShortcut.suffix(URL,"https://","https://"));
    assertEquals(".fr",FieldShortcut.suffix(URL,".fr","https://exemple"));
    assertEquals("fr",FieldShortcut.suffix(URL,".fr","exemple."));
    assertEquals("om",FieldShortcut.suffix(URL,".com","exemple.c"));
    assertEquals("",FieldShortcut.suffix(URL,".com","EXEMPLE.COM"));
  }
  @Test public void domainsHandleAnAtSignOrPartialInput(){
    String g="domain:gmail.com";
    assertEquals("@gmail.com",FieldShortcut.suffix(EMAIL,g,"nom.prenom"));
    assertEquals("gmail.com",FieldShortcut.suffix(EMAIL,g,"nom@"));
    assertEquals("ail.com",FieldShortcut.suffix(EMAIL,g,"a@example.fr, nom@Gm"));
    assertEquals("",FieldShortcut.suffix(EMAIL,g,"a@ailleurs"));
    assertEquals("",FieldShortcut.suffix(EMAIL,"@","a@"));
    assertEquals("@outlook.fr",FieldShortcut.suffix(EMAIL,"domain:outlook.fr","nom"));
  }
  @Test public void shortcutsNeverInspectSecretFields(){
    for(EditorMode mode:new EditorMode[]{PASSWORD,PIN,OTP,TEXT,NUMBER,PHONE}){
      for(String key:new String[]{"domain:gmail.com","https://",".com",".fr","@"}){
        assertFalse(FieldShortcut.supported(mode,key));
      }
    }
  }
}
