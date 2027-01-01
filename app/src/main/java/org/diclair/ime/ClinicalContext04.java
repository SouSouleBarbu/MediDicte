package org.diclair.ime;

import android.content.Context;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Re-ranking evidence. The proposed replacement never contributes
 * to the evidence in the surrounding text. No prompt, user profile or document label. */
final class ClinicalContext04 {
  private static Pattern words(String pattern) {
    return Pattern.compile("\\b(?:" + pattern + ")\\b");
  }
  private static final Pattern PERSON = Pattern.compile(
      "\\b(?:nom|prenom|nomme[e]?|appelle[e]?|chez|madame|monsieur|m|mme|mlle|docteur|dr|professeur|pr|rue|avenue|boulevard|adresse)$");
  private static final Pattern LOCK = words(
      "ne|ni|non|pas|sans|jamais|aucune?|absence|avec|positifs?|positives?|negatifs?|negatives?|gauche[s]?|droits?|droites?|bilateral\\w*|hypo|hyper|"
      + "zero|une?|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingts?|trente|quarante|cinquante|soixante|cents?|mille|"
      + "milligrammes?|microgrammes?|grammes?|millilitres?|litres?|mg|mcg|mmol|ug|ml|kg|bpm|mmhg|ui|dosage|doses?|fois|jours?|mois|heures?|semaines?|matin|soir");
  private static final Pattern HINT = words(
      "patient(?:e|es|s)?|consult(?:e|ation|ations)|malades?|soins?|examen[s]?|bilans?|diagnostic[s]?|suivi[e]?|douleurs?|toux|vertiges?|chutes?|sang|fievre|symptome[s]?");
  private static final Pattern STRONG = words(
      "antecedents?|hospitalis\\w*|medic(?:al\\w*|in\\w*)|auscult\\w*|cliniques?|chirurg\\w*|patholog\\w*|biopsie[s]?|"
      + "radiograph\\w*|echograph\\w*|scanner|irm|ecg|eeg|tdm|nfs|crp|biologique[s]?|sanguin\\w*|"
      + "inflamm\\w*|infecti\\w*|lesions?|oedeme[s]?|cardiaques?|pulmonaires?|respiratoires?|neurolog\\w*|renale?s?|"
      + "tachy\\w+|brady\\w+|hemo\\w+|dyspn\\w*|diabet\\w*|fractures?|\\w{4,}(?:emie|urie|algie|opathie|ectomie|oscopie)s?");
  private static final Pattern RX = words(
      "liberation (?:prolongee|immediate|modifiee)|formes? galeniques?|voie (?:orale|intraveineuse|sous cutanee)|ordonnances?|medicaments?|medicamenteu\\w*|prescri\\w*|posolog\\w*|comprime[s]?|gelule[s]?|suppositoires?|"
      + "perfusion[s]?|injections?|ampoules?|inhalateurs?|antalgiques?|antibioti\\w*|anticoagul\\w*|antidepresseur\\w*|"
      + "vaccin\\w*|allerg\\w*|dosages?|doses?|milligrammes?|microgrammes?|mg|mcg|ui");
  // Input already folded by NextMode. No access to future words or candidates.
  static boolean nextEvidence(String left) {
    return STRONG.matcher(left).find() || RX.matcher(left).find();
  }
  private static final Pattern RX_ACTION = Pattern.compile(
      "\\b(?:prend|prennent|prenait|pris|prise|prendre|recoit|recu|utilise|administr\\w*|traite[e]?|traite[es]+|mise?|sous|arret|introduction|renouvel\\w*|traitements?)"
      + "(?: \\w+){0,4}$");
  private static final Pattern RX_FRAME = Pattern.compile(
      "\\b(?:traitement par|mise? sous|traite[e]? par|administration d[e]?|renouvellement du traitement par)(?: (?:le|la|les|d|du|de|l)){0,2}$");
  private static final Pattern RX_FORM = Pattern.compile(
      "^\\s*[,àa:]?\\s*\\d+(?:[.,]\\d+)?\\s*(?:mg|mcg|µg|ug|g|ml|ui|milligrammes?|microgrammes?|grammes?|millilitres?)\\b",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  private static final Pattern ROUTINE = words(
      "informatique|logiciel|logiciels|traitement de texte|imprimante|photographie|commande en ligne|bon de commande|facture|restaurant|train|metro|billet|theatre|cinema|film|roman|spectacle|colis|concert|recette|jeux|match");
  private static final Pattern ATOM = Pattern.compile("[a-z]{6,}");
  // Shared vocabulary of broad clinical fields. A diagnosis is never a drug cue.
  private static final Pattern[] FIELD = {
      words("(?:bronch|pneum|pulmon|respirat|expectora|alveol|pleur|asthm|auscult|inspirat|expirat|dyspn|sibil|crepit|thorac|trache|oxygen|spirom)\\w*|toux"),
      words("(?:cardi|aort|arter|vein|ventric|atrial|coron|valvul|rythm|tachycard|bradycard|palpitat|vascul|myocard)\\w*|ecg|pouls"),
      words("(?:urin|uro|uretr|ureter|renal|renaux|nephr|vesic|cystit|miction|pyelo|lombair|prostat|hematur|diures)\\w*"),
      words("(?:ionogram|bilan sanguin|dosage|biochim|prelevement|seriqu|plasmat|biolog|hemogram|glycem)\\w*|\\w+(?:emie|urie)s?|mmol|mol|nfs|crp"),
      words("(?:neuro|migrai|cephal|epilep|cerebr|hemip|medull|crani|convuls|aphas|paresth|mening)\\w*|avc|eeg"),
      words("(?:digest|abdom|intestin|hepat|gastr|oesoph|vomis|nause|diarrh|panc[r]?e|coliqu|biliair|periton)\\w*"),
      words("(?:osseu|fractur|contusi|articul|tendin|muscul|traumat|oedem|hematom|ecchym|luxat|entors|orthoped)\\w*"),
      words("(?:cutan|dermat|erythem|psoria|lesion|eczema|prurig|urtica|macul|papul|vesicul)\\w*"),
      words("(?:psychi|depress|humeur|anxiet|anxieu|suicid|psychot|sommeil|insomn|hallucin)\\w*")
  };

  ClinicalContext04(Context c) {
    if (c != null) PharmaLexicon.medicines(c);
  }

  private static int distinct(Pattern p, String key) {
    Set<String> seen = new HashSet<>();
    Matcher m = p.matcher(key);
    while (m.find() && seen.size()<3) seen.add(m.group());
    return seen.size();
  }
  private static boolean clinicalDrug(String key) {
    Matcher m = ATOM.matcher(key);
    while (m.find()) if (PharmaLexicon.isDrug(m.group())) return true;
    return false;
  }
  private static boolean linked(String text, int i) {
    return i>=0 && i<text.length() && (Character.isDigit(text.charAt(i)) ||
        "+-/−@".indexOf(text.charAt(i))>=0);
  }
  private static boolean boundary(char ch) { return ".?!;\n".indexOf(ch)>=0; }

  int score(String text, int start, int end, String target, boolean drug) {
    if (text==null || target==null || start<0 || end>text.length() || end<=start ||
        linked(text,start-1) || linked(text,end)) return -1;
    String source=text.substring(start,end);
    String before=text.substring(Math.max(0,start-48),start);
    String candidate=PharmaCatalog.key(target);
    if (candidate.isEmpty() || PERSON.matcher(PharmaCatalog.key(before)).find() ||
        LOCK.matcher(PharmaCatalog.key(source)).find() || LOCK.matcher(candidate).find() ||
        PharmaLexicon.isDrug(source)) return -1;
    for (int i=0;i<source.length();i++) if (Character.isDigit(source.charAt(i))) return -1;
    int l=start,r=end;
    while (l>0 && start-l<125 && !boundary(text.charAt(l-1))) l--;
    while (r<text.length() && r-end<125 && !boundary(text.charAt(r))) r++;
    String left=PharmaCatalog.key(text.substring(l,start));
    String right=text.substring(end,r);
    String near=left+" "+PharmaCatalog.key(right);
    String wide=PharmaCatalog.key(text.substring(Math.max(0,start-520),start))+" "+
        PharmaCatalog.key(text.substring(end,Math.min(text.length(),end+520)));
    boolean rx=RX.matcher(near).find();
    int strong=distinct(STRONG,near);
    boolean otherDrug=clinicalDrug(near);
    boolean broad=distinct(STRONG,wide)+distinct(RX,wide)>=2;
    boolean hints=distinct(HINT,near)>=2;
    if (ROUTINE.matcher(near).find() && !rx && strong==0 && !otherDrug) return -1;
    if (drug) {
      if (RX_FORM.matcher(text.substring(end,Math.min(text.length(),end+42))).find()) return 3;
      if (rx || RX_FRAME.matcher(left).find()) return 3;
      if (RX_ACTION.matcher(left).find() && (broad || strong>0 || hints || otherDrug)) return 2;
      if (otherDrug && broad) return 2;
      return 0;
    }
    if (broad || strong>0 || hints || rx || otherDrug) {
      for (Pattern field:FIELD) if (field.matcher(candidate).find() && field.matcher(near).find()) return 3;
    }
    if (strong>0 || otherDrug || (broad && (rx || HINT.matcher(near).find()))) return 2;
    return (broad || hints || rx) ? 1 : 0;
  }
}
