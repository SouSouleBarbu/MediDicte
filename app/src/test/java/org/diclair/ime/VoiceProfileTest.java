package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;
public class VoiceProfileTest {
  @Test public void stableContext(){
    VoiceProfile.Slot a=VoiceProfile.slots("La toux est grâce.").get(0);
    VoiceProfile.Slot b=VoiceProfile.slots("Aujourd’hui, une toux est grâce !").get(0);
    assertEquals(a.key(a.word),b.key(b.word));
    assertNotEquals(a.key(a.word),a.key("grasse"));
    assertTrue(VoiceProfile.slots("La toux. Est grâce.").isEmpty());
    assertTrue(VoiceProfile.slots("La toux est grâce à lui.").isEmpty());
  }
  @Test public void limits(){
    assertNull(VoiceProfile.candidate("La toux est sèche","La toux est grasse"));
    assertNull(VoiceProfile.candidate("La toux est grâce","La toux sera grasse"));
    assertNull(VoiceProfile.candidate("La toux est grâce","La toux est GRASSE"));
    assertNull(VoiceProfile.candidate("La dose est dix","La dose est deux"));
    assertNull(VoiceProfile.candidate("La dose est 10 mg","La dose est 20 mg"));
    assertNull(VoiceProfile.candidate("Le côté est gauche","Le côté est droit"));
    assertNull(VoiceProfile.candidate("La toux est grâce","La toux est grasse demain"));
  }
  @Test public void learnsConfusions(){
    assertEquals("grâce → grasse",VoiceProfile.candidate("la toux est grâce","La toux est grasse.").label());
    assertEquals("coli → colis",VoiceProfile.candidate("je reçois le coli demain","Je reçois le colis demain.").label());
  }
}
