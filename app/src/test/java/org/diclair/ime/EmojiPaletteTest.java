package org.diclair.ime;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmojiPaletteTest {
  @Test public void fitsWithoutSplittingOrRepeating() {
    Pattern cluster=Pattern.compile("\\X");
    Set<String> seen=new HashSet<>();
    assertEquals(3,EmojiPalette.rows());
    for(int row=0;row<3;row++){
      assertEquals(row==2?7:10,EmojiPalette.columns(row));
      for(int i=0;i<EmojiPalette.columns(row);i++){
        String key=EmojiPalette.key(row,i);
        assertTrue(cluster.matcher(key).matches());
        assertTrue(key.codePointAt(0)>127);
        assertTrue(seen.add(key.replace("️","")));
        assertTrue(EmojiPalette.contains(key));
      }
    }
    assertFalse(EmojiPalette.contains("del"));
    assertFalse(EmojiPalette.contains("️"));
  }

  @Test public void requestedFavoritesAreInFirstRow() {
    Set<String> first=new HashSet<>();
    for(int i=0;i<10;i++)first.add(EmojiPalette.key(0,i));
    for(String favorite:new String[]{"😘","❤️","👎","❌"})assertTrue(first.contains(favorite));
  }
}
