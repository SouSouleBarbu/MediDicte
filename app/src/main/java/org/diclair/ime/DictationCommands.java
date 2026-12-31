package org.diclair.ime;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Post-processes only the current dictation. Never reads or edits previously committed words. */
final class DictationCommands {
  private DictationCommands() {}

  private static Pattern compiled(String expression) {
    return Pattern.compile(expression, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  }

  private static final Pattern COMMAND = compiled(
      "(?<![\\p{L}\\p{N}_])(?:"
      + "(?:(?:retour|aller|allez) +)?à +la +ligne|saute +une +ligne|saut +de +ligne|"
      + "paragraphe +suivant|nouveau[ -]tiret|points? +de +suspension|(?:trois|3) +petits +points|"
      + "point +d['’](?:exclamation|interrogation)|point[ -]virgule|point +final|"
      + "(?:deux|2) +points|trait +d['’]union|"
      + "(?:ouvrez|ouvrir|fermez|fermer) +(?:les +guillemets|la +parenthèse)|"
      + "(?:début|fin) +de +citation|point|virgule|slash|hashtag|dièse"
      + ")(?![\\p{L}\\p{N}_])");
  private static final Pattern ARTICLE = compiled(
      ".*\\b(?:un|une|de|du|des|le|la|les|ce|ces|au|aux|en|sur|par|son|chaque|dernier|premier|deuxième|"
      + "bon|mauvais|autre|aucun|quel|quelques?|à|pour|plusieurs)\\s*$");
  private static final Pattern NOUN = compiled(
      "^\\s*(?:-|d['’]|(?:de|du|des|sur|à|par|gâchette|douloureux|exquis|faible|critique|"
      + "fort|sensible|noir|commun|important|cardinal|mort|positif|négatif|cutané|chaud)\\b)");
  private static final Pattern BASELINE = compiled(
      "^\\s+(?:de +base|iso[ -]?[ée]lectrique|médiane|mammaire|axillaire|articulaire|blanche)\\b");

  static String insertion(CharSequence before, String text, boolean layout, boolean summary) {
    if (!layout && !summary) return EditorRules.insertion(before, text);
    String result = summary ? abbreviate(text) : text;
    if (layout) result = punctuation(result);
    if (result.isEmpty()) return EditorRules.insertion(before, text);
    if (layout && ".,\n)/-".indexOf(result.charAt(0)) >= 0) {
      if (before != null && before.length() > 0 && result.startsWith(".\n\n")
          && ".!?".indexOf(before.charAt(before.length()-1)) >= 0) return result.substring(1);
      return result;
    }
    return EditorRules.insertion(before, result);
  }

  private static final Pattern NUMERIC_END = compiled(
      "(?:[0-9]|\\b(?:zéro|un|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|"
      + "quinze|seize|vingt|trente|quarante|cinquante|soixante|cent))\\s*$");
  private static final Pattern NUMERIC_START = compiled(
      "^\\s*(?:[0-9]|(?:zéro|un|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|treize|quatorze|"
      + "quinze|seize|vingt|trente|quarante|cinquante|soixante|cent)\\b)");
  private static boolean isDecimal(String left, String right) {
    return NUMERIC_END.matcher(left).find() && NUMERIC_START.matcher(right).find();
  }

  private static String mark(String key, String left, String right) {
    switch (key) {
      case "retour à la ligne": case "à la ligne": case "aller à la ligne":
      case "allez à la ligne": case "saute une ligne":
        return BASELINE.matcher(right).find() ? null : "\n";
      case "saut de ligne": return ARTICLE.matcher(left).matches() ? null : "\n\n";
      case "paragraphe suivant": return ARTICLE.matcher(left).matches() ? null : ".\n\n";
      case "nouveau tiret": return "- ";
      case "virgule":
        if (ARTICLE.matcher(left).matches() || isDecimal(left, right)) return null;
        return ",";
      case "point":
        if (ARTICLE.matcher(left).matches() || NOUN.matcher(right).find() || isDecimal(left, right)) return null;
        return ".";
      case "point final": return ".";
      case "point virgule": return ";";
      case "point d'interrogation": return "?";
      case "point d'exclamation": return "!";
      case "points de suspension": case "point de suspension":
      case "trois petits points": case "3 petits points": return "...";
      case "deux points": case "2 points":
        if (ARTICLE.matcher(left).matches() || NOUN.matcher(right).find()) return null;
        return ":";
      case "trait d'union": return "-";
      case "ouvrez les guillemets": case "ouvrir les guillemets": case "début de citation": return "open";
      case "fermez les guillemets": case "fermer les guillemets": case "fin de citation": return "close";
      case "ouvrez la parenthèse": case "ouvrir la parenthèse": return "(";
      case "fermez la parenthèse": case "fermer la parenthèse": return ")";
      case "dièse": case "hashtag": return "#";
      case "slash": return "/";
      default: return null;
    }
  }

  private static String punctuation(String text) {
    Matcher matcher = COMMAND.matcher(text);
    StringBuilder result = new StringBuilder(text.length());
    int last = 0;
    while (matcher.find()) {
      if (matcher.start() < last) continue;
      String key = matcher.group().toLowerCase(Locale.FRANCE).replace('’', '\'')
          .replace('-', ' ').replaceAll(" +", " ");
      String left = text.substring(Math.max(0, matcher.start() - 32), matcher.start());
      String right = text.substring(matcher.end(), Math.min(text.length(), matcher.end() + 40));
      String token = mark(key, left, right);
      if (token == null) continue;
      result.append(text, last, matcher.start());
      last = matcher.end();
      while (result.length() > 0 && result.charAt(result.length()-1) == ' ') {
        result.setLength(result.length()-1);
      }
      char previous = result.length() == 0 ? '\n' : result.charAt(result.length()-1);
      if (previous == ',' && (".;:!?".contains(token) || token.equals(".\n\n"))) {
        result.setLength(result.length()-1);
        previous = result.length()==0 ? '\n' : result.charAt(result.length()-1);
      }
      boolean paragraph = token.equals(".\n\n");
      if (paragraph && ".!?".indexOf(previous) >= 0) token = "\n\n";
      boolean already = token.length()==1 && token.charAt(0)==previous && ".,;:!?".contains(token);
      if (token.equals("- ") && previous != '\n') result.append('\n');
      else if ((token.equals("open") || ";:!?(".contains(token) || token.equals("#"))
          && !already && previous != '\n' && previous != '(') result.append(' ');
      boolean quote = token.equals("open") || token.equals("close");
      String out = quote ? "\"" : token;
      if (!already) result.append(out);
      // A model-supplied comma or period after a spoken command can duplicate it.
      if (last < text.length() && ",.".indexOf(text.charAt(last)) >= 0 &&
          !(token.equals("close") || token.equals(")")) &&
          (last + 1 == text.length() || Character.isWhitespace(text.charAt(last + 1)))) last++;
      while (last < text.length() && text.charAt(last) == ' ') last++;
      if (token.length()==1 && "?!;:.".contains(token)
          && last < text.length() && text.charAt(last)==token.charAt(0)
          && (last+1==text.length() || Character.isWhitespace(text.charAt(last+1)))) {
        last++;
        while (last < text.length() && text.charAt(last) == ' ') last++;
      }
      if (last < text.length() && !token.endsWith("\n") && !token.equals("- ")
          && !token.equals("open") && !"(-/#".contains(token)
          && ",.?!;:)\n".indexOf(text.charAt(last)) < 0) result.append(' ');
    }
    return result.append(text, last, text.length()).toString();
  }

  private static final Pattern PRESSURE = compiled("\\btension +(\\d{2,3}) +(\\d{2,3})\\b(?![/\\-]|[.,]\\d)");
  private static final Pattern OXYGEN = compiled("\\bsaturation +(\\d{2}|100)\\b(?![.,]\\d|[/\\-]| +virgule +\\d)(?: *%)?");
  private static final Pattern RATE = compiled(
      "\\b(?:pouls|fréquence +cardiaque) +(\\d{2,3})\\b(?![.,]\\d|[/\\-]| +virgule +\\d)(?: +bpm\\b)?");
  private static final Pattern TEMP = compiled(
      "\\btempérature +(\\d{2})(?: +|[.,]| +virgule +)(\\d)\\b(?![.,]\\d|[/\\-]| +virgule +\\d)");
  private static final Pattern INTERVAL = compiled(
      "\\b(\\d{1,3}) +fois +par +(jour|heure|semaine|mois|an)\\b");
  private static final String[][] UNITS = {
      {"(?:mg|milligrammes?) +par +kilo +par +jour", "mg/kg/j"},
      {"matin[, ]+midi +et +soir", "matin/midi/soir"},
      {"milligrammes?", "mg"}, {"microgrammes?", "µg"}, {"grammes?", "g"},
      {"millilitres?", "mL"}, {"litres? +par +minute", "l/min"},
      {"unités? +internationales?", "UI"},
      {"battements? +par +minute", "bpm"}, {"pour ?cent", "%"}
  };
  private static final Pattern[] UNIT_PATTERNS = new Pattern[UNITS.length];
  static {
    for (int i=0; i<UNITS.length; i++) UNIT_PATTERNS[i] = compiled("\\b" + UNITS[i][0] + "\\b");
  }

  private static final Pattern TABLET = compiled(
      "\\b(\\d{1,4}|un|deux|trois|quatre|cinq|six|sept|huit|neuf|dix) +comprimés?\\b");

  private static String abbreviate(String text) {
    String value = text;
    for (int i=0; i<UNIT_PATTERNS.length; i++) {
      value = UNIT_PATTERNS[i].matcher(value).replaceAll(UNITS[i][1]);
    }
    if (value.equalsIgnoreCase("comprimés")) value = "cp";
    else value = TABLET.matcher(value).replaceAll("$1 cp");
    value = PRESSURE.matcher(value).replaceAll("TA : $1/$2");
    value = OXYGEN.matcher(value).replaceAll("SpO2 $1%");
    value = RATE.matcher(value).replaceAll("FC $1 bpm");
    value = TEMP.matcher(value).replaceAll("T° $1,$2");
    Matcher interval = INTERVAL.matcher(value);
    StringBuffer result = new StringBuffer();
    while (interval.find()) {
      String period = interval.group(2).toLowerCase(Locale.FRANCE);
      if ("jour".equals(period)) period = "j";
      if ("heure".equals(period)) period = "h";
      if ("semaine".equals(period)) period = "sem";
      interval.appendReplacement(result, interval.group(1) + "/" + period);
    }
    return interval.appendTail(result).toString();
  }
}

