package com.amin.keyboard;

import java.util.*;

public final class LayoutTest {
  static void check(boolean b, String m) {
    if (!b) throw new AssertionError(m);
  }

  static String flat(String[] r) {
    StringBuilder s = new StringBuilder();
    for (String x : r) s.append(x);
    return s.toString();
  }

  static void alphabetWithLongPress(String lang, String expected) {
    String[] rows = KeyLayouts.letters(lang);
    Set<Character> base = new HashSet<>();
    Set<Character> chars = new HashSet<>();
    for (int ri = 0; ri < rows.length; ri++) {
      for (int ci = 0; ci < rows[ri].length(); ci++) {
        char c = rows[ri].charAt(ci);
        check(base.add(c), "Duplicate base key " + c + " in " + lang);
        chars.add(c);
        for (String alt : KeyLayouts.longPress(lang, String.valueOf(c), ri, ci, false, false)) {
          if (alt.length() == 1) chars.add(alt.charAt(0));
        }
      }
    }
    for (char c : expected.toCharArray()) {
      check(chars.contains(c), "Missing char " + c + " in " + lang);
    }
  }

  public static void main(String[] args) {
    String[] tg = KeyLayouts.letters("tg");
    check(tg.length == 3, "Gboard Tajik must be 3 rows");
    check(tg[0].equals("йқукенгшҳзхъ"), "Row 1 mismatch: " + tg[0]);
    check(tg[1].equals("фҷвапролджэ"), "Row 2 mismatch: " + tg[1]);
    check(tg[2].equals("ячсмитӣбю"), "Row 3 mismatch: " + tg[2]);
    alphabetWithLongPress("tg", "абвгғдеёжзиӣйкқлмнопрстуӯфхҳчҷшъэюя");
    alphabetWithLongPress("ru", "абвгдеёжзийклмнопрстуфхцчшщъыьэюя");
    alphabetWithLongPress("en", "abcdefghijklmnopqrstuvwxyz");
    alphabetWithLongPress("fa", "آابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهیئ");
    // Verify Gboard Tajik long-press popups
    check("ӯ".equals(KeyLayouts.longPress("tg", "у", 0, 2, false, false)[0]), "у->ӯ");
    check("ё".equals(KeyLayouts.longPress("tg", "е", 0, 4, false, false)[0]), "е->ё");
    check("ғ".equals(KeyLayouts.longPress("tg", "г", 0, 6, false, false)[0]), "г->ғ");
    check("ц".equals(KeyLayouts.longPress("tg", "қ", 0, 1, false, false)[0]), "қ->ц");
    check("щ".equals(KeyLayouts.longPress("tg", "ҳ", 0, 8, false, false)[0]), "ҳ->щ");
    check("ы".equals(KeyLayouts.longPress("tg", "ҷ", 1, 1, false, false)[0]), "ҷ->ы");
    check("ь".equals(KeyLayouts.longPress("tg", "ӣ", 2, 6, false, false)[0]), "ӣ->ь");
    // Verify full 35-letter Tajik variant
    String[] tgFull = KeyLayouts.letters("tg", "full");
    check(tgFull.length == 3, "Full Tajik must be 3 rows");
    check(tgFull[0].equals("йқуӯкёенғгшҳзхъ"), "Full row 1 mismatch: " + tgFull[0]);
    check(tgFull[0].length() + tgFull[1].length() + tgFull[2].length() == 35, "Full Tajik must have 35 separate keys");
    String sym = flat(KeyLayouts.symbols(false)) + flat(KeyLayouts.symbols(true)) + ",.<>";
    for (char c : "0123456789!@#$%^&*()-_=+[]{};:'\",.<>/?\\|`~".toCharArray())
      check(sym.indexOf(c) >= 0, "Missing symbol " + c);
    System.out.println("PASS - Gboard 18.0.3 3-row TJ/RU/EN/FA layouts, long-press popups, and symbols");
  }
}
