// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

/** Audio-level endpoint, separate from ASR. Counts captured PCM, never model processing time. */
final class VoiceEndpoint {
  private static final int RATE = 16000, FRAME = 320;
  private final int pauseSamples;
  private long total, quiet, active;
  private double sum, mean, floor = 70;
  private int count;
  private boolean heard, ended;

  VoiceEndpoint(int seconds) {
    if (seconds != 0 && seconds != 2 && seconds != 3 && seconds != 5)
      throw new IllegalArgumentException("pause");
    pauseSamples = seconds * RATE;
  }

  boolean accept(short[] pcm, int size) {
    if (size < 0 || size > pcm.length) throw new IllegalArgumentException("PCM size");
    if (pauseSamples == 0) return false;
    for (int i = 0; i < size && !ended; i++) {
      double sample = pcm[i];
      sum += sample * sample;
      mean += sample;
      if (++count < FRAME) continue;
      double rms = Math.sqrt(Math.max(0, sum / FRAME - (mean / FRAME) * (mean / FRAME)));
      total += FRAME;
      // Conservative absolute floor plus a slowly adapting background level.
      boolean sound = rms >= Math.max(220, floor * 3);
      if (sound) {
        active += FRAME;
        quiet = 0;
        if (active >= RATE / 5) heard = true;
      } else {
        active = 0;
        quiet += FRAME;
        floor += (rms - floor) * .03;
      }
      sum = mean = 0;
      count = 0;
      ended = heard ? quiet >= pauseSamples : total >= RATE * 10;
    }
    return ended;
  }

  boolean heardSound() {
    return heard;
  }
}
