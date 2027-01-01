package org.diclair.ime;

import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;

public final class PharmaCatalogTest {
  private static PharmaCatalog basic,full;
  private static File assets(String set,String name){
    File f=new File("src/"+set+"/assets/pharma/"+name);
    return f.exists()?f:new File("app/"+f);
  }
  @BeforeClass public static void load()throws Exception{
    basic=new PharmaCatalog();
    try(InputStream names=new FileInputStream(assets("main","terms.tsv"))){basic.readNames(names);}
    if(assets("privateMedical","private.tsv").exists()){
      full=new PharmaCatalog();
      try(InputStream names=new FileInputStream(assets("main","terms.tsv"))){full.readNames(names);}
      try(InputStream in=new FileInputStream(assets("privateMedical","private.tsv"))){full.readPrivate(in);}
      try(InputStream in=new FileInputStream(assets("privateMedical","rules.bin"))){full.rules=new PharmaRules(in);}
    }
  }
  @Test public void bdpm(){
    assertTrue(basic.baseView.size()>3500);
    for(String name:new String[]{"amoxicilline","paracetamol","DOLIPRANE","Eliquis","terbinafine","apixaban"})
      assertTrue(name,basic.drug(name));
    assertFalse(basic.drug("bonjour"));
    assertTrue(basic.privateView.isEmpty());
    assertTrue(basic.alternatives("dolyprane").contains("Doliprane"));
    assertTrue(basic.alternatives("amoxiciline").contains("amoxicilline"));
  }
  @Test public void signal(){
    String original="Le patient prend apicaban 5 mg.";
    PharmaLexicon.Review r=basic.review(original,List.of("Le patient prend apixaban 5 mg."),true,false);
    assertNotNull(r);assertEquals("apicaban",r.original);
    assertEquals("apicaban",original.substring(r.start,r.end));assertTrue(r.drug);
    assertEquals("apixaban",r.options.get(0));
    assertNull(basic.review(original,List.of("Le patient prend apixaban 10 mg."),true,false));
    assertNull(basic.review(original,List.of("Le patient ne prend pas apixaban 5 mg."),true,false));
    assertNull(basic.review(original,List.of("Le patient prend apixaban 5 mg."),false,true));
  }
  @Test public void optional(){
    if(full==null)return;
    assertEquals(77173,full.privateView.size());
    assertTrue(full.privateView.containsKey("apixaban"));
    assertTrue(full.alternatives("torvastatine").containsAll(List.of("atorvastatine","pravastatine")));
    assertTrue(full.alternatives("apicaban").contains("apixaban"));
    String original="Le patient prend torvastatine 20 mg.";
    PharmaLexicon.Review r=full.review(original,List.of(),true,true);
    assertNotNull(r);assertEquals("torvastatine",r.original);assertTrue(r.drug);
    assertEquals("atorvastatine",r.options.get(0));
    assertTrue(r.options.contains("pravastatine"));
    r=full.review(original,List.of("Le patient prend pravastatine 20 mg."),true,true);
    assertEquals("pravastatine",r.options.get(0));
    assertNull(full.review(original,List.of(),false,false));
  }
  @Test public void controls(){
    for(PharmaCatalog data:new PharmaCatalog[]{basic,full}){
      if(data==null)continue;
      for(String s:new String[]{"Patient sans fièvre.","Bonjour, merci pour le compte rendu.",
          "Douleur à gauche, pardon à droite.","La patiente a 65 ans.","Le patient prend du paracétamol.",
          "Le patient prend de l’amoxicilline.","Le patient ne prend pas de traitement.",
          "Le test est négatif.","Le patient prend Doliprane 500 mg.","Madame Dolyprane prend le train.",
          "J’irai chez Dolyprane demain.","Le patient consulte. Je garde dolyprane.",
          "Contact dolyprane@example.com ou https://dolyprane.fr"}){
        PharmaLexicon.Review r=data.review(s,List.of(),true,true);
        assertNull(s+(r==null?"":" "+r.original+" "+r.options),r);
      }
      for(String w:new String[]{"patient","patiente","20 mg","gauche","matin","non","aujourd’hui","pas","positif","10g"})
        assertTrue(w,data.alternatives(w).isEmpty());
    }
  }
  @Test public void spelling(){
    String phrase="Traitement par Dolyprane puis amoxiciline.";
    PharmaLexicon.Review choice=basic.review(phrase,List.of(),true,false);
    assertEquals("Dolyprane",choice.original);
    assertTrue(choice.options.contains("Doliprane"));
    assertNull(basic.review(phrase,List.of(),false,true));
    assertEquals("d olivier",PharmaCatalog.key("d’Olivier"));
  }
}
