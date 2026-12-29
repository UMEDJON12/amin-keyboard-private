// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 AMIN JON

package com.amin.keyboard;

import android.content.*;
import android.media.*;
import android.os.*;
import java.util.*;

/** Plays key cues and haptics on a dedicated background thread so UI/commitText is never blocked. */
final class Sounds {
  private final Context c;
  private final SoundPool pool;
  private final Map<String, Integer> ids = new HashMap<String, Integer>();
  private final Set<Integer> ready = Collections.synchronizedSet(new HashSet<Integer>());
  private final HandlerThread workerThread;
  private final Handler worker;
  private volatile boolean released;

  Sounds(Context c) {
    this.c = c.getApplicationContext();
    workerThread = new HandlerThread("AminFeedback", android.os.Process.THREAD_PRIORITY_AUDIO);
    workerThread.start();
    worker = new Handler(workerThread.getLooper());
    pool =
        new SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
            .build();
    pool.setOnLoadCompleteListener(
        (p, id, status) -> {
          if (status == 0) ready.add(id);
        });
    for (String s :
        new String[] {
          "click", "modern", "delete", "modifier", "open", "close", "voice_start", "voice_stop"
        })
      try (android.content.res.AssetFileDescriptor fd =
          c.getAssets().openFd("sounds/" + s + ".wav")) {
        ids.put(s, pool.load(fd, 1));
      } catch (Exception ignored) {
      }
  }

  void play(String s) {
    play(s, false);
  }

  void preview(String s) {
    if (s.equals("click") && ModelStore.saved(c, "theme", "classic").equals("modern")) s = "modern";
    play(s, true);
  }

  private void play(String s, boolean preview) {
    if (released) return;
    worker.post(
        () -> {
          if (released) return;
          boolean window = s.equals("open") || s.equals("close");
          String preference =
              s.startsWith("voice_") ? "voice_sounds" : window ? "window_sounds" : "key_sounds";
          if (!preview && !ModelStore.option(c, preference, true)) return;
          AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
          if (a == null || a.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
          Integer id = ids.get(s);
          if (id != null && ready.contains(id)) {
            float v = ModelStore.number(c, "volume", 35) / 100f;
            if (v > 0f) pool.play(id, v, v, 1, 0, 1);
          }
        });
  }

  void key(String kind) {
    if (kind.equals("click") && ModelStore.saved(c, "theme", "classic").equals("modern"))
      kind = "modern";
    play(kind);
  }

  void touch(boolean letter) {
    if (released || !ModelStore.option(c, "vibration", false)) return;
    worker.post(
        () -> {
          if (released) return;
          try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            int length = Math.max(5, Math.min(60, ModelStore.number(c, "vibration_ms", 12)));
            boolean twice = !letter && ModelStore.option(c, "key_patterns", true);
            v.vibrate(
                twice
                    ? VibrationEffect.createWaveform(new long[] {0, length, 32, length}, -1)
                    : VibrationEffect.createOneShot(length, VibrationEffect.DEFAULT_AMPLITUDE));
          } catch (RuntimeException e) {
            Diagnostics.error(c, "touch_vibration_failed", e);
          }
        });
  }

  void edge() {
    if (released || !ModelStore.option(c, "edge_vibrate", true)) return;
    worker.post(
        () -> {
          if (released) return;
          try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator())
              v.vibrate(VibrationEffect.createWaveform(new long[] {0, 22, 32, 12}, -1));
          } catch (RuntimeException e) {
            Diagnostics.error(c, "gesture_vibration_failed", e);
          }
        });
  }

  void voice(boolean start) {
    play(start ? "voice_start" : "voice_stop");
    if (released || !ModelStore.option(c, "voice_vibration", true)) return;
    worker.post(
        () -> {
          if (released) return;
          try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator())
              v.vibrate(
                  VibrationEffect.createWaveform(
                      start ? new long[] {0, 35} : new long[] {0, 25, 70, 25}, -1));
          } catch (RuntimeException ignored) {
          }
        });
  }

  void release() {
    released = true;
    worker.removeCallbacksAndMessages(null);
    worker.post(
        () -> {
          try {
            pool.release();
          } catch (RuntimeException ignored) {
          }
          workerThread.quitSafely();
        });
  }
}
