package org.diclair.ime;

import static org.junit.Assert.*;
import org.junit.Test;
import java.io.*;
import java.util.*;

public class PersonalRankerTest {
  final PersonalRanker m=new PersonalRanker();
  final String[] base={"pulls","pouls","poule"};
  final float[] p={920,131,0,841,137,19,800,189,29,235,219,94};
  @Test public void promotedWithoutChangingTheChoices(){
    assertSame(base,m.rank(p,base,0));
    assertTrue(m.learn(p,base,"Pouls",0));
    assertArrayEquals(new String[]{"pouls","pulls","poule"},m.rank(p,base,0));
    assertEquals("pulls",base[0]);
  }
  @Test public void trivialAndUnobservedAreIgnored(){
    for(String w:new String[]{"","pulls","autre","p@uls","123",null})assertFalse(m.learn(p,base,w,0));
    assertFalse(m.learn(p,new String[]{"a","b","c","pouls"},"pouls",0));
    assertEquals(0,m.size());
  }
  @Test public void malformed(){
    for(float[] trace:new float[][]{null,{}, {0,0,0,0,0,0},{Float.NaN,22,0,80,56,30},{0,1,2,3,4,5,6}}){
      assertFalse(m.learn(trace,base,"pouls",0));assertSame(base,m.rank(trace,base,0));
    }
  }
  @Test public void contextAndShapeAreRequired(){
    m.learn(p,base,"pouls",1);
    assertSame(base,m.rank(p,base,0));assertSame(base,m.rank(p,base,2));
    float[] other=p.clone();other[0]-=122;
    assertSame(base,m.rank(other,base,1));
    float[] tiny=p.clone();tiny[0]+=9;tiny[2]+=100;
    assertEquals("pouls",m.rank(tiny,base,1)[0]);
  }
  @Test public void secondSignalForDifferentRival(){
    String[] alt={"plus","pouls","poule"};
    m.learn(p,base,"pouls",0);
    assertSame(alt,m.rank(p,alt,0));
    m.learn(p,base,"pouls",0);
    assertEquals("pouls",m.rank(p,alt,0)[0]);
  }
  @Test public void choiceCanBeReversed(){
    m.learn(p,base,"pouls",0);
    assertTrue(m.learn(p,m.rank(p,base,0),"pulls",0));
    assertSame(base,m.rank(p,base,0));
  }
  @Test public void thirdAndCase(){
    m.learn(p,base,"poule",0);
    assertArrayEquals(new String[]{"POULE","PULLS","POULS"},m.rank(p,new String[]{"PULLS","POULS","POULE"},0));
  }
  @Test public void storageAndBound()throws Exception{
    for(int i=0;i<530;i++)m.learn(p,base,"pouls",0);
    assertEquals(512,m.size());
    assertArrayEquals(m.rank(p,base,0),PersonalRanker.decode(m.encode()).rank(p,base,0));
  }
  @Test public void forgetBothSidesOfCorrectionsOnly()throws Exception{
    assertTrue(m.learn(p,new String[]{"acfa","aqfa"},"AQFA",0));
    assertTrue(m.learn(p,new String[]{"aqfa","acfa"},"ACFA",2));
    assertTrue(m.learn(p,base,"pouls",1));
    assertEquals(2,m.forgetWord("AqFa"));
    assertEquals(0,m.forgetWord("AQFA"));
    assertEquals(1,m.size());
    PersonalRanker restored=PersonalRanker.decode(m.encode());
    assertEquals("pouls",restored.rank(p,base,1)[0]);
    assertEquals("acfa",restored.rank(p,new String[]{"acfa","aqfa"},0)[0]);
    assertEquals("aqfa",restored.rank(p,new String[]{"aqfa","acfa"},2)[0]);
  }
  @Test public void forgetMatchesCanonicalAccentsAndApostrophes(){
    assertTrue(m.learn(p,new String[]{"cage","café"},"café",0));
    assertTrue(m.learn(p,new String[]{"cage","cafe"},"cafe",1));
    assertTrue(m.learn(p,new String[]{"cage","l’été"},"l’été",2));
    assertEquals(1,m.forgetWord("CAFE\u0301"));
    assertEquals(1,m.forgetWord("L'ÉTÉ"));
    assertEquals(1,m.size());
    assertEquals(0,m.forgetWord(null));
    assertEquals(1,m.forgetWord("cafe"));
  }
  @Test(expected=IOException.class) public void rejectCorruptModel()throws Exception{
    PersonalRanker.decode(new byte[]{0,0,0,0,4});
  }
}
