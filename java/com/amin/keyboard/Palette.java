// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.view.View;

final class Palette {
  final int bg, card, panel, key, accent, text, muted, border, tint, ink;
  final boolean light, contrast;

  static final String[] IDS = {
    "night",
    "black",
    "day",
    "contrast",
    "dynamic",
    "material3_dark",
    "material3_light",
    "google_blue_dark",
    "google_blue_light",
    "blue",
    "blue_grey",
    "teal",
    "green",
    "deep_purple",
    "brown",
    "red",
    "pink",
    "sand",
    "cyan"
  };

  static final Palette BLACK =
      new Palette(
          0xff000000,
          0xff0a0a0a,
          0xff141414,
          0xff111111,
          0xff8ab4f8,
          0xffffffff,
          0xffb8b8b8,
          0xff2c2c2c,
          0xff162942,
          0xff071d3a,
          false,
          false);

  static final Palette[] ALL = {
    // night (dark grey)
    new Palette(
        0xff191a1d, 0xff232529, 0xff414449, 0xff35373b, 0xffa8c8ff, 0xfff4f5f7, 0xffc2c7d0,
        0xff535964, 0xff263e61, 0xff0c2e59, false, false),
    // black (pure OLED black)
    BLACK,
    // day (light)
    new Palette(
        0xffedf2fa, 0xffffffff, 0xffdce7f8, 0xffffffff, 0xff204fc4, 0xff111e35, 0xff415572,
        0xff92a9cb, 0xffd9e7ff, 0xffffffff, true, false),
    // contrast
    new Palette(
        0xff000000, 0xff090909, 0xff101010, 0xff000000, 0xffffda40, 0xffffffff, 0xffeeeeee,
        0xffe6e6e6, 0xff302800, 0xff000000, false, true),
    // dynamic placeholder (resolved dynamically on Android 12+)
    new Palette(
        0xff1c1f24, 0xff252930, 0xff363d47, 0xff2f353e, 0xff8ab4f8, 0xfff1f3f4, 0xffbdc1c6,
        0xff4a525e, 0xff253b5a, 0xff082342, false, false),
    // material3_dark
    new Palette(
        0xff131314, 0xff1e1f20, 0xff2d2f31, 0xff282a2c, 0xffa8c7fa, 0xffe3e3e3, 0xffc4c7c5,
        0xff444746, 0xff004a77, 0xff062e6f, false, false),
    // material3_light
    new Palette(
        0xfff0f4f9, 0xffffffff, 0xffd3e3fd, 0xffffffff, 0xff0b57d0, 0xff1f1f1f, 0xff444746,
        0xffc4c7c5, 0xffc2e7ff, 0xffffffff, true, false),
    // google_blue_dark
    new Palette(
        0xff161b22, 0xff1f2630, 0xff2b3648, 0xff243040, 0xff7cacf8, 0xffedf2fa, 0xffb3c2d8,
        0xff3c4d66, 0xff1a3c6e, 0xff08224a, false, false),
    // google_blue_light
    new Palette(
        0xffe8f0fe, 0xffffffff, 0xffd2e3fc, 0xffffffff, 0xff1a73e8, 0xff174ea6, 0xff446188,
        0xffaecbfa, 0xffc5dcfb, 0xffffffff, true, false),
    // blue
    new Palette(
        0xff0f2744, 0xff163459, 0xff214878, 0xff1c3e68, 0xff73b3ff, 0xfff0f7ff, 0xffb8d4f4,
        0xff366094, 0xff174f8a, 0xff07213e, false, false),
    // blue_grey
    new Palette(
        0xff263238, 0xff2f3e46, 0xff455a64, 0xff37474f, 0xff80cbc4, 0xffeceff1, 0xffb0bec5,
        0xff546e7a, 0xff1e4c4a, 0xff08201f, false, false),
    // teal
    new Palette(
        0xff002b2a, 0xff063837, 0xff0e4d4b, 0xff0b403e, 0xff64ffda, 0xffe0f7f4, 0xff9ad1ca,
        0xff266d6a, 0xff0b5954, 0xff00201f, false, false),
    // green
    new Palette(
        0xff102819, 0xff173623, 0xff234c33, 0xff1d402b, 0xff81c995, 0xffe8f5e9, 0xffa8cfb2,
        0xff376649, 0xff1e5631, 0xff082411, false, false),
    // deep_purple
    new Palette(
        0xff1f1633, 0xff2a1e45, 0xff3c2c61, 0xff322452, 0xffcfbcff, 0xfff3efff, 0xffc6b8e8,
        0xff544080, 0xff492c85, 0xff1c0c40, false, false),
    // brown
    new Palette(
        0xff231915, 0xff2e211c, 0xff433129, 0xff382922, 0xffffb784, 0xfff5ece7, 0xffccb8ad,
        0xff5e463b, 0xff5a3520, 0xff291306, false, false),
    // red
    new Palette(
        0xff2e1216, 0xff3b181d, 0xff54242b, 0xff451d23, 0xffff8a80, 0xffffebee, 0xffe6b3b8,
        0xff75353e, 0xff702029, 0xff2b070b, false, false),
    // pink
    new Palette(
        0xff2e1323, 0xff3b192d, 0xff522540, 0xff451f36, 0xffffa6c9, 0xfffce4ec, 0xffe0b2c5,
        0xff733658, 0xff6e214d, 0xff2b071c, false, false),
    // sand
    new Palette(
        0xfff4efe6, 0xfffffdf8, 0xffe6dcc8, 0xfffffbf3, 0xff8c5a18, 0xff2e261d, 0xff665848,
        0xffc9baa0, 0xffeddab8, 0xffffffff, true, false),
    // cyan
    new Palette(
        0xff0a2933, 0xff0f3642, 0xff184c5c, 0xff13404e, 0xff64d8f2, 0xffe0f7fa, 0xff9ecbd4,
        0xff28687a, 0xff10566b, 0xff042029, false, false)
  };

