package org.diclair.ime;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public class EditorRulesTest {
  @Test
  public void keepExactDoseAndUnit() {
    String s = "Aucune dyspnée. Créatininémie à 125 millimoles par litre.";
    assertEquals(s, EditorRules.insertion("", s));
    assertEquals(" " + s, EditorRules.insertion(".", s));
    assertEquals(s, EditorRules.insertion("\n", s));
    assertEquals("125 µmol/L", EditorRules.insertion(" ", "125 µmol/L"));
  }

  @Test
  public void spacingAtCursor() {
    for (String left : new String[] {"(", "’", "«", "-", "\u00a0", "\n"})
      assertEquals("examen", EditorRules.insertion(left, "examen"));
    assertEquals(" examen", EditorRules.insertion(":", "examen"));
    assertEquals("examen", EditorRules.insertion(null, "examen"));
  }

  @Test
  public void protectedFields() {
    for (int v : new int[] {0, 2, 3, 4, 0x81, 0x91, 0xe1, 0x12, 0x80081})
      assertTrue(EditorRules.protectedField(v));
    assertFalse(EditorRules.protectedField(0x20001));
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
