package org.diclair.ime;

import static org.junit.Assert.*;
import org.junit.Test;

public class SentenceCaseTest {
  @Test public void frenchBoundaries(){
    for(String text:new String[]{"","  ","\t","Résumé. ","Oui ! ","Quoi ?\u00a0","Après… ",
        "Bonsoir.\n  ","Oui ! » ","« Salut. » « ","Il dit « Bonjour. » ","Fin... ","Mot\n— ","(Encore.) "})
      assertTrue(text,SentenceCase.begins(text,false));
    for(String text:new String[]{"Bonjour ","Oui, ","L’","d'","Voici : ","Œil","point-virgule ; "})
      assertFalse(text,SentenceCase.begins(text,false));
    assertFalse(SentenceCase.begins(null,true));
    assertFalse(SentenceCase.begins(" ".repeat(SentenceCase.WINDOW),false));
  }
  @Test public void glideSeparatesWordsAutomatically(){
    for(String text:new String[]{"Fin.","Bonjour !","Vraiment ?","Salut…","« Salut. »"}){
      assertFalse(text,SentenceCase.begins(text,false));
      assertTrue(text,SentenceCase.begins(text,true));
    }
    assertFalse(SentenceCase.begins("avant",true));
  }
  @Test public void avoidFalseBoundaries(){
    for(String text:new String[]{"Dr. ","Pr. ","Mme. ","M. ","J. ","p. ex. ","1 cp. ","cf. ",
        "Tél. ","p.ex. ","2,5 ","1.5 ","mail@exemple.fr ","exemple.com ","06.00.00.00.00 "}){
      assertFalse(text,SentenceCase.begins(text,false));
      assertFalse(text,SentenceCase.begins(text,true));
    }
    assertFalse(SentenceCase.begins("2.",false));
    assertFalse(SentenceCase.begins("clinique.",false));
    assertTrue(SentenceCase.begins("Fièvre depuis 2 j.  ",false));
  }
  @Test public void onlyEligibleTextFields(){
    for(int type:new int[]{1,0x20001,0x4001,0x41,0xa1,0x20001|0x30})
      assertTrue(SentenceCase.eligible(type));
    for(int type:new int[]{0,2,3,4,0x11,0x21,0x81,0x91,0xb1,0xc1,0xd1,0xe1,0x20011})
      assertFalse(SentenceCase.eligible(type));
  }
  @Test public void accentsUnitsAndUppercase(){
    assertEquals("Évolution",SentenceCase.word("évolution",1,true));
    assertEquals("Œdème",SentenceCase.word("œdème",1,true));
    assertEquals("ACFA",SentenceCase.word("ACFA",1,true));
    assertEquals("mL",SentenceCase.word("mL",1,true));
    assertEquals("mg",SentenceCase.word("mg",1,true));
    assertEquals("Mg",SentenceCase.word("mg",1,false));
    assertEquals("ÉVOLUTION",SentenceCase.word("évolution",2,false));
    assertEquals("acfa",SentenceCase.word("acfa",0,true));
  }
  @Test public void temporaryShiftOverridesAutomatic(){
    SentenceCase s=new SentenceCase();
    s.update(true);assertEquals(1,s.mode());
    s.toggle(100);s.update(true);assertTrue(s.manual());assertEquals(0,s.mode());
    s.consumed();assertEquals(0,s.mode());assertFalse(s.manual());
    s.toggle(900);s.update(false);assertEquals(1,s.mode());
    s.consumed();assertEquals(0,s.mode());
    s.update(true);assertEquals(1,s.mode());
  }
  @Test public void doubleTapLocksEvenAtSentenceStart(){
    for(boolean initial:new boolean[]{false,true}){
      SentenceCase s=new SentenceCase();
      s.update(initial);s.toggle(6000);s.toggle(6100);assertEquals(2,s.mode());
      s.consumed();s.update(false);assertEquals(2,s.mode());
      s.toggle(6200);assertEquals(0,s.mode());
      s.reset();assertEquals(0,s.mode());assertFalse(s.manual());
    }
  }
}
