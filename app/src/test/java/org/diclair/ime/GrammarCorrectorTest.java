package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class GrammarCorrectorTest {
  private void check(String phrase,String expected){
    int i=phrase.lastIndexOf(' ')+1;
    String left=phrase.substring(0,i);
    assertEquals(phrase,expected,GrammarCorrector.correct(left,phrase.substring(i)));
    assertEquals(phrase,expected,GrammarCorrector.correct(left,expected));
  }
  private void keep(String... phrases){
    for(String phrase:phrases)check(phrase,phrase.substring(phrase.lastIndexOf(' ')+1));
  }
  @Test public void nouns(){
    check("les patient","patients");check("des enfant","enfants");check("nos hôpital","hôpitaux");
    check("ces examen","examens");check("la voitures","voiture");check("les nouveau","nouveaux");
    check("des nouvelles maison","maisons");check("deux cheval","chevaux");
  }
  @Test public void adjectives(){
    check("une voiture vert","verte");check("les maisons neuve","neuves");
    check("une lésion cutané","cutanée");check("des douleurs abdominal","abdominales");
    check("une maladie grave","grave");check("des filles sportif","sportives");
    check("la tension artériel","artérielle");check("les bilans sanguin","sanguins");
    check("les symptômes très important","importants");
  }
  @Test public void subjectVerb(){
    check("ils arrive","arrivent");check("tu parle","parles");check("nous venons","venons");
    check("vous mange","mangez");check("les patients présente","présentent");
    check("le médecin prescrivent","prescrit");check("le patient ont","a");
    check("les enfants joue","jouent");check("elles ne mange","mangent");check("ils dormait","dormaient");
    check("nous partira","partirons");check("elles se plaint","plaignent");
  }
  @Test public void etre(){
    check("Ils sont arrivé","arrivés");check("Elles sont arrivé","arrivées");
    check("la patiente est hospitalisé","hospitalisée");check("les plaies sont fermé","fermées");
    check("les résultats sont normal","normaux");check("la patiente a été admis","admise");
    check("elle est très fatigué","fatiguée");check("les infirmières étaient prêt","prêtes");
    check("elles sont venu","venues");check("ils sont parti","partis");
  }
  @Test public void homophones(){
    check("je vais a","à");check("tu a","as");check("ils on","ont");check("il à","a");
    check("vous êtes ou","où");check("ils son","sont");check("elles ce","se");
  }
  @Test public void preserve(){
    keep("il y a","on a","Le patient a","La patiente a","elle et","des heures et","il a","ils ont pris","elles ont reçu",
         "je les porte","je le prends","elle les voit","il les examine","ils nous parlent","elle nous aide",
         "vous êtes arrivé","vous êtes arrivées","elle est à","la prise de sang","des données personnelles",
         "les douleurs du patient sont importantes","le résultat des examens est normal","une liste de patients",
         "je suis la","vous avez fait","elle a été","je lui donne","prendre deux fois","à jeun","chez les patients");
  }
  @Test public void noModificationOfCodes(){
    keep("les ACFA","les AINS","les IRM","des 500mg","les 32","les mL","les mmol/L","les kg","les abc@host.fr",
         "nom@les patient","les Patient","les DUPONT","les paracétamol","le paracétamol","un traitement par metformine",
         "une dose de morphine","prendre deux comprimés","les Doliprane","les œufs","les","seul","les patient-");
  }
  @Test public void boundaries(){
    keep("les. patient","les\n patient","Les ! patient","Les 42 patient","Il est 10 h","je viens de manger");
    assertEquals("patient",GrammarCorrector.correct("les","patient"));
    assertEquals("patients",GrammarCorrector.correct("Les\u00a0","patient"));
    assertEquals("arrivées",GrammarCorrector.correct("Hier. Elles sont ","arrivé"));
    assertEquals("arrivé",GrammarCorrector.correct("","arrivé"));
  }
  @Test public void prepositionIsNotAClitic(){
    keep("les traitements en cours","les travaux en cours","les machines en marche","les agents en formation","le bilan en cours");
    keep("des meubles en bois","les patients en attente","les comprimés en stock","les travaux en retard","il en parle");
    check("ils en parle","parlent");
  }
  @Test public void loggedGrammarCanBeRejected(){
    List<String> results=new ArrayList<>();
    CorrectionBook b=new CorrectionBook((id,voice,before,after,status)->results.add(status+" "+after));
    b.gesture("synthetic",4,"patient");
    b.edit(4,11,"patients","grammar");b.edit(12,12," ","manual");b.checkpoint();
    b.edit(12,13,"","manual");b.edit(4,12,"patient","manual");b.checkpoint();
    assertEquals(Arrays.asList("grammar patients","restored patient"),results);
  }
}
