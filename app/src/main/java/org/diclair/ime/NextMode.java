package org.diclair.ime;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only orders next-word suggestions. Stateless, so deleting, moving the cursor and
 * switching editors immediately discard any evidence that is no longer visible. */
enum NextMode {
  PRUDENT, ADAPTIVE, PRIORITY;

  boolean prioritize(String left) {
    if (this != ADAPTIVE) return this == PRIORITY;
    if (left == null || left.isEmpty()) return false;
    String tail = left.substring(Math.max(0, left.length() - 140));
    String text = MARKS.matcher(Normalizer.normalize(tail.toLowerCase(Locale.FRENCH),
        Normalizer.Form.NFD)).replaceAll("").replace('’', '\'').replace("œ", "oe");
    // A full stop alone is common in observations. Only clear conversational
    // evidence in a new sentence can override a recent medical sentence.
    Matcher boundary = BREAK.matcher(text);
    int start = 0;
    while (boundary.find()) start = boundary.end();
    String recent = text.substring(start);
    if (start > 0 && SOCIAL.matcher(recent).find()) text = recent;
    String plain = SPACES.matcher(text).replaceAll(" ").trim();
    if (plain.isEmpty() || clinical(plain)) return false;
    // A neutral fragment is not enough to displace an existing first choice.
    return TALK.matcher(plain).find();
  }

  private static boolean clinical(String text) {
    if (MEASURE.matcher(text).find() || CLINICAL.matcher(text).find()) return true;
    String cues = ORDINARY.matcher(text).replaceAll(" ");
    if (ClinicalContext04.nextEvidence(cues) || HINT.matcher(cues).find()) return true;
    Matcher token = TOKEN.matcher(cues);
    while (token.find()) if (PharmaLexicon.isDrug(token.group())) return true;
    return false;
  }

