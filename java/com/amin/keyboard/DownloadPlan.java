// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import java.util.*;

final class DownloadPlan {
  static int[] all() {
    int[] a = new int[VoiceCatalog.MODEL_IDS.length - 1];
    int n = 0;
    for (int i = 0; i < VoiceCatalog.MODEL_IDS.length; i++) if (i != VoiceCatalog.VAD) a[n++] = i;
    return a;
  }

  static int[] unique(int[] input) {
    LinkedHashSet<Integer> set = new LinkedHashSet<Integer>();
    if (input != null)
      for (int id : input)
        if (id >= 0 && id < VoiceCatalog.MODEL_IDS.length && id != VoiceCatalog.VAD) set.add(id);
    int[] out = new int[set.size()];
    int i = 0;
    for (Integer id : set) out[i++] = id;
    return out;
  }

  static int[] decode(String text) {
    ArrayList<Integer> ids = new ArrayList<Integer>();
    if (text != null)
      for (String part : text.split(","))
        try {
          ids.add(Integer.parseInt(part));
        } catch (NumberFormatException ignored) {
        }
    int[] a = new int[ids.size()];
    for (int i = 0; i < a.length; i++) a[i] = ids.get(i);
    return unique(a);
  }

  static String encode(int[] ids) {
    StringBuilder s = new StringBuilder();
    for (int id : unique(ids)) {
      if (s.length() > 0) s.append(',');
      s.append(id);
    }
    return s.toString();
  }

  static long remaining(int[] ids, boolean[] installed, long[] partial) {
    int[] chosen = unique(ids);
    if (chosen.length == 0) return 0;
    long bytes = installed[VoiceCatalog.VAD] ? 0 : left(VoiceCatalog.VAD, partial);
    for (int id : chosen) if (!installed[id]) bytes += left(id, partial);
    return bytes;
  }

  private static long left(int id, long[] partial) {
    long have = partial[id];
    if (have < 0 || have > VoiceCatalog.SIZES[id]) have = 0;
    return VoiceCatalog.SIZES[id] - have;
  }
}
