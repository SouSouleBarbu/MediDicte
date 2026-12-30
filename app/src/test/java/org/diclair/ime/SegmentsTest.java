package org.diclair.ime;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public class SegmentsTest {
  @Test
  public void tenMinutesOfContinuousSpeechHaveNoMissingOrRepeatedSamples() {
    long total = 600L * Engine.RATE + 37;
    long[] position = {0};
    int[] count = {0};
    try (Segments stream =
        new Segments(
            part -> {
              assertTrue(part.audio.length <= Segments.WINDOW);
              assertTrue(part.to > part.from);
              if (count[0]++ > 0) assertEquals(Segments.CONTEXT, part.from);
              for (int i = part.from; i < part.to; i++) {
                assertEquals(sample(position[0]++), part.audio[i]);
              }
              part.erase();
              assertEquals(0, part.audio[0]);
            })) {
      short[] buf = new short[797];
      for (long i = 0; i < total; ) {
        int n = (int) Math.min(buf.length, total - i);
        for (int p = 0; p < n; p++) buf[p] = sample(i++);
        stream.accept(buf, n);
      }
      stream.finish();
      stream.finish();
      assertEquals(total, stream.samples());
    }
    assertTrue(count[0] > 25);
    assertEquals(total, position[0]);
  }

  private short sample(long i) {
    return (short) (400 + (i * 29L) % 2053);
  }

  @Test
  public void choosesPauseAndDrainsLastWord() {
    List<Segments.Part> output = new ArrayList<>();
    short[] speech = new short[14 * Engine.RATE];
    Arrays.fill(speech, (short) 500);
    try (Segments stream = new Segments(output::add)) {
      stream.accept(speech, speech.length);
      assertTrue(output.isEmpty());
      stream.accept(new short[8000], 8000);
      assertEquals(1, output.size());
      stream.accept(speech, 7000);
      stream.finish();
    }
    assertEquals(2, output.size());
    assertEquals(14 * Engine.RATE + 3200, output.get(0).to);
    assertEquals(0, output.get(1).from);
    assertEquals(4800 + 7000, output.get(1).audio.length);
    assertEquals(500, output.get(1).audio[11799]);
  }

  @Test
  public void aPauseDoesNotTerminateAnObservation() {
    int[] voiced = {0};
    short[] sentence = new short[5 * Engine.RATE];
    Arrays.fill(sentence, (short) 700);
    try (Segments stream =
        new Segments(
            p -> {
              if (Engine.audible(p.audio, p.audio.length)) voiced[0]++;
            })) {
      stream.accept(sentence, sentence.length);
      stream.accept(new short[55 * Engine.RATE], 55 * Engine.RATE);
      stream.accept(sentence, sentence.length);
      stream.finish();
      assertEquals(65L * Engine.RATE, stream.samples());
    }
    assertEquals(2, voiced[0]);
  }

  @Test
  public void overlapRetainsWholeWordsAndRealRepetitions() {
    Engine.Words a = new Engine.Words(0, 100 * Segments.STEP);
    Engine.Words b = new Engine.Words(16 * Segments.STEP, Integer.MAX_VALUE);
    for (int delta : new int[] {0, 84}) {
      Engine.Words w = delta == 0 ? a : b;
      w.add("▁très", 90 - delta);
      w.add("▁très", 94 - delta);
      w.add("▁pro", 99 - delta);
      w.add("fond", 101 - delta);
      w.add("e.", 102 - delta);
    }
    assertEquals("très très", a.finish());
    assertEquals("profonde.", b.finish());
  }

  @Test
  public void clockRollsOver() {
    assertEquals("●  00:59", DictationService.elapsed(59L * Engine.RATE));
    assertEquals("●  01:00", DictationService.elapsed(60L * Engine.RATE));
    assertEquals("●  12:05", DictationService.elapsed(725L * Engine.RATE));
  }
}