  private static Pattern words(String pattern) {
    return Pattern.compile("\\b(?:" + pattern + ")\\b");
  }
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");
  private static final Pattern TOKEN = Pattern.compile("[a-z]{4,}");
  private static final Pattern BREAK = Pattern.compile("[.!?…]+[\\p{Z}\\s]+|[\\r\\n]+");
  private static final Pattern TALK = words(
      "je|j'\\w+|tu|t'\\w+|te|toi|moi|toi meme|ton|ta|tes|mon|ma|mes|on|nous|vous|votre|vos|notre|nos|ca|"
      + "bonjour|bonsoir|salut|coucou|hello|merci|ok|oui|non|super|genial|cool|desolee?|bravo|bisous|bises|mdr|lol|"
      + "stp|svp|dispo\\w*|d'accord|bonne (?:journee|soiree|nuit)|a (?:demain|bientot|plus|tout)|"
      + "ecole|maison|jardin|magasin|boulot|courses|vacances|week[ -]?end|restaurant|repas|diner|dejeuner|"
      + "fete|anniversaire|cadeau|sortie|train|gare|avion|billets?|metro|voiture|velo|voisins?|copains?|copines?|"
      + "boulangerie|marche|pizza|cafe|cinema|film|concert|voyage|bus|plage|piscine|parc|football|sport|"
      + "reunion|projet|photo|portable|ordinateur|internet|facture|document|bureau|collegues?|"
      + "devoirs|maths|permis|shopping|famille|papa|maman|papi|mamie|frere|soeur|amis?|amies?|"
      + "programme|trajet|appartement|demain soir|ce soir|a quelle heure|c'est|qu'est|est ce|comment|pourquoi|"
      + "traitement de texte|bilan de la semaine|bilan de l'annee|mails?|messages?|bonnes vacances|au revoir|bonne chance|bonne route|bonne annee|bisou|adresse mail|manger|prendre un verre|rentre|dimanche|samedi|lundi|mardi|mercredi|jeudi|vendredi");
  private static final Pattern SOCIAL = words(
      "coucou|salut|bisous|bises|a tout a l'heure|a ce soir|a demain|bon week[ -]end|bonnes vacances|bonjour|bonsoir|on se voit|et sinon|au fait|a plus|"
      + "tu veux|tu passes|tu viens|tu peux|on se retrouve|je t'appelle|je te rappelle|on mange|je t'embrasse");
  private static final Pattern MEASURE = Pattern.compile(
      "\\b\\d+(?:[.,]\\d+)?\\s*(?:mg|mcg|[µu]g|ml|mmol|mmhg|ui|bpm|°\\s*c|g/l|g/dl)\\b"
      + "|\\b(?:ta|pa|fc|fr|sat|pouls|temperature|tension)\\s*[:=]?\\s*\\d"
      + "|\\b(?:homme|femme|agee?|enfant|nourrisson|garcon|fille) (?:de )?\\d+ (?:ans?|mois)\\b");
  private static final Pattern CLINICAL = words(
      "acfa|aqfa|hta|avc|ait vasculaire|bpco|spo2|sao2|inr|hba1c|dcd|atcd|imc|dfg|d dimeres|ecbu|vih|covid|"
      + "medecin\\w*|hopita\\w*|urgences|hospital\\w*|soignant\\w*|infirmi\\w*|anamnese|interrogatoire|palpation|"
      + "docteur|consultation\\w*|symptom\\w*|diagnosti\\w*|bilan (?:bio\\w*|hepatique|renal|lipidique)|"
      + "prise de sang|prise en charge medicale|arret de travail|mal (?:a|au|aux)|masse corporelle|"
      + "tension arterielle|auscult\\w*|arteri\\w*|thoraci\\w*|abdomina\\w*|digestif\\w*|gastri\\w*|"
      + "nause\\w*|vomiss\\w*|cephale\\w*|migrain\\w*|asthen\\w*|asthm\\w*|palpitation\\w*|malaise\\w*|"
      + "febril\\w*|apyre\\w*|afebrile\\w*|saturati\\w*|tachy\\w*|brady\\w*|hypo\\w{4,}|hyper\\w{4,}|"
      + "pneumo\\w*|bronch\\w*|cardio\\w*|arythm\\w*|fibrillation\\w*|thromb\\w*|embol\\w*|ischemi\\w*|"
      + "infarct\\w*|anemi\\w*|cancer\\w*|tumeur\\w*|insuffisance\\w*|creatinine|hemoglobine|glycem\\w*|"
      + "paracetamol|doliprane|ibuprofene|amoxicilline|metformine|insuline|apixaban|aspirine|"
      + "therapeut\\w*|traitements? (?:par|en cours|de fond|habituel\\w*)|sous traitement|sous surveillance|"
      + "presente (?:une?|des)|adresse[e]? (?:pour|aux)|admis[e]? (?:pour|aux)|revu[e]? pour|se plaint|aux urgences");
  private static final Pattern ORDINARY = words(
      "(?:je|tu) patiente[s]?|(?:sois|etre|suis|reste) patient[e]?|scanner (?:un|le|ce|mon|des|les) (?:document|papier|code|qr|ticket)\\w*|"
      + "examen (?:de|du|d') ?(?:math\\w*|permis|conduite|francais|droit|bac\\w*)|"
      + "ordonnance (?:du juge|de justice)|ampoule[s]? (?:led|du salon|de la lampe)|biologique[s]? (?:au marche|du jardin)");
  private static final Pattern HINT = words(
      "patient[e]?s?|douleurs?|toux|vertiges?|fievres?|malades?|soins?|sanguin\\w*|saignement\\w*|"
      + "consult[eé] (?:pour|aux)|examen (?:montre|retrouve|revele|normal)|bilan (?:de sante|montre|retrouve)|"
      + "suivi[e]? (?:pour|en cardio\\w*|en neuro\\w*)|sans signe|pas de signe|signes? de|a l'examen|au repos|a l'effort");
}
