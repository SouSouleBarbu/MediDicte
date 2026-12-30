package org.diclair.ime;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public class ReviewTest {
  @Test
  public void keepExactDoseAndUnit() {
    String s = "Aucune dyspnée. Créatininémie à 125 millimoles par litre.";
    assertEquals(s, Review.insertion("", s));
    assertEquals(" " + s, Review.insertion(".", s));
    assertEquals(s, Review.insertion("\n", s));
    assertEquals("125 µmol/L", Review.insertion(" ", "125 µmol/L"));
  }

  @Test
  public void highlightWithoutChangingText() {
    String s = "Absence de dyspnée. 125 millimoles par litre. 2,5 mg/kg sans bolus.";
    java.util.regex.Matcher m = Review.VALUES.matcher(s);
    List<String> hits = new ArrayList<>();
    while (m.find()) hits.add(m.group().trim());
    assertEquals(
        Arrays.asList("Absence", "125", "millimoles", "litre", "2,5", "mg/kg", "sans"), hits);
  }

  @Test
  public void protectedFields() {
    for (int v : new int[] {0, 2, 3, 4, 0x81, 0x91, 0xe1, 0x12, 0x80081})
      assertTrue(Review.protectedField(v));
    assertFalse(Review.protectedField(0x20001));
  }

  @Test
  public void silenceAndClicks() {
    short[] pcm = new short[16000];
    assertFalse(Engine.audible(pcm, pcm.length));
    pcm[5000] = 30000;
    assertFalse(Engine.audible(pcm, pcm.length));
    Arrays.fill(pcm, (short) 360);
    assertTrue(Engine.audible(pcm, pcm.length));
    assertFalse(Engine.audible(pcm, 800));
  }
}
