// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

final class SelfSpeechRules {
  static boolean allowed(boolean enabled, boolean active, boolean muted, boolean screenReader) {
    return enabled && active && !muted && !screenReader;
  }

  static boolean isLetter(String s) {
    return s != null
        && !s.isEmpty()
        && s.codePointCount(0, s.length()) == 1
        && Character.isLetter(s.codePointAt(0));
  }

  static String family(String lang) {
    if ("tgk".equals(lang)) return "tg";
    if ("rus".equals(lang)) return "ru";
    if ("eng".equals(lang)) return "en";
    if ("fas".equals(lang) || "per".equals(lang)) return "fa";
    return lang;
  }

  static String locale(String lang) {
    return "fa".equals(lang) ? "fa-IR" : "ru".equals(lang) ? "ru-RU" : "en".equals(lang) ? "en-US" : "tg-TJ";
  }

  static float rate(String value) {
    return "80".equals(value) ? .8f : "125".equals(value) ? 1.25f : 1f;
  }
}
