package org.diclair.ime;

import java.io.StringReader;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Entirely synthetic names, traces, dictionary and engine responses. */
public class ContactGlideTest {
  private static final String[] ENGINE={"demain","feuille","traitement"};
  private static ContactGlide.Lexicon fixture() throws Exception {
    return new ContactGlide.Lexicon(new StringReader("maison\t100\nsanté\t50\nlola\t12\n"));
  }
  private static float[] path(String word){
    float[] points=new float[3*(1+9*(word.length()-1))];
    int used=0;
    for(int k=0;k<word.length();k++){
      int a=word.charAt(Math.max(0,k-1))-'a',b=word.charAt(k)-'a';
      for(int j=k==0?9:1;j<=9;j++){
        double progress=j/9.;
        int i=used++*3;
        points[i]=(float)Math.round(108*(SwipeMotion.X[a]*(1-progress)+SwipeMotion.X[b]*progress));
        points[i+1]=(float)Math.round(108*(SwipeMotion.Y[a]*(1-progress)+SwipeMotion.Y[b]*progress));
        points[i+2]=used*11;
      }
    }
    return points;
  }
  @Test public void exactNameAndNoMutation() throws Exception {
    List<String> names=Arrays.asList("Jérôme","Élodie","Brune");
    float[] coords=path("elodie"),copy=coords.clone();
    String[] result=ENGINE.clone();
    assertEquals("Élodie",ContactGlide.candidate(coords,names,result,fixture()));
    assertArrayEquals(ENGINE,result);
    assertArrayEquals(copy,coords,0);
    assertEquals(Arrays.asList("Jérôme","Élodie","Brune"),names);
    assertEquals("Anne-Laure",ContactGlide.candidate(path("anelaure"),Arrays.asList("Anne-Laure"),result,fixture()));
  }
  @Test public void approximateTouchAndUnevenTiming() throws Exception {
    float[] coords=path("jerome");
    for(int i=0;i<coords.length;i+=3){
      coords[i]+=8*Math.sin(i*.05);
      coords[i+1]+=19+6*Math.cos(i*.07);
      coords[i+2]=i*i;
    }
    assertEquals("Jérôme",ContactGlide.candidate(coords,Arrays.asList("Jérôme","Telma"),ENGINE,fixture()));
  }
  @Test public void rejectWrongKeysOrOrder() throws Exception {
    List<String> names=Arrays.asList("Élodie");
    for(String word:new String[]{"alodie","elodia","edolie","elxie","elide","este","elhorie","eje"}){
      assertEquals(word,"",ContactGlide.candidate(path(word),names,ENGINE,fixture()));
    }
  }
  @Test public void rejectVocabularyAndDuplicateSuggestions() throws Exception {
    assertEquals("",ContactGlide.candidate(path("lola"),Arrays.asList("Lola"),ENGINE,fixture()));
    assertEquals("",ContactGlide.candidate(path("sante"),Arrays.asList("Sante"),ENGINE,fixture()));
    assertEquals("",ContactGlide.candidate(path("elodie"),Arrays.asList("Élodie"),
        new String[]{"elodie","nord","mer"},fixture()));
    assertEquals("",ContactGlide.candidate(path("elodie"),Arrays.asList("Élodie"),
        new String[]{"demain","mer","ellodie"},fixture()));
    assertEquals("",ContactGlide.candidate(path("anelaure"),Arrays.asList("Anne-Laure","Anelaure"),ENGINE,fixture()));
  }
  @Test public void failClosedForIncompleteData() throws Exception {
    float[] valid=path("elodie"),invalid=valid.clone();
    invalid[3]=Float.NaN;
    List<String> names=Arrays.asList("Élodie");
    for(float[] trace:new float[][]{null,{},new float[8],new float[12],new float[12003],invalid})
      assertEquals("",ContactGlide.candidate(trace,names,ENGINE,fixture()));
    assertEquals("",ContactGlide.candidate(valid,names,new String[]{"un"},fixture()));
    assertEquals("",ContactGlide.candidate(valid,names,ENGINE,null));
    assertEquals("",ContactGlide.candidate(valid,names,ENGINE,new ContactGlide.Lexicon(new StringReader(""))));
    assertEquals("",ContactGlide.candidate(valid,Arrays.asList(null,"","Élodie123","Élo Die","Élodie@"),ENGINE,fixture()));
  }
}
