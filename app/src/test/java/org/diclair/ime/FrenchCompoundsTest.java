package org.diclair.ime;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FrenchCompoundsTest {
  @Test public void typedAndAccentPreferences(){
    for(String[] pair:new String[][]{
        {"labas","là-bas"},{"la-bas","là-bas"},{"La-bas","Là-bas"},{"LA-BAS","LÀ-BAS"},
        {"la‑bas","là‑bas"},{"la‐bas","là‐bas"},{"rendezvous","rendez-vous"},
        {"sous-cutanee","sous-cutanée"},{"bienetre","bien-être"},{"peutetre","peut-être"},
        {"qu’estce","qu’est-ce"},{"apresmidi","après-midi"},{"va-t-il","va-t-il"}})
      assertEquals(pair[0],pair[1],FrenchCompounds.correct(pair[0],true));
    assertEquals("la-bas",FrenchCompounds.correct("la-bas",false));
    assertEquals("rendez-vous",FrenchCompounds.correct("rendezvous",false));
  }
  @Test public void noRewritingAmbiguousOrUnrelated(){
    for(String s:new String[]{"plateforme","émail","email","parla","weekend","postopératoire",
        "test","bonjour","COVID-19","l-a-bas","labas.fr","mot_inconnu","cardiovasculaire",
        "sous cutané","-labas","labas-","la--bas","la—bas","labas@x"})
      assertEquals(s,s,FrenchCompounds.correct(s,true));
    assertTrue(Arrays.asList(FrenchCompounds.complete("parla",new String[]{"parla"})).contains("par-là"));
    assertEquals("émail",FrenchCompounds.complete("émail",new String[]{"émail"})[0]);
  }
  @Test public void completeWholePrefix(){
    String[] base={"base","bien","beaucoup"};
    assertEquals("là-bas",FrenchCompounds.complete("la-b",base)[0]);
    assertEquals("là-bas",FrenchCompounds.complete("la-",base)[0]);
    assertEquals("là-bas",FrenchCompounds.complete("labas",base)[0]);
    assertEquals("sous-cutané",FrenchCompounds.complete("sous-cut",base)[0]);
    assertSame(base,FrenchCompounds.complete("la",base));
    assertEquals("après-m",FrenchCompounds.tail("tout l’après-m"));
    assertEquals("qu'est-c",FrenchCompounds.tail("qu'est-c"));
    assertEquals("c’est-à-d",FrenchCompounds.tail("c’est-à-d"));
    assertEquals("chef-d'œ",FrenchCompounds.tail("le chef-d'œ"));
    assertEquals("là‑bas",FrenchCompounds.tail("Va là‑bas"));
  }
  private static SwipeModel.Pool ranks(String path,String top){
    String folded=SwipeMotion.fold(path);
    float[] points=new float[folded.length()*3];
    for(int i=0;i<folded.length();i++){
      int key=folded.charAt(i)-'a';
      points[i*3]=(float)(SwipeMotion.X[key]*108);
      points[i*3+1]=(float)(SwipeMotion.Y[key]*108);
      points[i*3+2]=i*90;
    }
    return FrenchCompounds.swipe(new SwipeModel.Pool(new String[]{top,"détour"},new double[]{5,4},false),points);
  }
  @Test public void consecutive(){
    assertEquals("là-bas",FrenchCompounds.pair("la","bas",true));
    assertEquals("Là-bas",FrenchCompounds.pair("Là","bas",true));
    assertEquals("",FrenchCompounds.pair("la","bas",false));
    assertEquals("",FrenchCompounds.pair("peut","être",true));
    assertEquals("",FrenchCompounds.pair("la","basse",true));
    assertEquals("",FrenchCompounds.pair("la","Bas",true));
  }
  @Test public void gliding(){
    assertEquals("là-bas",ranks("labas","manas").words[0]);
    assertTrue(Arrays.asList(ranks("contreindique","voiture").firstThree().words).contains("contre-indiquée"));
    for(String[] p:new String[][]{{"parla","par-là"},{"émail","e-mail"},{"plateforme","plate-forme"},
        {"cardiovasculaire","cardio-vasculaire"}}){
      SwipeModel.Pool pool=ranks(p[0],p[0]);
      assertEquals(p[0],pool.words[0]);
      assertEquals(p[1],pool.words[1]);
      for(int i=1;i<pool.words.length;i++)assertTrue(pool.scores[i]<=pool.scores[i-1]);
    }
  }
}
