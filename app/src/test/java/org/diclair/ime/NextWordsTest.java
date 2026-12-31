package org.diclair.ime;

import static org.junit.Assert.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class NextWordsTest {
  private final NextWords model=new NextWords();
  private static void first(NextWords m,String left,String... words){
    assertArrayEquals(left,words,m.predict(left));
  }
  @Test public void conversation(){
    first(model,"Je suis ","en","à","désolé");
    first(model,"Merci","beaucoup","pour","de");
    first(model,"Le patient ","présente","est","a");
    first(model,"Traitement ","par","de","antibiotique");
    first(model,"la patiente ","présente","est","a");
    assertEquals("a",model.predict("Il ")[0]);
    assertEquals("a",model.predict("Elle ")[0]);
    assertEquals("où",model.predict("Tu es")[0]);
    assertEquals("été",model.predict("Il a")[0]);
    assertEquals("même",model.predict("le")[0]);
    assertEquals("plaît",model.predict("s’il te")[0]);
  }
  @Test public void accentsAndPrefix(){
    assertEquals("à",model.predict("Je suis ","a",null)[0]);
    assertEquals("a",model.predict("Il ","a",null)[0]);
    assertEquals("à",model.predict("Je suis ","A",null)[0]);
    assertEquals("présente",model.predict("le patient ","pre",null)[0]);
    assertEquals("où",model.predict("tu es ","ou",null)[0]);
    assertEquals("été",model.predict("il a ","ete",null)[0]);
    assertEquals("désolé",model.predict("je suis ","de\u0301s",null)[0]);
    assertEquals("désolé",model.predict("je suis ","DES",null)[0]);
    assertEquals("déjà",model.predict("J’ai ","deja",null)[0]);
    assertEquals("l’heure",model.predict("tout à ","l'h",null)[0]);
    assertEquals(0,model.predict("je suis ","xyz",null).length);
  }
  @Test public void nonverbalAndUnsafe(){
    for(String left:new String[]{"", "123", "19:30 ", "a@b.fr ", "https://exemple.fr/path", "example.fr", "Il. ", "Il ! ", "je suis\n", "a1", "je suis\t\t? ", "75/25", "#merci", "www.abc.test "})
      assertEquals(left,0,model.predict(left,"",Arrays.asList("secret")).length);
    assertEquals(0,model.predict(null).length);
    assertEquals(0,model.predict("je suis ","a3",null).length);
    assertEquals(0,model.predict("je suis ","test@exemple",null).length);
  }
  @Test public void previousTwoWords(){
    assertEquals("je suis",NextWords.context("Bon,  je\u00a0suis\u202f"));
    assertEquals("je suis",NextWords.context("Je viens. « Je suis "));
    assertEquals("je suis",NextWords.context("déjà «Je suis "));
    assertEquals("l'examen",NextWords.context("L’EXAMEN "));
    assertEquals("à demain",NextWords.context("A\u0300 demain"));
    assertEquals("merci",NextWords.context("Je\nmerci "));
    assertEquals("merci",NextWords.context("moi@exemple.fr merci "));
    assertEquals("rendez-vous",NextWords.context("rendez-vous "));
  }
  @Test public void preferencesAreScopedAndDeduplicated(){
    List<String> favorites=Arrays.asList(null,"nom@exemple.fr","1234","deux mots","heureux","HEUREUX","à","l’heure");
    assertArrayEquals(new String[]{"heureux","à","l’heure"},model.predict("Je suis ","",favorites));
    assertEquals("désolé",model.predict("je suis ","des",favorites)[0]);
    first(model,"Je suis ","en","à","désolé");
  }
  @Test public void tableOrderAndFallback()throws Exception{
    String s="coeur\tfragile droit\nexamen physique\trassurant\nphysique\tnormal complet\néchographie\tréalisée\n";
    NextWords m=new NextWords(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));
    first(m,"coeur","fragile","droit");
    first(m,"examen physique ","rassurant","normal","complet");
    first(m,"l’échographie ","réalisée");
    assertEquals(0,m.predict("zxcvbn").length);
  }
  @Test(expected=IOException.class) public void rejectBrokenTable()throws Exception{
    new NextWords(new ByteArrayInputStream("sans tabulation".getBytes(StandardCharsets.UTF_8)));
  }
  @Test public void actualModel()throws Exception{
    File f=new File("src/main/assets/glide/next.tsv");
    if(!f.isFile())f=new File("app/src/main/assets/glide/next.tsv");
    try(InputStream in=new FileInputStream(f)){
      NextWords m=new NextWords(in);
      first(m,"Je suis ","en","à","désolé");
      first(m,"Merci","beaucoup","pour","de");
      first(m,"Le patient ","présente","est","a");
      first(m,"Traitement ","par","de","antibiotique");
      assertEquals("à",m.predict("Je suis ","a",null)[0]);
      assertEquals("a",m.predict("Il ","a",null)[0]);
      assertTrue(m.predict("échographie").length>0);
      assertEquals("clinique",m.predict("examen ")[0]);
    }
  }
}
