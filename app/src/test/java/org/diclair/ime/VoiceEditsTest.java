package org.diclair.ime;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceEditsTest {
  private VoiceEdits.Result parse(String raw,Integer... answers){return VoiceEdits.parse(raw,Arrays.asList(answers));}
  private void draft(String expected,String said){
    VoiceEdits.Result r=parse(said);assertFalse(r.notice,r.pending);assertEquals(expected,r.text);
  }
  @Test public void simpleOnce(){
    draft("Rendez-vous mardi.","Rendez-vous lundi, je corrige, mardi.");
    draft("Rendez-vous mardi.","Rendez-vous lundi. Je corrige, mardi.");
    draft("Douleur au genou droit.","Douleur au genou gauche, remplace gauche par droit.");
    draft("Suivi dans deux mois.","Suivi dans une semaine. Remplace une semaine par deux mois.");
  }
  @Test public void sessionsAndCapitalization(){
    draft("Demain avant midi.","Lundi avant midi. Remplace lundi par demain.");
    draft("Rendez-vous jeudi matin.","Rendez-vous lundi matin. Remplace lundi par jeudi.");
    draft("Repos prévu !","Repos prévu ! Fièvre possible ? Supprime la dernière phrase.");
    draft("","Une phrase. Supprime la dernière phrase.");
    draft("","Clavier, termine la dictée.");
  }
  @Test public void undoAndLog(){
    String input="Un chat blanc, je corrige, noir. Remplace chat par chien. Annule le remplacement.";
    VoiceEdits.Result first=parse(input);
    assertEquals("Un chat noir.",first.text);
    assertEquals(3,first.applied);assertEquals(1,first.changes.size());
    assertEquals("blanc",first.changes.get(0).before);assertEquals("noir",first.changes.get(0).after);
    VoiceEdits.Result undone=parse(input+" Annule la correction.");
    assertEquals("Un chat blanc.",undone.text);assertTrue(undone.changes.isEmpty());
    assertTrue(parse("Annule la suppression.").pending);
    assertTrue(parse("Une phrase. Supprime la dernière phrase.").changes.get(0).before.isEmpty());
  }
  @Test public void undoAfterMoreWords(){
    draft("Elle arrive lundi. Merci.","Elle arrive lundi, je corrige mardi. Merci. Annule la correction.");
    draft("Elle arrive. Merci.","Elle arrive. Merci. Supprime la dernière phrase. Annule la suppression.");
  }
  @Test public void repeatedRequiresDecision(){
    String input="Un bras gauche et un pied gauche. Remplace gauche par droit.";
    VoiceEdits.Result pending=parse(input);
    assertTrue(pending.pending);assertEquals(2,pending.options.size());assertEquals(0,pending.applied);
    assertEquals("Un bras gauche et un pied gauche.",pending.text);
    assertEquals("Un bras droit et un pied gauche.",parse(input,1).text);
    assertEquals("Un bras gauche et un pied droit.",parse(input,2).text);
    draft("Un bras gauche et un pied droit.",input+" La deuxième occurrence.");
    draft("Un bras droit et un pied gauche.",input+" La première.");
    draft("Un bras gauche et un pied gauche.",input+" Ignore la commande.");
    assertTrue(parse(input,3).pending);
    assertEquals("Un bras gauche et un pied gauche. Suite.",parse(input+" Suite.",0).text);
    assertEquals(input,parse(input,-2).text);
  }
  @Test public void targetMissing(){
    assertTrue(parse("Pied gauche. Remplace droit par libre.").pending);
    assertTrue(parse("La maladie évolue. Remplace mal par bien.").pending);
    draft("Essai.","Essai. Remplace autre par test. Ignore la commande.");
  }
  @Test public void finishByVoice(){
    VoiceEdits.Result r=parse("Bonjour à tous. Clavier, termine la dictée.");
    assertTrue(r.finish);assertEquals("Bonjour à tous.",r.text);
    assertFalse(parse("Le clavier termine la dictée.").finish);
  }
  @Test public void keepOrdinarySpeech(){
    for(String line:new String[]{"Je corrige ma copie.","Il remplace le filtre par un neuf.",
        "On supprime la dernière phrase.","Je corrige lundi les copies.",
        "Le médecin remplace le traitement par un autre.","Merci de ne pas supprimer la dernière phrase.",
        "Elle a dit « supprime la dernière phrase ».","Le patient parle. Je corrige le compte rendu demain."}){
      VoiceEdits.Result r=parse(line);assertFalse(r.pending);assertEquals(line,r.text);assertEquals(0,r.applied);
    }
  }
  @Test public void decimalsAndDoctor(){
    draft("Rapport terminé.","Rapport terminé. Le Dr. Martin est ici. Supprime la dernière phrase.");
    draft("Rapport terminé.","Rapport terminé. Valeur 3.5. Supprime la dernière phrase.");
    assertTrue(parse("Valeur 3,5. Remplace 3 par 2.").pending);
    assertTrue(parse("3,5 mg. Remplace 3 par 2.").pending);
    assertTrue(parse("Valeur 3,5, remplace 5 par 2.").pending);
    draft("Valeur 3,2.","Valeur 3,5. Remplace 3,5 par 3,2.");
  }
  @Test public void choicesPreservePunctuation(){
    String phrase="Main droite et jambe droite, remplace droite par gauche.";
    assertEquals("Main droite et jambe droite.",parse(phrase).text);
    assertEquals("Main droite et jambe droite.",parse(phrase,0).text);
    assertEquals("Main droite et jambe gauche.",parse(phrase,2).text);
    assertTrue(parse("Main droite. Remplace pied par bras. La dernière.").pending);
    draft("Du café chaud.","Du café froid je corrige chaud.");
    draft("Le billet vert.","Le billet rouge je corrige vert.");
  }
}
