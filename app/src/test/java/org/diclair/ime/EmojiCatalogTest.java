package org.diclair.ime;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;

public class EmojiCatalogTest {
  @Test public void allFullyQualifiedUnicode17FormsAppearExactlyOnce() throws Exception {
    String[] names={"Visages et émotions","Personnes et gestes","Animaux et nature",
        "Alimentation","Voyages et lieux","Activités","Objets","Symboles","Drapeaux"};
    int[] counts={171,388,160,131,219,85,266,224,270};
    Set<String> all=new TreeSet<>();
    int cases=0,singles=0,pairs=0;
    assertEquals(names.length,EmojiCatalog.size());
    for(int section=0;section<names.length;section++){
      assertEquals(names[section],EmojiCatalog.name(section));
      String[] entries=EmojiCatalog.entries(section);
      assertEquals(counts[section],entries.length);
      cases+=entries.length;
      for(String base:entries){
        assertTrue(all.add(base));
        assertTrue(EmojiCatalog.contains(base));
        assertEquals(base,EmojiCatalog.base(base));
        String[] shades=EmojiCatalog.variants(base);
        if(shades.length==5)singles++;
        else if(shades.length==25)pairs++;
        else assertEquals(0,shades.length);
        for(String tone:shades){
          assertTrue(all.add(tone));
          assertTrue(EmojiCatalog.contains(tone));
          assertEquals(base,EmojiCatalog.base(tone));
          assertArrayEquals(shades,EmojiCatalog.variants(tone));
        }
      }
    }
    assertEquals(1914,cases);
    assertEquals(311,singles);
    assertEquals(19,pairs);
    assertEquals(3944,all.size());
    // SHA-256 of every fully-qualified sequence in the official Emoji 17 test data,
    // sorted as UTF-16 code units, each encoded in UTF-8 followed by a line feed.
    MessageDigest digest=MessageDigest.getInstance("SHA-256");
    for(String glyph:all)digest.update((glyph+"\n").getBytes(StandardCharsets.UTF_8));
    assertEquals("2ff75a3e654d2de941c4c711cdef2f8821e5c215361ba40d51695fb5bf231e4c",
        HexFormat.of().formatHex(digest.digest()));
  }

  @Test public void complexSequencesAndCompactPairs(){
    assertEquals("🤝",EmojiCatalog.base("🫱🏻‍🫲🏿"));
    assertEquals("👩‍⚕️",EmojiCatalog.base("👩🏽‍⚕️"));
    assertEquals("👯‍♂️",EmojiCatalog.base("👨🏻‍🐰‍👨🏿"));
    assertEquals("💏",EmojiCatalog.base("🧑🏽‍❤️‍💋‍🧑🏿"));
    assertEquals("👫",EmojiCatalog.base("👩🏿‍🤝‍👨🏽"));
    assertArrayEquals(new String[]{"👍🏻","👍🏼","👍🏽","👍🏾","👍🏿"},EmojiCatalog.variants("👍"));
    String[] hands=EmojiCatalog.variants("🤝");
    assertEquals("🤝🏻",hands[0]);
    assertEquals("🫱🏻‍🫲🏿",hands[4]);
    assertEquals("🫱🏿‍🫲🏻",hands[20]);
    assertEquals("🤝🏿",hands[24]);
    assertTrue(EmojiCatalog.contains("👨‍👩‍👧‍👦"));
    assertTrue(EmojiCatalog.contains("1️⃣"));
    assertTrue(EmojiCatalog.contains("❤️"));
    assertTrue(Arrays.asList(EmojiCatalog.entries(8)).contains("🇫🇷"));
    assertTrue(Arrays.asList(EmojiCatalog.entries(8)).contains("🏳️‍🌈"));
    assertTrue(EmojiCatalog.contains("🏴\udb40\udc67\udb40\udc62\udb40\udc65\udb40\udc6e\udb40\udc67\udb40\udc7f"));
  }

  @Test public void noLooseComponentsAndNoMutableSharedArrays(){
    for(String glyph:new String[]{null,"","❤","🏿","🇫","☝","123","😀😉"}){
      assertFalse(EmojiCatalog.contains(glyph));
      assertEquals(glyph,EmojiCatalog.base(glyph));
      assertEquals(0,EmojiCatalog.variants(glyph).length);
    }
    assertEquals(0,EmojiCatalog.variants("❤️").length);
    String[] first=EmojiCatalog.entries(0),thumbs=EmojiCatalog.variants("👍");
    first[0]="";
    thumbs[3]="";
    assertEquals("😀",EmojiCatalog.entries(0)[0]);
    assertEquals("👍🏾",EmojiCatalog.variants("👍")[3]);
  }
}
