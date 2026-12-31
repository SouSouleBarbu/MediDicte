package org.diclair.ime;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public final class DictationCommandsTest {
  private static String formatted(String input) {
    return DictationCommands.insertion("", input, true, true);
  }

  @Test public void actualOptInAndSeparateOptions() {
    String raw = "Douleur retour à la ligne 2 milligrammes";
    assertEquals(" " + raw, DictationCommands.insertion("x", raw, false, false));
    assertEquals("Douleur\n2 milligrammes", DictationCommands.insertion("", raw, true, false));
    assertEquals("Douleur retour à la ligne 2 mg", DictationCommands.insertion("", raw, false, true));
    assertEquals("Douleur\n2 mg", formatted(raw));
  }

  @Test public void preservesOrdinaryWordsAndNoDestructiveAction() {
    for (String text : new String[] {
        "Point de suture", "Point d’entrée", "un point douloureux", "au point", "le point sur le dossier",
        "à la ligne de base", "retour à la ligne isoélectrique",
        "deux points de suture", "les deux points", "le paragraphe suivant",
        "un saut de ligne", "125 micromoles par litre", "125 millimoles par litre",
        "un nerf comprimé", "deux virgule cinq", "saturation 97 virgule 5", "milligrammés", "dixième", "tiret", "Effacer tout le texte", "annuler", "vérifier le point."
    }) assertEquals(text, text, formatted(text));
  }

  @Test public void listAndNewline() {
    for (String phrase : new String[]{"retour à la ligne","à la ligne","aller à la ligne","saute une ligne"})
      assertEquals("A\nB", formatted("A " + phrase + " B"));
    assertEquals("Un texte\n\nSuite", formatted("Un texte saut de ligne Suite"));
    assertEquals("Fin.\n\nSuite", formatted("Fin paragraphe suivant Suite"));
    assertEquals("Fin.\n\nSuite", formatted("Fin. paragraphe suivant. Suite"));
    assertEquals("- début\n- fin", formatted("nouveau tiret début nouveau tiret fin"));
    assertEquals("\n", DictationCommands.insertion("x", "retour à la ligne.", true, true));
    assertEquals("\n\nSuite", DictationCommands.insertion(".", "paragraphe suivant Suite", true, true));
  }

  @Test public void commandsAndSpacing() {
    assertEquals("Observation : fièvre, douleur.", formatted("Observation deux points fièvre virgule douleur point final."));
    assertEquals("Question ? Oui !", formatted("Question point d’interrogation Oui point d'exclamation"));
    assertEquals("a ; b...", formatted("a point virgule b trois petits points"));
    assertEquals("a/b-c", formatted("a slash b trait d’union c"));
    assertEquals("Rien.", formatted("Rien point"));
    assertEquals("Suite ? Oui !", formatted("Suite, point d’interrogation ? Oui point d’exclamation!"));
    assertEquals("Question ? Réponse", formatted("Question ? point d’interrogation Réponse"));
    assertEquals("a, b.", formatted("a, virgule b, point final."));
    assertEquals("Suite...", formatted("Suite points de suspension"));
    assertEquals("FC (repos) stable", formatted("FC ouvrir la parenthèse repos fermez la parenthèse stable"));
    assertEquals("Il dit \"oui\".", formatted("Il dit début de citation oui fin de citation point final"));
    assertEquals("\"texte\"", formatted("ouvrez les guillemets texte fermez les guillemets"));
    assertEquals("#suite", formatted("dièse suite"));
    assertEquals(", suite", DictationCommands.insertion("a", "virgule suite", true, false));
  }

  @Test public void preserveRecognisedDigitsAndCheckUnits() {
    assertEquals("12 mg/kg/j", formatted("12 milligrammes par kilo par jour"));
    assertEquals("2 cp 3/j", formatted("2 comprimés 3 fois par jour"));
    assertEquals("matin/midi/soir", formatted("matin midi et soir"));
    assertEquals("2/sem 1/h 4/mois 5/an", formatted("2 fois par semaine 1 fois par heure 4 fois par mois 5 fois par an"));
    assertEquals("40 % 12 mL 5 UI 30 µg 8 g 7 mg", formatted(
        "40 pourcent 12 millilitres 5 unités internationales 30 microgrammes 8 grammes 7 milligrammes"));
    assertEquals("90 bpm 2 l/min", formatted("90 battements par minute 2 litres par minute"));
    assertEquals("TA : 122/78, SpO2 97%, FC 72 bpm, T° 37,4.", formatted(
        "Tension 122 78 virgule saturation 97 virgule fréquence cardiaque 72 virgule température 37 4 point final"));
    assertEquals("FC 72 bpm", formatted("pouls 72 battements par minute"));
    assertEquals("SpO2 97%", formatted("saturation 97 %"));
    assertEquals("T° 37,4", formatted("température 37,4"));
    assertEquals("T° 37,4", formatted("température 37 virgule 4"));
    for (String phrase : new String[] {"pouls 78-95", "saturation 98,6", "tension 121/77",
        "saturation cent", "TA : 122/78", "T° 37,4", "SpO2 97%", "FC 72 bpm"})
      assertEquals(phrase, phrase, formatted(phrase));
  }
}

