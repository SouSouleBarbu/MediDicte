package org.diclair.ime;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class SpeechAudioTest {
  @Test public void speechTailLifecycle(){
    SpeechAudio memory=new SpeechAudio();
    Object field=new Object();
    short[] a=new short[16000*4];Arrays.fill(a,(short)200);
    memory.collect(new Segments.Part(a,0,a.length),2);
    short[] previous=memory.detach();assertEquals(32000,previous.length);
    memory.remember(field,previous,0,15);
    assertTrue(memory.available(field,50));
    assertNull(memory.withContext(new Segments.Part(a,0,a.length),50));
    assertTrue(memory.allow(field,99));
    assertNotNull(memory.withContext(new Segments.Part(a,0,a.length),100));
    assertFalse(memory.available(field,15000));
    assertArrayEquals(new short[32000],previous);
  }
  @Test public void silenceAndOverlap(){
    short[] a=new short[64000];Arrays.fill(a,0,5000,(short)420);Arrays.fill(a,57000,64000,(short)551);
    Segments.Part source=new Segments.Part(a,0,a.length);
    Segments.Part result=SpeechAudio.trim(source);
    assertTrue(result.to<source.to);
    assertEquals(420,result.audio[4900]);assertEquals(551,result.audio[result.to-200]);
    Segments.Part overlap=new Segments.Part(a,1600,a.length);assertSame(overlap,SpeechAudio.trim(overlap));
  }
  @Test public void scoreAccents(){
    SpeechScore score=new SpeechScore("La toux est grasse.","La toux est grâce.");
    assertEquals(1,score.we);assertEquals(4,score.words);
    assertEquals(0,new SpeechScore("Le TEST, 2,5 mg.","Le test 2.5 mg").we);
  }
}
