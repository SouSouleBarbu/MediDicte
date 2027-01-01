package org.diclair.ime;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class NaturalRevisionTest {
  private static VoiceEdits.Result parse(String raw,Integer... answers){
    return VoiceEdits.parse(raw,Arrays.asList(answers),true);
  }
  private static void choice(String raw,String corrected,String original){
    VoiceEdits.Result r=parse(raw);
    assertTrue(raw,r.pending&&r.naturalPending&&!r.finish);
    assertEquals(1,r.options.size());assertEquals(0,r.applied);assertTrue(r.changes.isEmpty());
    assertEquals(corrected,parse(raw,1).text);assertEquals(original,parse(raw,0).text);
    assertEquals(raw,parse(raw,-2).text);assertTrue(parse(raw,2).pending);
    assertEquals(original,parse(raw+" Annule la correction.",1).text);
    assertTrue(parse(raw+" Annule la correction.",1).changes.isEmpty());
  }
  private static void unchanged(String raw){
    VoiceEdits.Result r=parse(raw);
    assertFalse(raw,r.pending);assertEquals(raw,r.text);assertEquals(0,r.applied);
  }
  @Test public void statedExamples(){
    assertEquals("Rendez-vous mardi",parse("Rendez-vous lundi… euh non mardi").text);
    choice("Douleur à droite… pardon à gauche.","Douleur à gauche.","Douleur à droite.");
    choice("Le patient a 65 ans… enfin 66 ans.","Le patient a 66 ans.","Le patient a 65 ans.");
    assertEquals("Le patient a 66 ans",parse("Le patient a 65 ans… enfin 66 ans",1).text);
    assertEquals("Douleur à gauche",parse("Douleur à droite… pardon à gauche",1).text);
  }
  @Test public void fragmentsAndCancellation(){
    unchanged("Rendez-vous lundi. Euh, non.");
    assertEquals("Rendez-vous mardi.",parse("Rendez-vous lundi. Euh, non. Mardi.").text);
    assertEquals("Rendez-vous mardi matin.",parse("Rendez-vous lundi euh non mardi matin.").text);
    assertEquals("Je viens mercredi. À bientôt.",parse("Je viens mardi. Euh non, mercredi. À bientôt.").text);
    assertEquals("Je viens mardi. À bientôt.",parse("Je viens mardi. Euh non, mercredi. À bientôt. Annule la correction.").text);
    assertEquals("Mercredi.",parse("Lundi, pardon mercredi.").text);
    assertEquals("Je viens demain.",parse("Je viens hier, je veux dire demain.").text);
    assertEquals("Le sac est noir.",parse("Le sac est blanc, je voulais dire noir.").text);
  }
  @Test public void mixedEditsAndReplay(){
    String raw="Je viens lundi, euh non mardi. Douleur à droite, pardon à gauche. Le patient a 65 ans, enfin 66 ans.";
    VoiceEdits.Result first=parse(raw);
    assertTrue(first.pending);assertEquals(1,first.applied);
    VoiceEdits.Result second=parse(raw,1);
    assertTrue(second.pending);assertEquals(Collections.singletonList(1),second.resolved);
    assertEquals("Je viens mardi. Douleur à gauche. Le patient a 65 ans.",parse(raw,1,0).text);
    assertEquals("Je viens mardi. Douleur à gauche. Le patient a 66 ans.",parse(raw,1,1).text);
    assertEquals("Je viens mardi. Douleur à droite. Le patient a 65 ans.",
        parse(raw+" Annule la correction. Annule la correction.",1,1).text);
    assertEquals("Je viens vendredi.",parse("Je viens lundi, euh non mardi. Remplace mardi par vendredi.").text);
    assertEquals("Je viens mardi.",parse("Je viens lundi, je corrige samedi, pardon mardi.").text);
    assertEquals("Je viens jeudi.",parse("Je viens lundi, euh non mardi, euh non jeudi.").text);
    assertEquals("Je viens lundi.",parse("Je viens lundi, euh non mardi, euh non jeudi. Annule la correction. Annule la correction.").text);
  }
  @Test public void aPreviousTapCannotConfirmAnotherSensitiveRepair(){
    String start="Dose 2, pardon 3";
    VoiceEdits.Result r=parse(start);
    assertTrue(r.naturalPending);
    List<Integer> tapped=r.answers(1);
    assertEquals("Dose 3",VoiceEdits.parse(start,tapped,true).text);
    String next=start+" mg. Douleur à droite, pardon à gauche.";
    VoiceEdits.Result second=VoiceEdits.parse(next,tapped,true);
    assertTrue(second.naturalPending);
    assertEquals("Dose 2, pardon 3 mg. Douleur à droite.",second.text);
    assertEquals("Dose 2, pardon 3 mg. Douleur à gauche.",VoiceEdits.parse(next,second.answers(1),true).text);
    String both="Bras gauche et pied gauche. Remplace gauche par droit. Test négatif, pardon positif.";
    VoiceEdits.Result selection=parse(both);
    VoiceEdits.Result confirmation=VoiceEdits.parse(both,selection.answers(2),true);
    assertTrue(confirmation.naturalPending);
    assertEquals("Bras gauche et pied droit. Test positif. Suite.",
        VoiceEdits.parse(both+" Suite.",confirmation.answers(1),true).text);
  }
  @Test public void protectingValues(){
    choice("Dose de 1,5 mg, euh non 2,5 mg.","Dose de 2,5 mg.","Dose de 1,5 mg.");
    choice("Taille 1.65, pardon 1.66.","Taille 1.66.","Taille 1.65.");
    choice("Dans cinq jours, euh non six jours.","Dans six jours.","Dans cinq jours.");
    choice("Âge de soixante-cinq ans, enfin soixante-six ans.","Âge de soixante-six ans.","Âge de soixante-cinq ans.");
    choice("Dosage 2 mg, pardon 1 mg.","Dosage 1 mg.","Dosage 2 mg.");
    choice("Un comprimé, euh non deux comprimés.","Deux comprimés.","Un comprimé.");
    for(String line:new String[]{
      "Prise de 3 mg, pardon 2 g.","Une dose de 3 mg, enfin 2.","Une dose de 3, enfin 2 mg.",
      "Dose 2 mg/kg, euh non 5 mg/kg.","Dose 2 mg, euh non 5 mg/kg.","Tension 120/80, euh non 130/85.",
      "Tension 120/80, pardon 85.","Plage 12-15 mg, euh non 16 mg.","Il a 1 200 euros, pardon 1 300 euros.",
      "La valeur est 1 200, pardon 300.","La valeur est −5, pardon 3.","Température -5, euh non -2.",
      "Dose 1 mg, euh non 2 comprimés.","Âge 67 ans, enfin 68 ans et demi."
    })unchanged(line);
  }
  @Test public void neverAcceptOnSpokenNumbersOrGuessNegation(){
    String raw="Test négatif, euh non positif.";
    choice(raw,"Test positif.","Test négatif.");
    for(String next:new String[]{" La première."," 1."," Oui."," Clavier, termine la dictée."}){
      VoiceEdits.Result r=parse(raw+next);
      assertTrue(r.pending&&r.naturalPending);assertFalse(r.finish);
    }
    assertTrue(parse(raw+" Clavier, termine la dictée.",1).finish);
    choice("Douleur présente, pardon absente.","Douleur absente.","Douleur présente.");
    choice("Pas lundi, euh non mardi.","Pas mardi.","Pas lundi.");
    choice("Injection mardi, pardon mercredi.","Injection mercredi.","Injection mardi.");
    choice("Le bras droit, pardon gauche.","Le bras gauche.","Le bras droit.");
    unchanged("Pas de fièvre, euh non, je ne sais pas.");
    unchanged("Il dit non, pardon, il hésite.");
  }
  @Test public void everydaySpeechAndQuotations(){
    for(String line:new String[]{
        "Pardon, quelle heure est-il ?","Enfin une bonne nouvelle.","Le train arrive enfin lundi.",
        "Il revient enfin mardi.","Le train, enfin, arrive.","Il ne dit pas pardon.",
        "Je pars lundi, enfin je crois.","Elle était là lundi, enfin mardi nous sommes partis.",
        "Lundi ou plutôt mardi ?","Nous avons parlé lundi. Enfin mardi, il a répondu.",
        "Il prendra le bus et enfin le train.","Cette personne demande pardon à gauche.",
        "Elle a dit « Rendez-vous lundi, euh non mardi ».","Il a écrit \"gauche, pardon droite\".",
        "Je viens demain. Euh non, pas demain.","Rendez-vous mardi, pardon mardi.",
        "Le genou est douloureux, pardon le bras.","Il dort mal, euh non, jamais.",
        "Il n’a pas de fièvre, enfin je crois.","Penser à appeler jeudi. Pardon pour le retard.",
        "Il a des douleurs à droite et à gauche.","Douleur à droite, non irradiée.",
        "Le résultat est non significatif.","Le test est négatif, enfin rassurant."
    })unchanged(line);
  }
  @Test public void disabledAndLegacyChoices(){
    String raw="Rendez-vous lundi… euh non mardi.";
    assertEquals(raw,VoiceEdits.parse(raw,Collections.emptyList()).text);
    assertEquals(raw,VoiceEdits.parse(raw,Collections.emptyList(),false).text);
    String repeated="Bras gauche et pied gauche. Remplace gauche par droit.";
    assertFalse(parse(repeated).naturalPending);
    assertEquals("Bras gauche et pied droit.",parse(repeated,2).text);
    assertEquals("Bras gauche et pied droit.",parse(repeated+" La deuxième occurrence.").text);
    assertEquals("natural",parse(raw).changes.get(0).kind);
  }
}
