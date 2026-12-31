package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;

public class TraceContextTest {
  private static SwipeContext.Hint used(String voice,int mask){
    return new SwipeContext.Hint("",SwipeContext.spoken(voice),mask);
  }
  private static TraceContext snapshot(String left){
    return TraceContext.capture(true,left,used("",0),4,22);
  }
  @Test public void disabledByDefaultThroughGate(){
    assertNull(TraceContext.capture(false,"Le texte à ignorer",used("Séquence privée",7),0,1));
  }
  @Test public void previousWordsAndDomainAreIndependentOfRanking(){
    TraceContext x=snapshot("Texte privé. Son TRAITEMENT par ");
    assertArrayEquals(new String[]{"traitement","par"},x.previous);assertEquals(2,x.domain);
    assertEquals(1,snapshot("Le patient présente un ").domain);
    assertEquals(0,snapshot("Le patient est ici. Demain matin ").domain);
    assertArrayEquals(new String[]{"demain","matin"},snapshot("Le patient est ici. Demain matin ").previous);
  }
  @Test public void cursorBoundariesAndAccents(){
    assertArrayEquals(new String[0],snapshot(null).previous);
    assertArrayEquals(new String[0],snapshot("Consultation terminée. ").previous);
    assertArrayEquals(new String[]{"élevée"},snapshot("Autre phrase. E\u0301leve\u0301e ").previous);
    assertArrayEquals(new String[]{"une","toux"},snapshot("Début d’une toux ").previous);
  }
  @Test public void unsafeFragmentsAreDroppedFromTheLeft(){
    assertArrayEquals(new String[]{"avec"},snapshot("Examen aa@bb.fr avec ").previous);
    assertArrayEquals(new String[0],snapshot("Code XJ18209 ").previous);
    assertArrayEquals(new String[]{"ensuite"},snapshot("ancien "+"x".repeat(150)+" ensuite ").previous);
    assertArrayEquals(new String[0],snapshot("ancien "+"x".repeat(65)).previous);
  }
  @Test public void fullPoolIntersectionDoesNotExposeDictation(){
    SwipeContext.Hint h=used("Mention secrète. Metformine et ASPIRINE.",4);
    String[] pool={"premier","deuxième","troisième","metformine","aspirine","metformine"};
    assertTrue(TraceContext.capture(true,"",h,5,7).voiceAvailable);
    assertArrayEquals(new String[]{"metformine","aspirine"},TraceContext.matches(h,pool));
  }
  @Test public void noVoiceWhenMemoryOffOrEmpty(){
    for(SwipeContext.Hint h:new SwipeContext.Hint[]{used("aspirine",3),used("",4),used("Un mot",4)}){
      assertFalse(TraceContext.capture(true,"",h,0,1).voiceAvailable);
      assertArrayEquals(new String[0],TraceContext.matches(h,new String[]{"aspirine"}));
    }
  }
}
