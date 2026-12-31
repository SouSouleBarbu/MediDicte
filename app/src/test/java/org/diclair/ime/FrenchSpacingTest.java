package org.diclair.ime;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class FrenchSpacingTest {
  private static String type(String raw){
    String text="";
    for(int i=0;i<raw.length();){
      int next=i+Character.charCount(raw.codePointAt(i));
      FrenchSpacing.Change c=FrenchSpacing.plan(text,raw.substring(i,next));
      for(int k=0;k<c.remove;k++)assertTrue(FrenchSpacing.pad(text.charAt(text.length()-1-k)));
      text=text.substring(0,text.length()-c.remove)+c.insert;
      i=next;
    }
    return text;
  }
  @Test public void examples(){
    assertEquals("Bonjour\u202f!",type("Bonjour!"));
    assertEquals("Ça va\u202f?",type("Ça va?"));
    assertEquals("Diagnostic\u00a0:",type("Diagnostic:"));
    assertEquals("Oui, merci",type("Oui ,merci"));
    assertEquals("«\u00a0Bonjour\u00a0»",type("«Bonjour»"));
  }
  @Test public void signsAndGroups(){
    assertEquals("Oui\u202f; non\u202f?!",type("Oui;non?!"));
    assertEquals("Attends… encore",type("Attends…encore"));
    assertEquals("Ça va\u202f? Oui\u202f!",type("Ça va?Oui!"));
    assertEquals("Oui, merci.",type("Oui  ,merci  ."));
    assertEquals("Il dit\u00a0: «\u00a0Bonjour\u202f!\u00a0»",type("Il dit:«Bonjour!»"));
  }
  @Test public void existingSpaces(){
    String formatted="Oui, merci\u202f! «\u00a0Ça va\u202f?\u00a0»";
    assertEquals(formatted,type(formatted));
    assertEquals("Oui, merci",type("Oui, merci"));
    assertEquals("Non, merci",type("Non\u202f,merci"));
    assertEquals("«\u00a0Bonjour\u00a0»",type("« Bonjour »"));
  }
  @Test public void lineBreakAndIndentation(){
    for(String s:new String[]{"  .","\n  !","bonjour\n:","  ?","Bonjour\t,","Bonjour\r\n   ."})
      assertEquals(s,type(s));
  }
  @Test public void dosageTimeAndNumbers(){
    for(String s:new String[]{"2,5 mg", "1.25 mg/mL", "14:30", "1:1000","1,5 mL/h",
        "0,9 %", "08:05:12", "125/85 mmHg", "20.12.2026","32.5°C","120 UI/kg/j"})
      assertEquals(s,type(s));
    assertEquals("Dose\u00a0: 2,5 mg",type("Dose:2,5 mg"));
  }
  @Test public void addressesAndAbbreviations(){
    for(String s:new String[]{"https://exemple.fr/a?x=3&y=4", "http://localhost:3000/api?v=1",
        "www.exemple.fr?test=1", "contact@exemple.fr", "prenom.nom@example.fr",
        "mailto:nom@exemple.fr", "tel:0123456789", "exemple.fr","p. ex.","i.v."})
      assertEquals(s,type(s));
  }
  @Test public void noTrailingSpace(){
    assertEquals("Merci.",type("Merci."));
    assertEquals("Oui,",type("Oui,"));
    assertEquals("«",type("«"));
    assertEquals("Bien. Merci",type("Bien.Merci"));
    assertEquals("  ",type("  "));
    assertEquals("Mot  ",type("Mot  "));
  }
  @Test public void swipeSpacing(){
    assertEquals("\u00a0",FrenchSpacing.glidePrefix("«",true));
    assertEquals("",FrenchSpacing.glidePrefix("«",false));
    for(String s:new String[]{"test ","«\u00a0","bonjour\u202f","oui\n","(","donne-moi l’"})
      assertEquals("",FrenchSpacing.glidePrefix(s,true));
    assertEquals(" ",FrenchSpacing.glidePrefix("test\u202f?",true));
  }
  @Test public void sentenceIndicators(){
    assertTrue(FrenchSpacing.endsSentence("Bonne journée\u202f!"));
    assertTrue(FrenchSpacing.endsSentence("Ça va\u202f?"));
    assertFalse(FrenchSpacing.endsSentence("https://exemple.fr?"));
    assertFalse(FrenchSpacing.endsSentence("2,"));
  }
  @Test public void punctuationDoesNotRelabelGesture(){
    List<String> statuses=new ArrayList<>();
    CorrectionBook b=new CorrectionBook((id,v,before,after,status)->statuses.add(status));
    b.gesture("1",0,"oui");b.edit(3,3," ","manual");b.edit(3,4,",","manual");
    b.edit(4,4," m","manual");b.finish();
    assertEquals(Collections.singletonList("no_correction_observed"),statuses);
  }
  @Test public void alternativeInsideQuotes(){
    List<String> statuses=new ArrayList<>();
    CorrectionBook b=new CorrectionBook((id,v,before,after,status)->statuses.add(status+" "+after));
    b.gesture("1",2,"tox");b.edit(1,5,"\u00a0toux","suggestion");b.finish();
    assertEquals(Collections.singletonList("suggestion toux"),statuses);
  }
}
