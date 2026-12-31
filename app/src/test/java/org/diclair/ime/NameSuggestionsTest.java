package org.diclair.ime;

import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;

/** Invented contacts only. */
public class NameSuggestionsTest {
  private static final List<String> CONTACTS=List.of("Éléane","Éléane Brivon","Brivon","McKenzy",
      "Anne-Éléane","D’Yzane","Testière","Rose","Forte","Zoë","Histoire","Dumorel");
  private static final Set<String> GIVEN=Set.of("Éléane","Anne-Éléane","Rose","Zoë");
  @BeforeClass public static void load()throws Exception{
    try(InputStream s=new FileInputStream("src/main/assets/glide/lex.tsv")){
      NameSuggestions.loadLexicon(s);
    }
  }
  @After public void clear(){NameSuggestions.clear();}
  private String cap(String left,String word){return NameSuggestions.capitalized(word,left,CONTACTS,GIVEN);}
  private String[] choices(String left,String prefix,String...base){
    return NameSuggestions.merge(base,left,prefix,CONTACTS,GIVEN);
  }
  @Test public void neverRewritesLettersOrAddsAccents(){
    assertEquals("Eleane",cap("Bonjour ","eleane"));
    assertEquals("Éléane",cap("","éléane"));
    assertEquals("McKenzy",cap("","mckenzy"));
    assertEquals("Anne-Eleane",cap("","anne-eleane"));
    assertEquals("D'Yzane",cap("","d'yzane"));
    assertEquals("ACFA",cap("Dr ","ACFA"));
  }
  @Test public void frenchNamesEvenWithoutContacts(){
    for(String name:List.of("Marie","Dupont","Durand","Sophie","Émilie","Lucas","Martin")){
      assertEquals(name,NameSuggestions.capitalized(name.toLowerCase(Locale.FRENCH),"",null,null));
      assertTrue(NameSuggestions.isName(name,null,null));
    }
  }
  @Test public void commonHomographsStayLowercase(){
    for(String word:List.of("rose","pierre","blanc","marine","petit","claire","histoire")){
      assertEquals(word,cap("la ",word));
      assertTrue(NameSuggestions.isName(word,CONTACTS,GIVEN));
    }
    assertEquals("Rose",cap("Bonjour ","rose"));
    assertEquals("Petit",cap("Dr. ","petit"));
    assertEquals("marie",cap("Je me ","marie"));
    assertEquals("rose",cap("Bonjour. ","rose"));
  }
  @Test public void titleOrFirstNameBeforeAnUnlistedSurname(){
    assertEquals("Xyzic",cap("Dr ","xyzic"));
    assertEquals("Xyzic",cap("Mme. ","xyzic"));
    assertEquals("Xyzic",cap("Je vois Éléane ","xyzic"));
    assertEquals("Xyzic",cap("Je vois sophie ","xyzic"));
    assertEquals("xyzic",cap("une rose ","xyzic"));
    assertEquals("xyzic-",cap("Dr ","xyzic-"));
    assertEquals("xyzic",cap("Je vois ","xyzic"));
    assertEquals("xyzic",cap("Marie. ","xyzic"));
    for(String word:List.of("a","à","ou","parle","va","dort","travaille","est","aime"))
      assertEquals(word,cap("Marie ",word));
  }
  @Test public void alternativesAndPrefixSpelling(){
    assertArrayEquals(new String[]{"a","à","avec"},choices("il ","a","a","à","avec"));
    String[] p=choices("Bonjour ","A","À","A","Avec");
    assertEquals("À",p[0]);assertEquals("A",p[1]);assertEquals(3,p.length);
    assertArrayEquals(new String[]{"Éléane","élément","élevé"},
        choices("Bonjour ","Ele","élément","élevé","électricité"));
    assertEquals("Brivon",choices("Éléane ","bri","brille","brise")[0]);
    assertEquals("Anne-Éléane",choices("Bonjour ","anne-é","anne-étude")[0]);
    assertEquals("Éléane",choices("Anne-","ele","élément")[0]);
    assertEquals("D’Yzane",choices("Dr ","d'yz","d'y")[0]);
    assertEquals("rose",choices("Une ","rose","rose","roses")[0]);
  }
  @Test public void homonymIsAnOptionNotACorrection(){
    String[] choices=choices("Avec ","rose","rose","roses","rosée");
    assertEquals("rose",choices[0]);
    assertEquals("Rose",choices[2]);
    assertEquals("rose",cap("Avec ","rose"));
    assertArrayEquals(new String[]{"rose","roses","rosée"},choices("Une ","rose","rose","roses","rosée"));
  }
  @Test public void contactChangesAndPrivacy(){
    NameSuggestions.prepare(CONTACTS,GIVEN);
    assertTrue(NameSuggestions.isName("eleane",CONTACTS,GIVEN));
    assertTrue(NameSuggestions.isName("d'yzane",CONTACTS,GIVEN));
    assertFalse(NameSuggestions.isName("eleane",List.of("Autrin"),Set.of()));
    NameSuggestions.clear();
    assertFalse(NameSuggestions.isName("eleane",List.of(),Set.of()));
    assertFalse(NameSuggestions.isName("soigner",List.of(),Set.of()));
  }
  @Test public void repeatedChecksDoNotRescanLargeSnapshots(){
    final int[] gets={0};
    List<String> source=new AbstractList<>(){
      public String get(int i){gets[0]++;return "NomFictif"+i;}
      public int size(){return 5000;}
    };
    Set<String> empty=Set.of();
    NameSuggestions.prepare(source,empty);
    int warmed=gets[0];
    for(int i=0;i<100;i++){
      assertTrue(NameSuggestions.isName("NomFictif4271",source,empty));
      assertFalse(NameSuggestions.isName("scanner",source,empty));
    }
    assertEquals(warmed,gets[0]);
  }
}
