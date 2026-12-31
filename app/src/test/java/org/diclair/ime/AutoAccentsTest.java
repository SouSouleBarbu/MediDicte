package org.diclair.ime;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class AutoAccentsTest {
  private final NextWords model=new NextWords();
  private void check(String left,String raw,String expect){
    assertEquals(left+raw,expect,AutoAccents.correct(left,raw,model));
  }
  @Test public void prepositions(){
    for(String left:new String[]{"Je suis ","je suis\u00a0","Tu es ","Nous sommes ","Je vais ","On est ","Suite ","Mal "})
      check(left,"a","à");
  }
  @Test public void auxiliary(){
    for(String left:new String[]{"Il ","Elle ","Le patient ","La patiente ","Il y ","On ","Qui ","Mon frère ","Le traitement ","Ceci ","Ça "})
      check(left,"a","a");
  }
  @Test public void addressAndBoundaries(){
    for(String left:new String[]{"","test@je.suis ","http://je.suis ","123 ","Je suis. ","Je suis\n","Je suis","Je suis-","L’"})
      check(left,"a","a");
  }
  @Test public void explicitCaseAndDiacritics(){
    for(String raw:new String[]{"A","ACFA","AINS","Amlor","à","À","â","avec","au","arrivé","allée","SUR","la","sur","du","des"})
      check("Je suis ",raw,raw);
  }
  @Test public void contextualWords(){
    check("Je suis ","deja","déjà");check("Je suis ","tres","très");
    check("Mal de ","tete","tête");check("Il a ","ete","été");
    check("J’ai ","ete","été");check("J'ai ","deja","déjà");check("C’est ","a","à");
    check("Tu es ","ou","où");check("Café ","ou","ou");check("Comme ","ca","ça");
    check("Je suis ","desole","désolé");check("Le patient ","presente","présente");
  }
  @Test public void prefixAndPersonal(){
    assertArrayEquals(new String[]{"à","a","avec"},Predictions.merge(new String[]{"à","a","avec"},new String[]{"à","arrivé"},"à",Collections.emptyList()));
    assertEquals("présente",Predictions.merge(new String[]{"prendre","projet","pour"},new String[]{"présente","pris"},"pr",Collections.emptyList())[0]);
    assertEquals("Présente",Predictions.merge(new String[]{"Projet"},new String[]{"présente"},"Pr",Collections.emptyList())[0]);
    assertEquals("PRÉSENTE",Predictions.merge(new String[]{"PROJET"},new String[]{"présente"},"PR",Collections.emptyList())[0]);
    assertEquals("PrLocal",Predictions.merge(new String[]{"PrLocal","prendre"},new String[]{"présente"},"Pr",Arrays.asList("PrLocal"))[0]);
  }
}
