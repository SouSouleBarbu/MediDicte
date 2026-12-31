package org.diclair.ime;

import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;

public class TypoCorrectorTest {
  private static TypoCorrector spelling;
  @BeforeClass public static void load()throws Exception{
    String base="src/main/assets/glide/";
    try(InputStream words=new FileInputStream(base+"lex.tsv");
        InputStream clinical=new FileInputStream(base+"clinical.txt");
        InputStream drugs=new FileInputStream(base+"substances.txt")){
      spelling=new TypoCorrector(words,clinical,drugs);
    }
  }
  @Test public void examples(){
    assertEquals("bonjour",spelling.correct("","bonjoru"));
    assertEquals("Bonjour",spelling.correct("","Bonjoru"));
    assertEquals("médecin",spelling.correct("Le ","medecni"));
    assertEquals("Médecin",spelling.correct("","Medecni"));
    assertEquals("bonjour",spelling.correct("","bonjoru",false));
  }
  @Test public void fourKinds(){
    for(String w:new String[]{"bonjoru","bonjouur","bonjpur","bonjou"}){
      assertEquals(w,"bonjour",spelling.correct("",w));
    }
  }
  @Test public void alreadyValid(){
    for(String w:new String[]{"médecin","patient","maladie","bonjour","merci","latin","heure","matin","deja","a","à","ou","où","cours","suis","était","acfa","ains","voiture","bonne"})
      assertEquals(w,w,spelling.correct("Le ",w));
  }
  @Test public void guards(){
    for(String w:new String[]{"","bon","J","BONJORU","aCfa","BonjoRu","a-bonjoru","bonjoru.fr","l’adresse","mmHg","12mg","mL","2500","😊","b".repeat(200)})
      assertEquals(w,w,spelling.correct("",w));
    assertEquals("Bonjoru",spelling.correct("Monsieur ","Bonjoru"));
    for(String left:new String[]{"https://","nom@","mail.","123","mot/","Médicament ","traitement par ","dosage 25 mg ","Mme "})
      assertEquals(left,"bonjoru",spelling.correct(left,"bonjoru"));
  }
  @Test public void unrelatedValidWordsAreNotForced(){
    for(String w:new String[]{"voture","souvenr","vertie","digestie","courss"})
      assertEquals(w,w,spelling.correct("",w));
  }
  @Test public void noSpuriousAccentsOrShortSubstitutions(){
    for(String[] pair:new String[][]{{"anîé","aîné"},{"aîîné","aîné"},{"berf","nerf"},
      {"rrein","rein"},{"difufse","diffuse"},{"difuse","diffuse"},{"diiffuse","diffuse"}}){
      String actual=spelling.correct("",pair[0]);
      assertTrue(pair[0]+" → "+actual,actual.equals(pair[0])||actual.equals(pair[1]));
    }
  }
  @Test public void ambiguousFourLetters(){
    assertEquals("oite",spelling.correct("","oite"));
    assertEquals("oite",spelling.correct("Une ","oite"));
  }
  @Test public void protectSubstancesAndBrands(){
    for(String w:new String[]{"amoxicillien","paracétmaol","metformien","doliaprane","doliparne","Eliquis","xanxa","kardegci","ozempci","smecat","ibuprofene","taho","aspirnie"}){
      assertEquals(w,w,spelling.correct("Le ",w));
      assertEquals(w,w,spelling.correct("",w));
    }
  }
  @Test public void allListedSubstancesAndReversals()throws Exception{
    try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream("src/main/assets/glide/substances.txt"),"UTF-8"))){
      for(String s;(s=r.readLine())!=null;){
        assertEquals(s,s,spelling.correct("",s));
        if(s.length()<5)continue;
        int n=s.length()/2;
        String typo=s.substring(0,n-1)+s.charAt(n)+s.charAt(n-1)+s.substring(n+1);
        assertEquals(s,typo,spelling.correct("",typo));
      }
    }
  }
  @Test public void collisionDoesNotMaskValidForms()throws Exception{
    // Stronger frequency wins only for a misspelling, never a valid alternate spelling.
    for(String w:new String[]{"presente","présente","présenté","medecin","médecin"})
      assertEquals(w,w,spelling.correct("Le patient ",w));
  }
}
