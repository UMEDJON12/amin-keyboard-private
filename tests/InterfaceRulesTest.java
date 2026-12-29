package com.amin.keyboard;

import java.util.*;

public final class InterfaceRulesTest {
  static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
  public static void main(String[] args) {
    Set<String> ids = new HashSet<String>(Arrays.asList(SettingsSections.IDS));
    check(ids.size() == 8, "eight separate settings sections");
    for (String id : SettingsSections.IDS) {
      check(SettingsSections.valid(id).equals(id), "saved section restore");
      check(!SettingsSections.title(id, false).isEmpty() && !SettingsSections.title(id, true).isEmpty(), "bilingual tab");
    }
    check(SettingsSections.valid("unknown").equals("keyboard"), "unknown deep link fallback");
    check(SettingsSections.valid(null).equals("keyboard"), "null deep link fallback");
    for (boolean enabled : new boolean[] {false,true})
      for (boolean active : new boolean[] {false,true})
        for (boolean muted : new boolean[] {false,true})
          for (boolean reader : new boolean[] {false,true}) {
            boolean allowed = SelfSpeechRules.allowed(enabled, active, muted, reader);
            if (reader || muted || !active || !enabled) check(!allowed, "letter speech must be suppressed");
            else check(allowed, "letter speech should run");
          }
    for (String text : new String[] {"ғ","ё","ӯ","ӣ","қ","ҳ","ҷ","И","Ӣ","А","z","Z","й"})
      check(SelfSpeechRules.isLetter(text), "missing spoken letter " + text);
    for (String text : new String[] {"", "hello", " ", "7", "?", "😂", "аа", "a\n"})
      check(!SelfSpeechRules.isLetter(text), "non-letter or pasted text spoken " + text);
    check(!SelfSpeechRules.isLetter(null), "null text");
    check(SelfSpeechRules.family("tgk").equals("tg"), "ISO3 Tajik voice");
    check(SelfSpeechRules.family("rus").equals("ru"), "ISO3 Russian voice");
    check(SelfSpeechRules.locale("tg").equals("tg-TJ"), "Tajik voice locale");
    check(SelfSpeechRules.rate("80") == .8f && SelfSpeechRules.rate("125") == 1.25f, "speech rate choices");
    System.out.println("PASS: eight bilingual sections, restore and deep links, screen-reader/microphone/disabled/hidden suppression, letter-only feedback, ISO3 voices and rate");
  }
}
