// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Bounded PCM handoff. The capture thread never waits for the recognizer. */
final class VoiceBuffer {
  private final ArrayBlockingQueue<short[]> queue = new ArrayBlockingQueue<short[]>(100);
  private volatile boolean closed;
  private volatile Exception failure;

  void add(short[] pcm, int size) {
    if (closed) throw new IllegalStateException("capture closed");
    short[] copy = java.util.Arrays.copyOf(pcm, size);
    if (!queue.offer(copy))
      throw new IllegalStateException(
          "Распознавание не успевает за записью. Попробуйте более короткую фразу.");
  }

  short[] take() throws InterruptedException {
    return queue.poll(100, TimeUnit.MILLISECONDS);
  }

  void close(Exception error) {
    failure = error;
    closed = true;
  }

  boolean drained() {
    return closed && queue.isEmpty();
  }

  Exception failure() {
    return failure;
  }
}
