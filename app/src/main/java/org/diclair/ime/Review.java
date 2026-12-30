package org.diclair.ime;

import java.util.regex.Pattern;

final class Review {
  // Visual emphasis only. Do not infer the correct unit, polarity or dosage.
  static final Pattern VALUES =
      Pattern.compile(
          "(?iu)(?<![\\p{L}\\p{N}])(?:[+-]?\\d+(?:[.,:/]\\d+)*\\s*(?:%|°C)?|"
              + "(?:(?:milli|micro|nano|pico|kilo)?(?:moles?|grammes?|litres?|unités?|mètres?))|"
              + "(?:[mµμunkd]?(?:mol|g|l|eq)|mg|mcg|ui|mmhg|cmh2o|bpm|min|kg|h)(?:/[a-zµμ]+)*|"
              + "sans|absence|aucun[es]*|pas|jamais|ni|négati(?:f|ve)s?)(?![\\p{L}\\p{N}])");

  static boolean protectedField(int type) {
    int cls = type & 15, variation = type & 0xff0;
    return cls != 1 || variation == 0x80 || variation == 0x90 || variation == 0xe0;
  }

  static String insertion(CharSequence before, String text) {
    if (before == null || before.length() == 0) return text;
    char c = before.charAt(before.length() - 1);
    if (Character.isWhitespace(c) || Character.isSpaceChar(c) || "([«’'-/".indexOf(c) >= 0)
      return text;
    return " " + text;
  }
}
