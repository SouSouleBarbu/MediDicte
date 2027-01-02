package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;

public class RetapWordTest {
  @Test public void singleLetterAndEdges(){
    for(int p:new int[]{8,9}){
      RetapWord w=RetapWord.at("Je vais a Paris.",p);
      assertEquals("a",w.raw);assertEquals("Je vais ",w.left);assertEquals(" Paris.",w.right);
    }
    assertNull(RetapWord.at("une  suite",4));
  }
  @Test public void punctuationAndEmoji(){
    String input="👋\n« l’œde\u0300me\u202f! »";
    RetapWord w=RetapWord.at(input,input.indexOf("de"));
    assertEquals("œde\u0300me",w.raw);assertEquals("👋\n« l’",w.left);assertEquals("\u202f! »",w.right);
    assertNull(RetapWord.at(input,1));
    assertNull(RetapWord.at(input,input.indexOf("l’")));
  }
  private static void span(String left,String raw,String right){
    String text=left+raw+right;
    for(int p=left.length();p<=left.length()+raw.length();p++){
      RetapWord word=RetapWord.at(text,p);
      assertNotNull(text+" "+p,word);
      assertEquals(raw,word.raw);assertEquals(left,word.left);assertEquals(right,word.right);
      assertEquals(left.length(),word.start);assertEquals(left.length()+raw.length(),word.end);
      assertEquals(p,word.cursor);
    }
  }
  @Test public void wholeCompoundFromEitherSide(){
    span("Voici le ","compte-rendu",".");
    span("👋 Va ","la-bas"," !");
    span("« ","la\u0300\u2011bas"," »");
    span("Un ","arc-en-ciel",", puis…");
    span("Pour l'","après-midi",".");
    span("Pour l’","après\u2010midi",".");
    assertNull(RetapWord.at("l'après-midi",1));
    assertNull(RetapWord.at("a".repeat(30)+"-"+"b".repeat(30),30));
  }
  @Test public void completeCompoundSpellingOnly(){
    for(String[] pair:new String[][]{{"la-bas","là-bas"},{"labas","là-bas"},
        {"la\u2011bas","là\u2011bas"},{"La-bas","Là-bas"},{"apres-midi","après-midi"}}){
      String[] words=RetapCandidates.rank(null,"",pair[0],"",null,"",WordRules.NONE,false,false);
      assertTrue(pair[0],words.length>0);
      assertEquals(pair[0],pair[1],words[0]);
    }
    String[] words=RetapCandidates.rank(null,"","peut","",null,"",WordRules.NONE,false,false);
    assertFalse(java.util.Arrays.asList(words).contains("peut-être"));
    WordRules rules=new WordRules(java.util.Collections.singletonMap("là-bas",""));
    assertEquals(0,RetapCandidates.rank(null,"","la-bas","",null,"",rules,false,false).length);
  }
  @Test public void noAddressOrMixedIdentifier(){
    for(String input:new String[]{"a@exemple.fr","foo-nom@exemple.fr","https://exemple.fr/path","a_b","abc123","@abc","12mg","www.exemple.fr","#ceci",
        "https://exemple.fr/la-bas","www.la-bas.fr","#la-bas","le_code-test","COVID-19","42-abc","abc-xyz12","a--b"}){
      for(int p=0;p<=input.length();p++)assertNull(input+" "+p,RetapWord.at(input,p));
    }
  }
  @Test public void rejectsStaleResult(){
    RetapWord w=RetapWord.at("Une voie rauque.",5);
    assertTrue(w.same(RetapWord.at("Une voie rauque.",5)));
    assertFalse(w.same(RetapWord.at("Une voie rapide.",5)));
    assertFalse(w.same(RetapWord.at("Une voix rauque.",5)));
    assertFalse(w.same(RetapWord.at("Une voie rauque.",7)));
  }
}
