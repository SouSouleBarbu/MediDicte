package org.diclair.ime;

import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;

public class RetapCandidatesTest {
  private static TypoCorrector lex;

  @BeforeClass public static void load()throws Exception{
    String base="src/main/assets/glide/";
    try(InputStream words=new FileInputStream(base+"lex.tsv");
        InputStream clinical=new FileInputStream(base+"clinical.txt");
        InputStream drugs=new FileInputStream(base+"substances.txt")){
      lex=new TypoCorrector(words,clinical,drugs);
    }
  }

  private static String[] choices(String left,String raw,String right){
    String[] options=RetapCandidates.rank(lex,left,raw,right,null,"",WordRules.NONE,true,true);
    Set<String> seen=new HashSet<>();
    assertTrue(options.length<=3);
    for(String word:options){
      assertNotEquals(WordRules.key(raw),WordRules.key(word));
      assertTrue(seen.add(WordRules.key(word)));
    }
    return options;
  }
  private static void first(String left,String raw,String right,String expected){
    String[] values=choices(left,raw,right);
    assertTrue(raw+" → "+Arrays.toString(values),values.length>0&&expected.equals(values[0]));
  }

  @Test public void bilateralContext(){
    first("Le patient a une ","voie"," rauque.","voix");
    first("Administration par ","voix"," orale.","voie");
    first("Une ","tous"," sèche","toux");
    first("Je vais ","a"," Paris","à");
    first("Tu ","a"," le temps","as");
    first("Elle ","à"," terminé","a");
    first("Les ","patient"," arrivent.","patients");
  }
  @Test public void spellingAndCase(){
    first("Douleur ","thoracik",".","thoracique");
    first("","Bonjoru"," !","Bonjour");
    first("Le ","medecni"," arrive.","médecin");
    first("Le ","MEDECIN"," arrive.","MÉDECIN");
    first("Le ","me\u0301decni"," arrive.","médecin");
    first("Une ","fievre",".","fièvre");
    assertTrue(Arrays.asList(choices("Suspicion de ","phlébite",".")).contains("phlébites"));
  }
  @Test public void recallAndLearned(){
    String[] saved={"voie","vois","voies"};
    String[] ranked=RetapCandidates.rank(lex,"Une ","voie"," rauque",saved,"",WordRules.NONE,true,true);
    assertArrayEquals(new String[]{"voix","vois","voies"},ranked);
    ranked=RetapCandidates.rank(lex,"Une ","voie"," rauque",saved,"voies",WordRules.NONE,true,true);
    assertArrayEquals(new String[]{"voies","voix","vois"},ranked);
  }
  @Test public void soundAlikeCandidatesRequireDictionaryEvidence(){
    String[][] examples={{"éléfant","éléphant"},{"échografie","échographie"},
        {"morfologie","morphologie"},{"bato","bateau"},{"pikure","piqûre"}};
    for(String[] pair:examples)
      assertTrue(pair[0],Arrays.asList(choices("",pair[0],".")).contains(pair[1]));
    first("Le ","sain"," droit","sein");
    first("Une ","sale"," opératoire","salle");
  }
  @Test public void rulesAndExclusions(){
    Map<String,String> values=new HashMap<>();
    values.put("AQFA","ACFA");values.put("voix","");
    WordRules rules=new WordRules(values);
    String[] ranked=RetapCandidates.rank(lex,"","aqfa",".",null,"autre",rules,true,true);
    assertEquals("ACFA",ranked[0]);
    ranked=RetapCandidates.rank(lex,"Une ","voie"," rauque",new String[]{"voix","Voix","voies"},"voix",rules,true,true);
    assertFalse(Arrays.asList(ranked).contains("voix"));
    assertEquals("voies",ranked[0]);
  }
  @Test public void ignoresDisabledContext(){
    String[] before=RetapCandidates.rank(lex,"Je ","voie"," enrouée.",null,"",WordRules.NONE,false,false);
    String[] after=RetapCandidates.rank(lex,"Une ","voie"," veineuse.",null,"",WordRules.NONE,false,false);
    assertArrayEquals(before,after);
  }
  @Test public void noInvalidInputOrFuzzyMedication(){
    for(String word:new String[]{"","24mg","1","1234","!","bon jour","a@b.fr","x".repeat(90)})
      assertEquals(word,0,choices("",word,"").length);
    assertFalse(Arrays.asList(choices("","amoxicillien","")).contains("amoxicilline"));
  }
}
