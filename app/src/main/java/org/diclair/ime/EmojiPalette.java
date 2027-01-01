package org.diclair.ime;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Fixed positions for muscle memory. No messages or frequency data are stored here. */
final class EmojiPalette {
  private EmojiPalette(){}
  private static final String[][] ROWS={
    {"😘","❤️","👍","👎","❌","😁","😉","😂","🤣","😥"},
    {"😣","😭","😋","💪","😢","😃","🥳","😛","😍","😫"},
    {"😟","👌","😅","😔","🤮","🥰","🤩"}
  };
  private static final Set<String> KEYS=new HashSet<>();
  static {for(String[] row:ROWS)Collections.addAll(KEYS,row);}
  static int rows(){return ROWS.length;}
  static int columns(int row){return ROWS[row].length;}
  static String key(int row,int column){return ROWS[row][column];}
  static boolean contains(String text){return KEYS.contains(text);}
}
