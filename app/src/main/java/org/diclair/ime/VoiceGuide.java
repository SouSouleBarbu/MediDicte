package org.diclair.ime;

import java.util.List;

/** Shared examples for the app and the small in-keyboard reference. */
final class VoiceGuide {
  private VoiceGuide() {}
  static final class Entry {
    final String action, phrase, example, result;
    Entry(String action,String phrase,String example,String result){
      this.action=action;this.phrase=phrase;this.example=example;this.result=result;
    }
  }
  static final List<Entry> ENTRIES=java.util.Collections.unmodifiableList(java.util.Arrays.asList(
      new Entry("Corriger le dernier mot","Je corrige, mardi",
          "Rendez-vous lundi, je corrige, mardi.","Rendez-vous mardi."),
      new Entry("Remplacer un mot","Remplace gauche par droit",
          "Douleur au genou gauche. Remplace gauche par droit.","Douleur au genou droit."),
      new Entry("Épeler avec l’alphabet radio","Code radio, Alpha, Charlie, France, Alpha",
          "Code radio, Alpha, Charlie, France, Alpha.","ACFA."),
      new Entry("Épeler lettre par lettre","Épelle P D F",
          "Épelle P D F fin épellation joint.","PDF joint."),
      new Entry("Remplacer un groupe de mots","Remplace une semaine par deux mois",
          "Suivi dans une semaine. Remplace une semaine par deux mois.","Suivi dans deux mois."),
      new Entry("Supprimer la dernière phrase","Supprime la dernière phrase",
          "Je suis arrivé. Je prends le bus. Supprime la dernière phrase.","Je suis arrivé."),
      new Entry("Rétablir la phrase","Annule la suppression",
          "Je rentre. Il pleut. Supprime la dernière phrase. Annule la suppression.","Je rentre. Il pleut."),
      new Entry("Annuler la dernière modification","Annule la correction",
          "Rendez-vous lundi, je corrige, mardi. Annule la correction.","Rendez-vous lundi."),
      new Entry("Annuler un remplacement","Annule le remplacement",
          "Le train arrive. Remplace train par bus. Annule le remplacement.","Le train arrive."),
      new Entry("Choisir parmi plusieurs occurrences","La deuxième occurrence",
          "Main gauche. Jambe gauche. Remplace gauche par droite. La deuxième occurrence.","Main gauche. Jambe droite."),
      new Entry("Ignorer un ordre en attente","Ignore la commande",
          "Main gauche. Jambe gauche. Remplace gauche par droite. Ignore la commande.","Main gauche. Jambe gauche."),
      new Entry("Terminer et insérer le texte","Clavier, termine la dictée",
          "À demain. Clavier, termine la dictée.","À demain.")
  ));
  static final String CHOICES="En cas de doublon, dis « la première », « la deuxième », « la troisième », « la quatrième » ou « la dernière ». Tu peux aussi toucher un extrait.";
  static final String LIMITS="Après « je corrige », dis un seul mot. Avec « remplace … par … », utilise le texte exact, jusqu’à six mots de chaque côté. Marque une pause après l’ordre.";
  static final String UNDO="« Annule la modification » revient sur la dernière action du brouillon. Une fois le texte inséré, utilise la flèche Annuler du clavier.";
  static final String SKIP="Si le clavier attend une réponse, tu peux aussi dire « garde le texte » ou « ignore la correction ».";
  static final String NATURAL="Dis « Rendez-vous lundi, euh non mardi ». Tu peux aussi dire « pardon » ou « je veux dire ». Pour un changement sensible, comme « à droite, pardon à gauche », touche la proposition pour confirmer, garde l’original ou conserve les paroles.";
  static final String SPELL="Dis « Code radio » ou « Épelle », puis au moins deux lettres en détachant chaque mot. Pour continuer la phrase, dis « fin épellation ». Relis le sigle. Tu peux aussi dire France ou François pour F, Michel pour M, Nicolas pour N, Sophie pour S et Ursule pour U.";
  static final String RADIO="A  Alpha   ·   B  Bravo   ·   C  Charlie\nD  Delta   ·   E  Écho   ·   F  Foxtrot\nG  Golf   ·   H  Hôtel   ·   I  India\nJ  Juliett   ·   K  Kilo   ·   L  Lima\nM  Mike   ·   N  November   ·   O  Oscar\nP  Papa   ·   Q  Québec   ·   R  Roméo\nS  Sierra   ·   T  Tango   ·   U  Uniform\nV  Victor   ·   W  Whiskey   ·   X  X-ray\nY  Yankee   ·   Z  Zulu";
}
