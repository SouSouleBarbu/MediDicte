package org.diclair.ime;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceSpellingTest {
  private static void spelled(String expected,String input,String... words){
    VoiceSpelling.Result r=VoiceSpelling.parse(input);
    assertEquals(input,expected,r.text);
    assertFalse(input,r.uncertain);
    assertEquals(words.length,r.count);
    assertEquals(Arrays.asList(words),r.words);
    assertEquals(words.length==0?"":words[words.length-1],r.last);
  }
  @Test public void medicalAndGeneral(){
    spelled("ACFA","Épelle Alpha Charlie Foxtrot Alpha","ACFA");
    spelled("Diagnostic : ACFA.","Diagnostic : épelle Alpha, Charlie, Fox-trot, Alpha.","ACFA");
    spelled("ECG normal.","Épelle Écho Charlie Golf fin épellation normal.","ECG");
    spelled("IRM!","EPELLE India Roméo Mike!","IRM");
    spelled("SNCF.","Épelez Sierra Novembre Charlie Fox trot.","SNCF");
    spelled("Code, TGV.","Code, épelle Tango Golf Victor.","TGV");
    spelled("CIV, merci.","Épelle Charlie India Victor, fin de l’épellation, merci.","CIV");
  }
  @Test public void codeWordsAndAsrVariants(){
    String alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    spelled(alphabet,"Épelle Alpha Bravo Charlie Delta Echo Foxtrot Golf Hotel India Juliett Kilo Lima Mike "
        +"November Oscar Papa Quebec Romeo Sierra Tango Uniform Victor Whiskey X-ray Yankee Zulu",alphabet);
    spelled(alphabet,"Épelle Alfa Bravo Charly Delta Écho Fox Trot Golf Hôtel India Juliette Kilo Lima Mike "
        +"Novembre Oscar Papa Québec Roméo Sierra Tango Uniforme Victor Whisky X Ray Yankee Zoulou",alphabet);
    spelled("HQUW.","Épelle Ho\u0302tel Que\u0301bec Uniforme Whisky.","HQUW");
  }
  @Test public void lettersAndAlreadyTranscribed(){
    for(String form:new String[]{"a c f a","A C F A","A, C, F, A","A.C.F.A","A. C. F. A",
        "A-C-F-A","ACFA","ALPHA CHARLIE FOXTROT ALPHA","A Charlie Foxtrot A"}){
      spelled("ACFA.","Épelle "+form+".","ACFA");
    }
    spelled("AQFA.","Épelle Alpha Québec Foxtrot Alpha.","AQFA");
    spelled("II.","Épelle India India.","II");
    spelled("ACFA. À demain.","Épelle A C F A. À demain.","ACFA");
    spelled("AB CD","Épelle A B fin épellation épelle C D","AB","CD");
  }
  @Test public void onlyExplicitCommands(){
    for(String line:new String[]{"Alpha Charlie Foxtrot Alpha.","Il épelle Alpha Bravo.",
        "J’épelle mon nom.","On me demande comment épeler Alpha Bravo.",
        "Épellation.","Épelé par le patient.","Épais ECG.","Ébelle sourit.","Et Pierre est rentré.",
        "Le code radio Alpha Bravo.","Code radio du véhicule.","Alphabet radio français.",
        "Il dit « épelle Alpha Bravo ».", "Il dit « Voilà l’ordre. Épelle Alpha Bravo. »",
        "« Épelle Alpha Bravo. »", "Je cite \"Épelle Alpha Bravo.\"",
        "C’est une épellation.","Le patient a une ACFA.","Rien à signaler.",""}){
      spelled(line,line);
    }
  }
  @Test public void otherTriggersAndFrenchRecognition(){
    spelled("RSVP.","Épel Roméo Sierra Victor Papa.","RSVP");
    spelled("TGV.","Épel TGV.","TGV");
    spelled("ECG.","E pel écho Charlie Golf.","ECG");
    spelled("BPCO.","É pel bravo papa Charlie Oscar.","BPCO");
    spelled("CRP.","Ébelle Charlie Roméo papa.","CRP");
    spelled("TDM.","Et Peltango delta Maik.","TDM");
    spelled("GPS.","Épelgolf papa Sierra.","GPS");
    spelled("IRM.","Code radio India Roméo Maïk.","IRM");
    spelled("TC.","Alphabet radio, tango charlie.","TC");
    spelled("AB.","J’épelle Alpha Bravo.","AB");
    spelled("ABC.","J'épelle A B C.","ABC");
    spelled("AB CD.","Code radio Alpha Bravo fin épellation alphabet radio Charlie Delta.","AB","CD");
  }
  @Test public void gluedCodeWordsMustCoverTheWholeToken(){
    spelled("ABCD.","Code radio AlphaBravoCharlieDelta.","ABCD");
    spelled("JT.","Épelle JulietTango.","JT");
    spelled("RMSG.","Épel RoméoMaïk Sierragolf.","RMSG");
    for(String line:new String[]{"Épel alpha Charlifax strat alpha.","Épel India roméomaque.",
        "Épelle Lima TangoABC.","Épelgolf papa SierraXYZ.","Code radio AlphaBravo mauvais.",
        "Épelle Bravo quelconqueTango.","J’épelle Delta inconnue."}){
      VoiceSpelling.Result r=VoiceSpelling.parse(line);
      assertEquals(line,r.text);assertTrue(line,r.uncertain);assertTrue(r.words.isEmpty());
    }
    for(String line:new String[]{"Ébelle ABCD.","Et PelascFA.","Et PelpdF.","ÉpelXYZ.","Épelsière à novembre."}){
      spelled(line,line);
    }
  }
  @Test public void restrictedFrenchAlternatives(){
    spelled("ACFA.","Code radio Alpha Charlie France Alpha.","ACFA");
    spelled("FMNSU.","Alphabet radio François Michel Nicolas Sophie Ursule.","FMNSU");
    spelled("USF.","Épelle Ursule Sophie Francois.","USF");
    spelled("Michel Nicolas et Sophie.","Michel Nicolas et Sophie.");
    spelled("Elle épelle François Michel.","Elle épelle François Michel.");
    VoiceSpelling.Result unknown=VoiceSpelling.parse("Épelle Michel Laurent Sophie.");
    assertTrue(unknown.uncertain);assertEquals("Épelle Michel Laurent Sophie.",unknown.text);
  }
  @Test public void recognizerAliasesOnlyInClearRadioSequences(){
    spelled("BFT.","Code radio Bravo Faxstrat Tango.","BFT");
    spelled("BFT.","Épelle Bravo Fox Trot Tango.","BFT");
    spelled("TGV.","Code radio TGV.","TGV");
    spelled("IRM.","Eppel India Roméo Mike.","IRM");
    for(String line:new String[]{"Épelle B Faxstrat T.","Épelle Faxstrat Alpha.",
        "Code radio Fstrat Fstrat Alpha Bravo.","Faxstrat alpha alpha."}){
      assertEquals(line,VoiceSpelling.parse(line).text);
    }
  }
  @Test public void neverReturnAPartialSequence(){
    for(String line:new String[]{"Épelle", "Épelle Alpha.", "Épelle A.","Épelle mon nom.",
        "Épelle A C mot F A.","Épelle Alpha Charlie BLEU Foxtrot Alpha.",
        "Épelle Alpha Charlie inconnu fin épellation.","Épelle A B/3.","Épelle ACFA 3.",
        "Épelle Alpha Charlie Ximageray Alpha.", "Épelle Alpha Charlie 123 Alpha.",
        "Épelle A B moins C.","Épelle Alpha Bravo, mauvais, Delta."}){
      VoiceSpelling.Result r=VoiceSpelling.parse(line);
      assertEquals(line,r.text);assertTrue(line,r.uncertain);
      assertEquals(0,r.count);assertTrue(r.words.isEmpty());assertEquals("",r.last);
    }
    VoiceSpelling.Result both=VoiceSpelling.parse("Épelle Alpha Bravo. Épelle A inconnu B.");
    assertEquals("AB. Épelle A inconnu B.",both.text);
    assertTrue(both.uncertain);assertEquals(1,both.count);assertEquals("AB",both.last);
  }
  @Test public void replayAndCommands(){
    String initial="Épelle Alpha Charlie";
    spelled("AC",initial,"AC");
    spelled("ACFA.",initial+" Foxtrot Alpha.","ACFA");
    spelled("ACFA, je corrige, ACL.","Épelle A C F A, je corrige, épelle A C L.","ACFA","ACL");
    spelled("AB. AB. CD.","Épelle A B. Épelle A B. Épelle C D.","AB","AB","CD");
    spelled("AB. Clavier, termine la dictée.","Épelle A B. Clavier, termine la dictée.","AB");
    String text=VoiceSpelling.parse("Sigle ACFA. Remplace ACFA par épelle A Q F A. Clavier, termine la dictée.").text;
    VoiceEdits.Result edited=VoiceEdits.parse(text,Collections.emptyList());
    assertEquals("Sigle AQFA.",edited.text);assertTrue(edited.finish);
  }
  @Test(expected=UnsupportedOperationException.class)
  public void immutableWords(){
    VoiceSpelling.parse("Épelle A B.").words.add("CD");
  }
}
