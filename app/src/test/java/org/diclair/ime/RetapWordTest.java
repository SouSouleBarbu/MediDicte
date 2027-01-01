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
    assertEquals("rendu",RetapWord.at("compte-rendu",10).raw);
  }
  @Test public void noAddressOrMixedIdentifier(){
    for(String input:new String[]{"a@exemple.fr","foo-nom@exemple.fr","https://exemple.fr/path","a_b","abc123","@abc","12mg","www.exemple.fr","#ceci"}){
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
