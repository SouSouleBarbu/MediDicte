package org.diclair.ime;

import static org.junit.Assert.*;
import org.junit.Test;

/** Pure decision tests with separate stimuli, independent of calibration or recorded dictations. */
public final class AutoSpeechTest {
  @Test public void exactSplitCanBeQuietWhenEvidenceIsStrong(){
    assertEquals(AutoSpeech.QUIET,AutoSpeech.confidence(
        "amoxici-lline","amoxicilline",3,true,false));
  }
  @Test public void medicineWithSpellingChangeCannotBeSilent(){
    assertEquals(AutoSpeech.VISIBLE,AutoSpeech.confidence(
        "amoxicillinne","amoxicilline",3,true,false));
  }
  @Test public void weakContextOrCompetingAlternativeRequiresApproval(){
    assertEquals(AutoSpeech.REVIEW,AutoSpeech.confidence(
        "amoxicillinne","amoxicilline",1,true,false));
    assertEquals(AutoSpeech.REVIEW,AutoSpeech.confidence(
        "amoxici-lline","amoxicilline",3,true,true));
    assertEquals(AutoSpeech.REVIEW,AutoSpeech.confidence(
        "amoksissiline","amoxicilline",3,true,false));
  }
  private static boolean sensitive(String transcript,String from,String to){
    int a=transcript.indexOf(from);
    assertTrue(a>=0);
    return AutoSpeech.sensitive(transcript,a,a+from.length(),to);
  }
  @Test public void ambiguousPolarityAndNegationStayInReview(){
    assertTrue(sensitive("Bilan avec une hipoglycémie.","hipoglycémie","hypoglycémie"));
    assertTrue(sensitive("Bilan avec une hyperglycémie.","hyperglycémie","hypoglycémie"));
    assertTrue(sensitive("Elle ne prend pas d’amoxiciline.","amoxiciline","amoxicilline"));
    assertTrue(sensitive("Allergie à l’amoxiciline.","amoxiciline","amoxicilline"));
    assertFalse(sensitive("Pas de fièvre. Prescription d’amoxiciline.","amoxiciline","amoxicilline"));
  }
  private static boolean locked(String full,String original){
    int a=full.indexOf(original);
    assertTrue(a>=0);
    return AutoSpeech.protectedForm(full,a,a+original.length(),"amoxicilline");
  }
  @Test public void namesAndAbbreviationsAreProtected(){
    assertTrue(locked("Mme Amoxici-lline","Amoxici-lline"));
    assertTrue(locked("Mon prénom est amoxiciline.","amoxiciline"));
    assertTrue(locked("Prescription AMOXICILINE","AMOXICILINE"));
    assertTrue(locked("Prescription de AmoxiciLine.","AmoxiciLine"));
    assertFalse(locked("Prescription de amoxici-lline.","amoxici-lline"));
  }
  @Test public void numbersQuantitiesDirectionsAndSeparatorsAreProtected(){
    for(String span:new String[]{"amoxi cinq","amoxi mg","amoxi 40","amoxi, line",
        "amoxi gauche","amoxi droit","amoxi sans","amoxi/line","amoxi\nline"}){
      assertTrue(span,locked(span,span));
    }
    assertTrue(locked("amoxiciline2","amoxiciline"));
    assertTrue(locked("amoxi-line","amoxi"));
  }
}
