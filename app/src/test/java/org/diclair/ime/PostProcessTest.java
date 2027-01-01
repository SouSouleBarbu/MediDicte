package org.diclair.ime;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.diclair.ime.PostProcess.*;

public class PostProcessTest {
  private void check(int option,String input,String expected){
    String actual=apply(input,option);
    assertEquals(input,expected,actual);
    assertEquals("Stabilité après un second passage · "+input,expected,apply(actual,option));
    assertEquals("Désactivation · "+input,input,apply(input,0));
  }
  private void controls(int option,String... phrases){
    for(String phrase:phrases)check(option,phrase,phrase);
  }
  @Test public void identity(){
    assertEquals(FLAGS.length,LABELS.length);int union=0;
    for(int option:FLAGS){assertEquals(1,Integer.bitCount(option));assertEquals(0,union&option);union|=option;}
    assertEquals(ALL,union);
    assertNull(apply(null,ALL));
    controls(ALL,""," ","\n","…","Euh.","\uE3B1 cinq milligrammes.");
  }
  @Test public void independent(){
    String input="Traitement de cinq milligrammes.";
    check(NUMBERS,input,"Traitement de 5 milligrammes.");
    controls(UNITS,input);
    check(NUMBERS|UNITS,input,"Traitement de 5 mg.");
    check(MEDICAL,"Le coeur et la dispnée.","Le coeur et la dyspnée.");
    check(ANATOMY,"Le coeur et la dispnée.","Le cœur et la dispnée.");
  }
  @Test public void medical(){
    check(MEDICAL,"Dyspnee à l’effort, échocardiographie et ionograme.","Dyspnée à l’effort, échocardiographie et ionogramme.");
    check(ANATOMY,"Le femur, la trachee et l’oesophage.","Le fémur, la trachée et l’œsophage.");
    check(PATHOLOGY,"Pas de pneumopatie ni de pyelonephrite.","Pas de pneumopathie ni de pyélonéphrite.");
    check(MICROBIOLOGY,"Recherche de staphylococcus aureus et escherichia colli.","Recherche de Staphylococcus aureus et Escherichia coli.");
    check(ACRONYMS,"ecg, irm, e c b u et a c f a.","ECG, IRM, ECBU et ACFA.");
    controls(ALL,"Pas de pneumonie à gauche.","Douleur du côté droit.","Colon de la vallée.","Le sigle AQFA.","Le foie, la foi et les fois.");
  }
  @Test public void contextual(){
    check(HOMOPHONES,"La toux est grâce. À l’oscultation.","La toux est grasse. À l’auscultation.");
    check(HOMOPHONES,"Échographie du foi, puis par voix orale.","Échographie du foie, puis par voie orale.");
    controls(HOMOPHONES,"La toux est grâce à lui.","Il va mieux grâce à elle.","La voix est rauque.","Me voici pour la dernière fois.","Le livre de Grâce.");
  }
  @Test public void dates(){
    check(DATES,"Rendez-vous le douze mars deux mille vingt-six à quatorze heures trente.","Rendez-vous le 12/03/2026 à 14 h 30.");
    check(DATES,"Le premier janvier 2027, à 9h05.","Le 01/01/2027, à 09 h 05.");
    check(DATES,"À treize heures.","À 13 h.");
    controls(DATES,"À trois heures et demie.","À cinq heures moins le quart.","Deux heures après.");
    check(DATES,"Le vingt-neuf février deux mille vingt-quatre.","Le 29/02/2024.");
    controls(DATES,"Le vingt-neuf février deux mille vingt-trois.","Le 31 avril 2026.","À 25 heures 15.","Pendant deux heures trente.","À minuit.");
  }
  @Test public void quantities(){
    check(NUMBERS|UNITS,"Elle prend deux comprimés de cinq milligrammes.","Elle prend 2 cp de 5 mg.");
    check(NUMBERS|UNITS,"Vingt et un millilitres. Quatre-vingt-douze pour cent.","21 mL. 92 %.");
    check(NUMBERS|UNITS,"Cent vingt-cinq milligrammes par kilo par jour.","125 mg/kg/j.");
    check(NUMBERS|UNITS,"Quarante-cinq millimoles par litre.","45 mmol/L.");
    check(NUMBERS|UNITS,"La température est à trente-sept virgule cinq degrés Celsius.","La température est à 37,5 °C.");
    check(NUMBERS|UNITS,"Zéro virgule zéro cinq milligramme.","0,05 mg.");
    check(NUMBERS|UNITS,"Un comprimé et une gélule.","1 cp et 1 gélule.");
    check(NUMBERS|UNITS,"Cinq cent vingt microgrammes.","520 µg.");
    check(NUMBERS|UNITS,"Quatre-vingt-onze ans.","91 ans.");
    check(NUMBERS|UNITS,"Quarante et une minutes.","41 minutes.");
    check(UNITS,"1,5 gramme et 500 milligrammes.","1,5 g et 500 mg.");
    check(NUMBERS|UNITS,"Dose de 1.25 milligramme.","Dose de 1,25 mg.");
    controls(NUMBERS,"Installer la version 1.25.","L’adresse est 10.1.25.0.");
    check(UNITS,"Saturation 99 pour cent.","Saturation 99 %.");
    check(NUMBERS|UNITS,"Trois centimètres.","3 cm.");
    check(NUMBERS|UNITS,"Soixante et onze battements par minute.","71 bpm.");
  }
  @Test public void numericGuards(){
    controls(NUMBERS|UNITS,
      "Un patient arrive demain.","Une patiente de Paris.","Un jour ou l’autre.","Le premier matin.",
      "Je vois deux points de suture.","Trois petits points.","Une fois le matin.","Dosage de deux tiers.",
      "Deux virgule.","Un demi comprimé.","Un quart de comprimé.","Dix sur dix.","Le code zéro deux trois quatre.",
      "Quatre-roues.","Un deux trois milligrammes.","Cinq et sept milligrammes.","Une autre fois.",
      "Un million deux cent mille.","Le lot 12A25.","Non, non, trois fois non.");
  }
  @Test public void hesitations(){
    check(HESITATIONS,"Euh, je vous appelle.","Je vous appelle.");
    check(HESITATIONS,"Le patient euh présente un symptôme.","Le patient présente un symptôme.");
    check(HESITATIONS,"Je pense, hum, que oui.","Je pense que oui.");
    check(HESITATIONS,"Je suis là euh.","Je suis là.");
    controls(HESITATIONS,"Lundi, euh non mardi.","Le mot euh est fréquent.","« Euh, je pars. »","C’est un homme humain.");
  }
  @Test public void repeats(){
    check(REPETITIONS,"Le, le patient.","Le patient.");
    controls(REPETITIONS,"La la la musique.","Je je Michel.");
    check(REPETITIONS,"Le le patient a une une douleur.","Le patient a une douleur.");
    check(REPETITIONS,"Je je souhaite partir.","Je souhaite partir.");
    controls(REPETITIONS,"Nous nous retrouverons demain.","Non non non.","Oui, oui.","Très très fort.","Il a eu eu égard.",
        "Pas pas de douleur.","Deux deux comprimés.","Il est à l’est.","À gauche, à gauche.");
  }
  @Test public void restarts(){
    check(FALSE_STARTS,"Le pat- patient est arrivé.","Le patient est arrivé.");
    check(FALSE_STARTS,"Je vais… je vais faire un bilan.","Je vais faire un bilan.");
    controls(FALSE_STARTS,"Douleur à gauche… à droite.","Je vais… je serai en retard.","Le 12, non le 15.","Pré- préopératoire.");
  }
  @Test public void grammar(){
    check(GRAMMAR,"Les patient sont arrivé.","Les patients sont arrivés.");
    check(GRAMMAR,"Les patientes est fatigué.","Les patientes sont fatiguées.");
    check(GRAMMAR,"Nous allons au cinéma. Ils mange.","Nous allons au cinéma. Ils mangent.");
    check(GRAMMAR,"Je suis a Paris.","Je suis à Paris.");
    controls(GRAMMAR,"Elle ne présente pas de douleur à gauche.","Le patient est négatif.","Le patient prend 500 mg de Doliprane.",
        "Il va à Paris.","Elles ont toujours été présentes.","Les Dupont sont à Lille.");
  }
  @Test public void typography(){
    check(TYPOGRAPHY,"C'est  bien ,merci ! je viens: demain.","C’est bien, merci\u202f! Je viens\u00a0: demain.");
    controls(TYPOGRAPHY,"À 12:30, 2,5 mg.","Le rapport est 1:5.","https://exemple.fr?q=dose%20deux, test@example.com","pH 7,35.");
  }
  @Test public void literals(){
    String s="Docteur Coeur. « cinq milligrammes » et irm. Le mot gramme.";
    assertEquals(s,apply(s,ALL,x->x.equals("irm")));
    assertEquals("rdv « coeur » cinq mg \"deux millilitres\" ECG",apply("rdv « coeur » cinq mg \"deux millilitres\" ecg",ALL,x->x.equals("cinq")));
    controls(ALL,"« Les patient est arrivé. »","Épelle a c f a.","Je corrige, cent milligrammes.","https://exemple.fr/api?ref=ecg");
  }
  @Test public void combined(){
    check(ALL,"Euh, les patient sont arrivé. À l’oscultation, le patient présente une dispnée. Contrôle le 5 mai 2027.",
      "Les patients sont arrivés. À l’auscultation, le patient présente une dyspnée. Contrôle le 05/05/2027.");
  }
  @Test public void preservation(){
    controls(ALL,"La dose est de 0,025 mg à gauche.","Le patient n’a jamais eu de douleur à droite.",
      "Le résultat est négatif.","La mesure est de 250 µg/kg/j.","Le résultat est compris entre 1/2 et 3/4.",
      "Au total, 5 mg + 2,5 mg.","Le traitement doit être arrêté.","Ne pas arrêter le traitement.",
      "La patiente n’a plus de toux depuis hier.","https://exemple.fr/contact?htA&dose=5mg");
    check(ALL,"La toux est grâce. Le lendemain, pas de toux.","La toux est grasse. Le lendemain, pas de toux.");
    String phrase="Mesure 1,25 mg. « La toux est grâce. » À droite.";
    controls(ALL,phrase.repeat(45));
  }
}