  Palette(
      int bg,
      int card,
      int panel,
      int key,
      int accent,
      int text,
      int muted,
      int border,
      int tint,
      int ink,
      boolean light,
      boolean contrast) {
    this.bg = bg;
    this.card = card;
    this.panel = panel;
    this.key = key;
    this.accent = accent;
    this.text = text;
    this.muted = muted;
    this.border = border;
    this.tint = tint;
    this.ink = ink;
    this.light = light;
    this.contrast = contrast;
  }

  static int index(Context c) {
    String id = ModelStore.saved(c, "visual_theme", "black");
    for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
    return 0;
  }

  static boolean batterySaverActive(Context c) {
    if (!ModelStore.option(c, "battery_saver_black", false)) return false;
    try {
      PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
      return pm != null && pm.isPowerSaveMode();
    } catch (RuntimeException ignored) {
      return false;
    }
  }

  static Palette of(Context c) {
    if (batterySaverActive(c)) return BLACK;
    int idx = index(c);
    if ("dynamic".equals(IDS[idx])) return dynamicOf(c);
    return ALL[idx];
  }

  private static Palette dynamicOf(Context c) {
    if (Build.VERSION.SDK_INT >= 31) {
      try {
        int mode = c.getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
          int bg = c.getColor(android.R.color.system_neutral1_900);
          int card = c.getColor(android.R.color.system_neutral1_800);
          int key = c.getColor(android.R.color.system_neutral2_800);
          int panel = c.getColor(android.R.color.system_neutral2_700);
          int accent = c.getColor(android.R.color.system_accent1_200);
          int text = c.getColor(android.R.color.system_neutral1_50);
          int muted = c.getColor(android.R.color.system_neutral2_200);
          int border = c.getColor(android.R.color.system_neutral2_600);
          int tint = c.getColor(android.R.color.system_accent1_700);
          int ink = c.getColor(android.R.color.system_accent1_900);
          return new Palette(bg, card, panel, key, accent, text, muted, border, tint, ink, false, false);
        } else {
          int bg = c.getColor(android.R.color.system_neutral1_50);
          int card = 0xffffffff;
          int key = 0xffffffff;
          int panel = c.getColor(android.R.color.system_neutral2_100);
          int accent = c.getColor(android.R.color.system_accent1_600);
          int text = c.getColor(android.R.color.system_neutral1_900);
          int muted = c.getColor(android.R.color.system_neutral2_600);
          int border = c.getColor(android.R.color.system_neutral2_300);
          int tint = c.getColor(android.R.color.system_accent1_100);
          return new Palette(bg, card, panel, key, accent, text, muted, border, tint, 0xffffffff, true, false);
        }
      } catch (RuntimeException ignored) {
      }
    }
    return ALL[4];
  }

  static String[] labels(Context c) {
    return Ui.tj(c)
        ? new String[] {
          "Шаб (хокистарии тира)",
          "Сиёҳи холис (AMOLED)",
          "Рӯз",
          "Контрасти баланд",
          "Динамикӣ (ранги обои)",
          "Material 3 — тира",
          "Material 3 — равшан",
          "Google Blue — тира",
          "Google Blue — равшан",
          "Кабуд",
          "Кабуду хокистарӣ",
          "Фирӯзаӣ (Teal)",
          "Сабз",
          "Бунафши тира",
          "Қаҳваранг",
          "Сурх",
          "Гулобӣ",
          "Регӣ (Sand)",
          "Осмонӣ (Cyan)"
        }
        : new String[] {
          "Ночь (тёмно-серая)",
          "Чисто чёрная (AMOLED)",
          "День",
          "Высокий контраст",
          "Динамическая (цвета обоев)",
          "Material 3 — тёмная",
          "Material 3 — светлая",
          "Google Blue — тёмная",
          "Google Blue — светлая",
          "Синяя",
          "Серо-синяя",
          "Бирюзовая (Teal)",
          "Зелёная",
          "Тёмно-фиолетовая",
          "Коричневая",
          "Красная",
          "Розовая",
          "Песочная (Sand)",
          "Голубая (Cyan)"
        };
  }

  static boolean borders(Context c) {
    return ModelStore.option(c, "key_borders", true);
  }

  static void bars(Activity a) {
    Palette p = of(a);
    a.getWindow().setStatusBarColor(p.bg);
    a.getWindow().setNavigationBarColor(p.bg);
    View decor = a.getWindow().getDecorView();
    int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    decor.setSystemUiVisibility((decor.getSystemUiVisibility() & ~mask) | (p.light ? mask : 0));
  }

  static int gap(Context c) {
    String sp = ModelStore.saved(c, "key_spacing", "normal");
    if ("max".equals(sp)) return 6;
    if ("large".equals(sp)) return 4;
    if ("wide".equals(sp)) return 2;
    return 1;
  }

  static int radius(Context c) {
    return "flat".equals(ModelStore.saved(c, "key_shape", "soft")) ? 3 : 7;
  }

  static float fontScale(Context c) {
    try {
      int pct = Integer.parseInt(ModelStore.saved(c, "key_font_scale", "100"));
      return Math.max(0.8f, Math.min(1.75f, pct / 100f));
    } catch (Exception e) {
      return 1f;
    }
  }
}
