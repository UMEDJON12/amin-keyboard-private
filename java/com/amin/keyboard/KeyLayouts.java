// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import java.util.ArrayList;

final class KeyLayouts {
  static final String TAJIK_SPECIAL = "ғёӯқҷӣҳ";

  /** Exact 3-row Gboard 18.0.3 layouts (no 7-per-row large mode). */
  static String[] letters(String lang) {
    return letters(lang, "gboard");
  }

  static String[] letters(String lang, String tgVariant) {
    if ("tg".equals(lang)) {
      if ("full".equals(tgVariant)) {
        // All 35 Tajik letters directly accessible: ӯ next to у, ё between к and е, ғ between н and г.
        return new String[] {"йқуӯкёенғгшҳзхъ", "фҷвапролджэ", "ячсмитӣбю"};
      }
      return new String[] {"йқукенгшҳзхъ", "фҷвапролджэ", "ячсмитӣбю"};
    }
    if ("ru".equals(lang)) return new String[] {"йцукенгшщзхъ", "фывапролджэ", "ячсмитьбюё"};
    if ("fa".equals(lang)) return new String[] {"ضصثقفغعهخحجچ", "شسیبلاتنمکگ", "ظطزرذدئوپژآ"};
    return new String[] {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
  }

  static String next(String code) {
    return "tg".equals(code) ? "ru" : "ru".equals(code) ? "en" : "en".equals(code) ? "fa" : "tg";
  }

  static String title(String code) {
    return "fa".equals(code) ? "فارسی" : VoiceCatalog.name(code);
  }

  static String digit(String code, int i) {
    return String.valueOf((char) (("fa".equals(code) ? '۰' : '0') + i % 10));
  }

  static String[] symbols(boolean more) {
    // Exact Gboard symbol layouts matching user's screenshots (02:05 and 02:13), with $ replacing duplicate €.
    return more
        ? new String[] {"~`|•√π÷×§Δ", "£¢$¥^°={}\\", "%©®™✓[]"}
        : new String[] {"1234567890", "@#€_&-+()/", "*\"':;!?"};
  }

  static final String[] QUICK_EMOJIS = {"😀", "😂", "😍", "😢", "😭", "😡", "👍", "🙏", "❤️"};

  /**
   * Secondary characters shown on long-press / flick-down.
   * For Tajik, matches Gboard 18.0.3 xml_7f1711f7.xml exactly.
   */
  static String[] longPress(
      String lang, String ch, int rowIndex, int colIndex, boolean digits, boolean symbols) {
    if (ch == null || ch.isEmpty()) return new String[0];
    String lower = ch.toLowerCase(java.util.Locale.ROOT);
    boolean upper = !ch.equals(lower);
    ArrayList<String> out = new ArrayList<String>();

    // Exact Gboard 18.0.3 Tajik key alternatives
    if ("tg".equals(lang)) {
      switch (lower) {
        case "қ": add(out, upper, "ц"); break;
        case "у": add(out, upper, "ӯ"); break;
        case "к": add(out, upper, "қ"); break;
        case "е": add(out, upper, "ё"); break;
        case "г": add(out, upper, "ғ"); break;
        case "ҳ": add(out, upper, "щ"); break;
        case "х": add(out, upper, "ҳ"); break;
        case "ҷ": add(out, upper, "ы"); break;
        case "ч": add(out, upper, "ҷ"); break;
        case "и": add(out, upper, "ӣ"); break;
        case "ӣ": add(out, upper, "ь"); break;
        case "ъ": add(out, upper, "ь"); break;
        default: break;
      }
    } else if ("ru".equals(lang)) {
      switch (lower) {
        case "е": add(out, upper, "ё"); break;
        case "ь": add(out, upper, "ъ"); break;
        case "ъ": add(out, upper, "ь"); break;
        case "ш": add(out, upper, "щ"); break;
        case "и": add(out, upper, "й"); break;
        default: break;
      }
    } else if ("fa".equals(lang)) {
      switch (lower) {
        case "ا": add(out, false, "آ", "أ", "إ", "ٱ"); break;
        case "و": add(out, false, "ؤ"); break;
        case "ی": add(out, false, "ئ", "ي", "ى"); break;
        case "ه": add(out, false, "ة", "ۀ"); break;
        case "ک": add(out, false, "ك"); break;
        default: break;
      }
    } else {
      switch (lower) {
        case "a": add(out, upper, "à", "á", "â", "ä", "æ"); break;
        case "e": add(out, upper, "è", "é", "ê", "ë"); break;
        case "i": add(out, upper, "ì", "í", "î", "ï"); break;
        case "o": add(out, upper, "ò", "ó", "ô", "ö", "œ"); break;
        case "u": add(out, upper, "ù", "ú", "û", "ü"); break;
        case "n": add(out, upper, "ñ"); break;
        case "c": add(out, upper, "ç"); break;
        case "s": add(out, upper, "ß"); break;
        default: break;
      }
    }

    if (digits && rowIndex == 0 && colIndex >= 0 && colIndex < 10) {
      String d = digit(lang, colIndex + 1);
      if (!out.contains(d)) out.add(d);
    }

    if (symbols) {
      String sym = secondarySymbol(rowIndex, colIndex);
      if (sym != null && !out.contains(sym)) out.add(sym);
    }

    return out.toArray(new String[0]);
  }

  private static String secondarySymbol(int row, int col) {
    if (row == 1) {
      String[] s = {"@", "#", "%", "&", "-", "+", "(", ")", "/", "*"};
      return col >= 0 && col < s.length ? s[col] : null;
    }
    if (row == 2) {
      String[] s = {"*", "\"", "'", ":", ";", "!", "?", "~", "="};
      return col >= 0 && col < s.length ? s[col] : null;
    }
    return null;
  }

  private static void add(ArrayList<String> out, boolean upper, String... chars) {
    for (String c : chars) {
      String v = upper ? c.toUpperCase(java.util.Locale.ROOT) : c;
      if (!out.contains(v)) out.add(v);
    }
  }
}
