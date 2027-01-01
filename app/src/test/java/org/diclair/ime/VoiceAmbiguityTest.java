package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class VoiceAmbiguityTest {
  @Test public void requireConfirmation(){
    for(String[] pair:new String[][]{
      {"Je viens en train, pardon en but.","Je viens en bus."},
      {"Je reviens jeudi oe non mercredi.","Je reviens mercredi."},
      {"Je reviens jeudi ou non mercredi.","Je reviens mercredi."}}){
      VoiceEdits.Result r=VoiceEdits.parse(pair[0],Collections.emptyList(),true);
      assertTrue(r.naturalPending);
      assertEquals(pair[1],VoiceEdits.parse(pair[0],r.answers(1),true).text);
      assertEquals(pair[0],VoiceEdits.parse(pair[0],r.answers(-2),true).text);
    }
  }
  @Test public void ordinaryAlternatives(){
    for(String raw:Arrays.asList("Est-ce que tu viens lundi ou non ?","Lundi ou non. Mardi sera libre.",
        "Prendre 3 ou non 4.","Le résultat est positif ou non négatif.","Il a marqué un but.",
        "Il prend le train, pardon le but.","Viens en train, pardon en butin.")){
      VoiceEdits.Result r=VoiceEdits.parse(raw,Collections.emptyList(),true);
      assertFalse(r.pending);assertEquals(raw,r.text);
    }
  }
}
