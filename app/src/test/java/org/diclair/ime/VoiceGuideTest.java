package org.diclair.ime;

import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceGuideTest {
  @Test public void allDisplayedExamples(){
    assertEquals(12,VoiceGuide.ENTRIES.size());
    for(VoiceGuide.Entry item:VoiceGuide.ENTRIES){
      VoiceEdits.Result r=VoiceEdits.parse(VoiceSpelling.parse(item.example).text,Collections.emptyList());
      assertFalse(item.action,r.pending);
      assertEquals(item.action,item.result,r.text);
      assertTrue(item.action,item.example.toLowerCase(java.util.Locale.FRANCE)
          .contains(item.phrase.toLowerCase(java.util.Locale.FRANCE)));
      assertEquals(item.action,item.phrase.startsWith("Clavier"),r.finish);
    }
  }
  @Test public void alternativesForRepeatedWords(){
    String input="Un sac bleu. Un bol bleu. Un mur bleu. Un fil bleu. Remplace bleu par rouge. ";
    String[] choices={"la première","la deuxième","la troisième","la quatrième","la dernière",
        "ignore la correction","garde le texte"};
    for(int i=0;i<choices.length;i++){
      VoiceEdits.Result r=VoiceEdits.parse(input+choices[i]+".",Collections.emptyList());
      assertFalse(choices[i],r.pending);
      assertEquals(choices[i],i>=5?0:Math.min(i+1,4),(int)r.resolved.get(0));
    }
    assertEquals("Je pars lundi.",VoiceEdits.parse("Je pars lundi, je corrige, mardi. Annule la modification.",Collections.emptyList()).text);
  }
}
