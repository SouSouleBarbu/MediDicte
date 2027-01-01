package org.diclair.ime;

import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.diclair.ime.VoiceCalibration.*;

public class VoiceCalibrationTest {
  @Test public void balancedDisjointSets(){
    HashSet<String> seen=new HashSet<>();
    for(boolean evaluation:new boolean[]{false,true}){
      int medicalCount=0;
      for(int i=0;i<SIZE;i++){
        String sentence=prompt(evaluation,i);
        assertTrue(sentence,seen.add(sentence));
        if(medical(i))medicalCount++;
        assertTrue(new Score(sentence,sentence,sentence).words>=4);
      }
      assertEquals(8,medicalCount);
    }
    assertEquals(32,seen.size());
  }
  @Test public void accentsCountButCaseAndPunctuationDoNot(){
    Score s=new Score("J’ai déjà vu l’hôpital.","J'ai DEJA vu l'hôpital", "j'ai déjà vu l'hôpital !");
    assertEquals(6,s.words);assertEquals(1,s.rawErrors);assertEquals(0,s.personalErrors);
  }
  @Test public void mistakesAndRegressions(){
    Score s=new Score("Je reçois le colis.","Je reçois le colis.","Je reçois les deux collis.");
    assertEquals(4,s.words);assertEquals(0,s.rawErrors);assertEquals(3,s.personalErrors);
    s=new Score("La toux est grasse.","La toux est grâce.","La toux est grasse.");
    assertEquals(1,s.rawErrors);assertEquals(0,s.personalErrors);
    assertEquals(4,new Score("La toux est grasse.","","").rawErrors);
    assertEquals(1,new Score("Valeur 3,5.","Valeur 35.","Valeur 3.5.").rawErrors);
    assertEquals(0,new Score("Valeur 3,5.","Valeur 35.","Valeur 3.5.").personalErrors);
  }
  @Test public void rateCanExceedOneHundred(){
    assertEquals("125,0 %",percent(5,4));
    assertEquals("—",percent(0,0));
  }
}
