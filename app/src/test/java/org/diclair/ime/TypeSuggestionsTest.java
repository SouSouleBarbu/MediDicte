package org.diclair.ime;

import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;

public class TypeSuggestionsTest {
  private static TypeSuggestions.Index index;
  @BeforeClass public static void load()throws Exception{
    try(InputStream lex=new FileInputStream("src/main/assets/glide/lex.tsv");
        InputStream grams=new FileInputStream("src/main/assets/glide/grams.bin")){
      index=new TypeSuggestions.Index(lex,grams);
    }
  }
  private static String[] picks(String left,String prefix,String...personal){
    return TypeSuggestions.complete(index,left,prefix,Arrays.asList(personal));
  }
  @Test public void auxiliaryVerb(){
    for(String left:new String[]{"il ","Elle ","on ","il y ","Il en ","Le patient ","La patiente ","ça ","elle n’","on l'"}){
      String[] words=picks(left,"a","ACFA","AINS");
      assertArrayEquals(left,new String[]{"a","à","ACFA"},words);
    }
  }
  @Test public void preposition(){
    for(String left:new String[]{"mal ","Je vais ","rendez-vous ","traitement ","","Il. ","On !\n","Suite "}){
      String[] words=picks(left,"a");
      assertArrayEquals(left,new String[]{"à","a"},Arrays.copyOf(words,2));
    }
  }
  @Test public void explicitCaseAndAccent(){
    assertEquals("À",picks("","A")[0]);
    assertEquals("à",picks("Il ","à")[0]);
    assertEquals("à",picks("Il ","a\u0300")[0]);
    assertEquals("Bonjour",picks("","Bonj")[0]);
    assertEquals("BONJOUR",picks("","BONJ")[0]);
  }
  @Test public void frenchSpelling(){
    assertEquals("médecin",picks("","medec")[0]);
    assertEquals("tête",picks("mal à la ","tete")[0]);
    assertEquals("cœur",picks("","coeu")[0]);
    assertEquals("cœur",picks("","cœu")[0]);
    assertEquals("n’a",picks("il ","n’a")[0]);
    assertTrue(Arrays.asList(picks("","parac")).contains("paracétamol"));
    assertEquals("metformine",picks("","metfo")[0]);
  }
  @Test public void contextualRanking(){
    assertEquals("patients",picks("","pati")[0]);
    assertEquals("patient",picks("Le ","pati")[0]);
    assertEquals("patiente",picks("La ","pati")[0]);
    assertEquals("patients",picks("La. ","pati")[0]);
  }
  @Test public void personalSpellingAndNoMemory(){
    assertEquals("ACFA",picks("","ac","ACFA")[0]);
    assertEquals("mL",picks("","ML","mL")[0]);
    assertArrayEquals(new String[]{"ACFA"},picks("","acfa","ACFA","acfa"));
    assertEquals("acfa",picks("","acfa")[0]);
    assertEquals("Œdème",picks("","oed","Œdème")[0]);
  }
  @Test public void noEmptyQueriesAndNoUnknownInsertions(){
    assertEquals(0,picks("",null).length);
    assertEquals(0,picks("","").length);
    assertEquals(0,picks("","xyzxyz").length);
    assertEquals(0,picks("","abc#").length);
    assertEquals(0,picks("","a".repeat(65)).length);
    assertEquals(3,picks("","p").length);
  }
}
