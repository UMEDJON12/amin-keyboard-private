// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.content.*;
import android.content.pm.*;
import android.speech.tts.TextToSpeech;
import java.util.*;

final class SpeechEngines {
  static final class Entry {
    final String id, label;

    Entry(String id, String label) {
      this.id = id;
      this.label = label;
    }
  }

  static List<Entry> list(Context c) {
    ArrayList<Entry> out = new ArrayList<Entry>();
    out.add(new Entry("system", Ui.t(c, "Системный по умолчанию", "Системавии пешфарз")));
    HashSet<String> seen = new HashSet<String>();
    try {
      for (ResolveInfo info :
          c.getPackageManager()
              .queryIntentServices(new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)) {
        if (info.serviceInfo == null) continue;
        String id = info.serviceInfo.packageName;
        if (seen.add(id))
          out.add(new Entry(id, String.valueOf(info.loadLabel(c.getPackageManager()))));
      }
    } catch (RuntimeException e) {
      Diagnostics.error(c, "tts_engine_list_failed", e);
    }
    return out;
  }

  static String[] ids(Context c) {
    List<Entry> entries = list(c);
    String[] out = new String[entries.size()];
    for (int i = 0; i < out.length; i++) out[i] = entries.get(i).id;
    return out;
  }

  static String[] labels(Context c) {
    List<Entry> entries = list(c);
    String[] out = new String[entries.size()];
    for (int i = 0; i < out.length; i++) out[i] = entries.get(i).label;
    return out;
  }
}
