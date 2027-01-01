package org.diclair.ime;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Single producer. Keep a rolling window, hand off immutable slices to the inference thread, and
 * never stop the recorder at a slice boundary. Offsets are PCM samples.
 */
final class Segments implements AutoCloseable {
  static final int RATE = Engine.RATE;
  static final int FRAME = RATE / 50; // 20 ms power measurement
  static final int STEP = 4 * FRAME; // 80 ms per encoder frame
  static final int WINDOW = 24 * RATE;
  static final int CONTEXT = 16 * STEP;
  private static final int PAUSE = 20 * FRAME;
  private static final int FIRST_PAUSE = 12 * RATE;
  private final int firstPause,pause;

  static final class Part {
    final short[] audio;
    // Only this interval belongs to the transcript. The rest is acoustic context.
    final int from, to;

    Part(short[] audio, int from, int to) {
      this.audio = audio;
      this.from = from;
      this.to = to;
    }

    void erase() {
      Arrays.fill(audio, (short) 0);
    }
  }

  private final Consumer<Part> sink;
  private final short[] window = new short[WINDOW];
  private int size, from, quiet;
  private long total;

  Segments(Consumer<Part> sink) {
    this(sink,false);
  }
  Segments(Consumer<Part> sink,boolean commands) {
    this.sink = sink;
    firstPause=commands?RATE:FIRST_PAUSE;
    pause=commands?30*FRAME:PAUSE;
  }

  long samples() {
    return total;
  }

  void accept(short[] input, int count) {
    if (count < 0 || count > input.length) throw new IllegalArgumentException();
    for (int p = 0; p < count; ) {
      int n = Math.min(count - p, FRAME - size % FRAME);
      System.arraycopy(input, p, window, size, n);
      size += n;
      p += n;
      total += n;
      if (size % FRAME != 0) continue;
      quiet = energy(size - FRAME, size) < FRAME * 130L * 130 ? quiet + FRAME : 0;
      if (size - from >= firstPause && quiet >= pause) {
        emit(size - pause / 2, 0);
      } else if (size == WINDOW) {
        // In noise, or with uninterrupted speech, look for a local minimum
        // on an encoder frame boundary and give both windows context.
        int best = WINDOW - CONTEXT;
        long min = Long.MAX_VALUE;
        for (int at = best; at >= 18 * RATE; at -= STEP) {
          long power = energy(at - 4 * FRAME, at + 4 * FRAME);
          if (power < min) {
            min = power;
            best = at;
          }
        }
        emit(best, min < 8L * FRAME * 110 * 110 ? 0 : CONTEXT);
      }
    }
  }

  private long energy(int first, int end) {
    long sum = 0;
    for (int i = first; i < end; i++) sum += (long) window[i] * window[i];
    return sum;
  }

  private void emit(int split, int overlap) {
    Part part = new Part(Arrays.copyOf(window, split + overlap), from, split);
    int shift = split - overlap;
    int left = size - shift;
    System.arraycopy(window, shift, window, 0, left);
    Arrays.fill(window, left, size, (short) 0);
    size = left;
    from = overlap;
    quiet = Math.min(size, quiet);
    sink.accept(part);
  }

  void finish() {
    if (size > from) emit(size, 0);
  }

  @Override
  public void close() {
    Arrays.fill(window, (short) 0);
    size = from = quiet = 0;
  }
}
