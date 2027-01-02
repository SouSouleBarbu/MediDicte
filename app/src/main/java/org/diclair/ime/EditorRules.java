package org.diclair.ime;

final class EditorRules {
  static boolean protectedField(int type) {
    int cls = type & 15, variation = type & 0xff0;
    return cls != 1 || variation == 0x80 || variation == 0x90 || variation == 0xe0;
  }

  static String insertion(CharSequence before, String text) {
    if (before == null || before.length() == 0) return text;
    char c = before.charAt(before.length() - 1);
    if (Character.isWhitespace(c) || Character.isSpaceChar(c) || "([«’'-‐‑/".indexOf(c) >= 0)
      return text;
    return " " + text;
  }
}
