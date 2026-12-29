// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 AMIN JON

package com.amin.keyboard;

final class NativeAsr {
  static {
    System.loadLibrary("amin_asr");
  }

  static native long open(String model, String vad, String lang);

  static native String push(long handle, short[] pcm, int size);

  static native String finish(long handle);

  static native void close(long handle);
}
