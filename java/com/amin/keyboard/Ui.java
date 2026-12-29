// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 AMIN JON

package com.amin.keyboard;

import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.*;
import android.widget.*;

final class Ui {
  static boolean tj(Context c) {
    String v = ModelStore.saved(c, "ui", "auto");
    return v.equals("tg")
        || (v.equals("auto")
            && c.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("tg"));
  }

  static String t(Context c, String ru, String tg) {
    return tj(c) ? tg : ru;
  }

  static int dp(Context c, float x) {
    return (int) (x * c.getResources().getDisplayMetrics().density + .5f);
  }

  static GradientDrawable keySurface(Context c, int color, int stroke) {
    GradientDrawable b = new GradientDrawable();
    b.setColor(color);
    b.setCornerRadius(dp(c, Palette.radius(c)));
    if (stroke != 0) b.setStroke(dp(c, 1), stroke);
    return b;
  }

  static StateListDrawable states(Context c, int normal) {
    return states(c, normal, false);
  }

  private static int blendPressed(int base, boolean light) {
    int r = Color.red(base), g = Color.green(base), b = Color.blue(base);
    if (light) return Color.rgb(Math.max(0, r - 28), Math.max(0, g - 22), Math.max(0, b - 10));
    return Color.rgb(Math.min(255, r + 32), Math.min(255, g + 34), Math.min(255, b + 40));
  }

  static StateListDrawable states(Context c, int normal, boolean pill) {
    Palette p = Palette.of(c);
    StateListDrawable d = new StateListDrawable();
    boolean showBorder = Palette.borders(c) || p.contrast;
    boolean solid = normal == p.accent || normal == 0xffa51e42;
    int border = showBorder && !solid ? p.border : 0;
    int pressed = solid ? normal : (p.contrast ? 0xff424242 : blendPressed(normal, p.light));
    GradientDrawable sp = keySurface(c, pressed, solid ? p.ink : p.accent);
    GradientDrawable sf = keySurface(c, normal, solid ? p.ink : p.accent);
    GradientDrawable sn = keySurface(c, normal, border);
    if (pill && Palette.radius(c) > 3) {
      float pr = dp(c, 36);
      sp.setCornerRadius(pr);
      sf.setCornerRadius(pr);
      sn.setCornerRadius(pr);
    }
    d.addState(new int[] {android.R.attr.state_pressed}, sp);
    d.addState(new int[] {android.R.attr.state_focused}, sf);
    d.addState(new int[] {}, sn);
    return d;
  }

  static ImageButton icon(Context c, String kind, String label) {
    ImageButton v = new ImageButton(c) {
      @Override protected void onMeasure(int w, int h) {
        int available = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        int size = Math.min(available, Math.max(dp(c, 20), Math.min(dp(c, 30), Math.round(available * .66f))));
        int pad = (available - size) / 2;
        if (getPaddingLeft() != pad) setPadding(pad, pad, pad, pad);
        super.onMeasure(w, h);
      }
    };
    v.setImageDrawable(new KeyIcon(kind));
    ((KeyIcon) v.getDrawable()).color(Palette.of(c).text);
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    v.setBackground(states(c, Palette.of(c).panel));
    v.setContentDescription(label);
    v.setFocusable(true);
    v.setSoundEffectsEnabled(false);
    v.setMinimumHeight(dp(c, 48));
    v.setMinimumWidth(dp(c, 48));
    return v;
  }

  static TextView text(Context c, String s, int size) {
    TextView v = new TextView(c);
    v.setText(s);
    v.setTextColor(Palette.of(c).text);
    v.setTextSize(size);
    v.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
    return v;
  }

  static Button button(Context c, String label) {
    Button b = new Button(c);
    b.setText(label);
    b.setTextColor(Palette.of(c).text);
    b.setAllCaps(false);
    b.setTextSize(15);
    b.setMinimumHeight(dp(c, 48));
    b.setMinHeight(dp(c, 48));
    b.setMinWidth(dp(c, 48));
    b.setMinimumWidth(dp(c, 48));
    b.setPadding(dp(c, 6), 0, dp(c, 6), 0);
    b.setBackground(states(c, Palette.of(c).key));
    b.setSoundEffectsEnabled(false);
    b.setContentDescription(label);
    b.setFocusable(true);
    return b;
  }

  static LinearLayout column(Context c) {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(1);
    l.setBackgroundColor(Palette.of(c).bg);
    return l;
  }

  static void add(LinearLayout p, View v) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(
        dp(p.getContext(), 6), dp(p.getContext(), 4), dp(p.getContext(), 6), dp(p.getContext(), 4));
    p.addView(v, lp);
  }

  static void header(Context c, LinearLayout l, String s) {
    TextView t = text(c, s, 20);
    t.setTypeface(null, Typeface.BOLD);
    if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
    add(l, t);
  }
}
