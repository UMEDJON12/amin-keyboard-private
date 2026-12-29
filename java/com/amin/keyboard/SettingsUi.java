// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Styling for the settings screens. Keyboard key sizes and drawing are independent. */
final class SettingsUi {
  static android.app.AlertDialog.Builder dialog(Context c) {
    return new android.app.AlertDialog.Builder(
        c,
        Palette.of(c).light
            ? android.R.style.Theme_Material_Light_Dialog_Alert
            : android.R.style.Theme_Material_Dialog_Alert);
  }

  static GradientDrawable surface(Context c, int color, int stroke) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(Ui.dp(c, 16));
    if (stroke != 0) d.setStroke(Ui.dp(c, 1), stroke);
    return d;
  }

  static StateListDrawable buttonBackground(Context c, boolean primary) {
    StateListDrawable d = new StateListDrawable();
    d.addState(
        new int[] {-android.R.attr.state_enabled},
        surface(c, Palette.of(c).panel, Palette.of(c).border));
    d.addState(
        new int[] {android.R.attr.state_pressed},
        surface(c, primary ? Palette.of(c).accent : Palette.of(c).tint, Palette.of(c).accent));
    d.addState(
        new int[] {android.R.attr.state_focused},
        surface(c, primary ? Palette.of(c).accent : Palette.of(c).tint, Palette.of(c).text));
    d.addState(
        new int[] {},
        surface(
            c,
            primary ? Palette.of(c).accent : Palette.of(c).panel,
            primary ? 0 : Palette.of(c).border));
    return d;
  }

  static void add(LinearLayout parent, View v) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, Ui.dp(parent.getContext(), 5), 0, Ui.dp(parent.getContext(), 5));
    parent.addView(v, lp);
  }

  static TextView text(Context c, String text, int size, boolean muted) {
    TextView v = new TextView(c);
    v.setText(text);
    v.setTextSize(size);
    v.setTextColor(muted ? Palette.of(c).muted : Palette.of(c).text);
    v.setLineSpacing(Ui.dp(c, 2), 1);
    return v;
  }

  static TextView heading(Context c, String label, int size) {
    TextView t = text(c, label, size, false);
    t.setTypeface(null, Typeface.BOLD);
    if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
    return t;
  }

  static LinearLayout card(LinearLayout page, String title, String subtitle) {
    Context c = page.getContext();
    LinearLayout card = new LinearLayout(c);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
    card.setBackground(
        surface(c, Palette.of(c).card, Palette.of(c).contrast ? Palette.of(c).border : 0));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.bottomMargin = Ui.dp(c, 14);
    page.addView(card, lp);
    add(card, heading(c, title, 19));
    if (subtitle != null && !subtitle.isEmpty()) add(card, text(c, subtitle, 15, true));
    return card;
  }

  static Button button(Context c, String label, boolean primary) {
    Button b = new Button(c);
    b.setText(label);
    b.setContentDescription(label);
    b.setAllCaps(false);
    b.setTextSize(16);
    b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    b.setStateListAnimator(null);
    b.setMinHeight(Ui.dp(c, 52));
    b.setMinimumHeight(Ui.dp(c, 52));
    b.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
    b.setSoundEffectsEnabled(false);
    b.setTextColor(
        new ColorStateList(
            new int[][] {new int[] {-android.R.attr.state_enabled}, new int[] {}},
            new int[] {Palette.of(c).muted, primary ? Palette.of(c).ink : Palette.of(c).text}));
    b.setBackground(buttonBackground(c, primary));
    return b;
  }

  static KeyIcon glyph(Context c, String kind, int color, int dp) {
    KeyIcon icon = new KeyIcon(kind);
    icon.color(color);
    int size = Ui.dp(c, dp);
    icon.setBounds(0, 0, size, size);
    return icon;
  }

  static LinearLayout brand(Context c) {
    Palette p = Palette.of(c);
    LinearLayout row = new LinearLayout(c);
    row.setGravity(Gravity.CENTER_VERTICAL);
    ImageView mark = new ImageView(c);
    mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    mark.setImageDrawable(glyph(c, "brand", p.ink, 25));
    mark.setBackground(surface(c, p.accent, 0));
    int pad = Ui.dp(c, 9);
    mark.setPadding(pad, pad, pad, pad);
    row.addView(mark, Ui.dp(c, 44), Ui.dp(c, 44));
    TextView title = heading(c, "Amin Keyboard", 19);
    title.setPadding(Ui.dp(c, 10), 0, 0, 0);
    row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    return row;
  }

  static RadioButton tab(Context c, String title) {
    RadioButton b = new RadioButton(c);
    b.setButtonDrawable((android.graphics.drawable.Drawable) null);
    b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
    b.setText(title);
    b.setSingleLine(false);
    b.setTextSize(17);
    b.setCompoundDrawablePadding(Ui.dp(c, 16));
    b.setTypeface(null, Typeface.BOLD);
    b.setMinHeight(Ui.dp(c, 56));
    b.setMinimumHeight(Ui.dp(c, 56));
    b.setPadding(Ui.dp(c, 15), Ui.dp(c, 10), Ui.dp(c, 15), Ui.dp(c, 10));
    b.setSoundEffectsEnabled(false);
    return b;
  }
}
