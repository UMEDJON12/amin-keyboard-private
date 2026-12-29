// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Non-interactive scaled preview. The full-size editor below opens the chosen IME. */
final class BoardPreview extends View {
  private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
  private String[] rows;
  private boolean digits, heavy, tajik, highlightTajik, clipboard, settings;
  private String language, code;
  private Palette p;
  private float gap, corner, fontScale;
  private int rowHeight;

  BoardPreview(Context c) {
    super(c);
    refresh();
  }

  void refresh() {
    Context c = getContext();
    p = Palette.of(c);
    String lang = ModelStore.saved(c, "layout", "tg");
    String tgVar = ModelStore.saved(c, "tg_layout_variant", "gboard");
    digits = ModelStore.option(c, "number_row", true);
    rows = KeyLayouts.letters(lang, tgVar);
    heavy = ModelStore.option(c, "heavy_letters", false);
    tajik = lang.equals("tg");
    highlightTajik = tajik && ModelStore.option(c, "highlight_tajik_letters", false);
    language = KeyLayouts.title(lang);
    code = lang;
    clipboard = ModelStore.option(c, "toolbar_clipboard", true);
    settings = ModelStore.option(c, "toolbar_settings", true);
    gap = Palette.gap(c) * .65f;
    corner = Palette.radius(c) * .58f;
    fontScale = Palette.fontScale(c);
    String hVal = ModelStore.saved(c, "height", "48");
    rowHeight =
        "80".equals(hVal) ? 46
        : "72".equals(hVal) ? 42
        : "64".equals(hVal) ? 38
        : "56".equals(hVal) ? 34 : 30;
    setContentDescription(
        Ui.t(c, "Образец клавиатуры. ", "Намунаи клавиатура. ")
            + language
            + ", "
            + Palette.labels(c)[Palette.index(c)]
            + ", "
            + Ui.t(c, "Рядов букв — ", "Қаторҳои ҳарфҳо — ")
            + rows.length
            + (digits ? Ui.t(c, ", с рядом цифр", ", бо қатори рақамҳо") : ""));
    requestLayout();
    invalidate();
  }

  protected void onMeasure(int w, int h) {
    int width = MeasureSpec.getSize(w);
    setMeasuredDimension(
        width,
        resolveSize(
            Math.round(
                (rows.length + (digits ? 3 : 2))
                    * rowHeight
                    * Math.min(width / 320f, Ui.dp(getContext(), 1) * 1.3f)),
            h));
  }

  private void drawKey(
      Canvas c, float x, float y, float width, String title, boolean strong, boolean action) {
    brush.setStyle(Paint.Style.FILL);
    boolean special = title.startsWith("@") || title.equals("?123");
    boolean pill = (action || title.equals("?123")) && corner > 2;
    float radius = pill ? rowHeight / 2f : corner;
    brush.setColor(strong ? p.tint : action ? p.accent : special ? p.panel : p.key);
    c.drawRoundRect(x + gap, y + gap, x + width - gap, y + rowHeight - gap, radius, radius, brush);
    if ((Palette.borders(getContext()) || p.contrast) && !action && !strong) {
      brush.setStyle(Paint.Style.STROKE);
      brush.setColor(p.border);
      brush.setStrokeWidth(.8f);
      c.drawRoundRect(
          x + gap, y + gap, x + width - gap, y + rowHeight - gap, radius, radius, brush);
    }
    brush.setStyle(Paint.Style.FILL);
    brush.setTextSize((title.length() > 1 ? 12 : 16) * fontScale);
    brush.setColor(strong ? p.accent : action ? p.ink : p.text);
    if (title.startsWith("@")) {
      KeyIcon icon = new KeyIcon(title.substring(1));
      icon.color(brush.getColor());
      int cx = (int) (x + width / 2), cy = (int) (y + rowHeight / 2);
      icon.setBounds(cx - 8, cy - 8, cx + 8, cy + 8);
      icon.draw(c);
      return;
    }
    float room = width - 2 * gap - 3;
    if (room > 0 && brush.measureText(title) > room)
      brush.setTextSize(brush.getTextSize() * room / brush.measureText(title));
    c.drawText(
        title, x + width / 2, y + rowHeight / 2 - (brush.ascent() + brush.descent()) / 2, brush);
  }

  protected void onDraw(Canvas c) {
    float scale =
        Math.min(
            getWidth() / 320f,
            getHeight() / (float) ((rows.length + (digits ? 3 : 2)) * rowHeight));
    c.save();
    c.translate((getWidth() - 320 * scale) / 2, 0);
    c.scale(scale, scale);
    brush.setTextAlign(Paint.Align.CENTER);
    brush.setTypeface(Typeface.create("sans-serif-medium", heavy ? Typeface.BOLD : 0));
    int max = 0;
    for (String s : rows) max = Math.max(max, s.length());
    float unit = 320f / (1 + (clipboard ? 1 : 0) + (settings ? 1 : 0));
    int n = 0;
    if (clipboard) drawKey(c, n++ * unit, 0, unit, "@clipboard", false, false);
    if (settings) drawKey(c, n++ * unit, 0, unit, "@settings", false, false);
    drawKey(c, 320 - unit, 0, unit, "@mic", false, false);
    int y = rowHeight;
    if (digits) {
      for (int i = 0; i < 10; i++)
        drawKey(c, i * 32, y, 32, KeyLayouts.digit(code, i + 1), false, false);
      y += rowHeight;
    }
    for (int r = 0; r < rows.length; r++) {
      String line = rows[r];
      boolean last = r == rows.length - 1;
      float w = last ? 320f / (line.length() + 2.8f) : 320f / line.length();
      float x = last ? (320 - line.length() * w) / 2 : 0;
      if (last) drawKey(c, 0, y, x, "fa".equals(code) ? "نیم" : "@shift", false, false);
      for (int i = 0; i < line.length(); i++) {
        String letter = line.substring(i, i + 1);
        drawKey(c, x, y, w, letter, highlightTajik && KeyLayouts.TAJIK_SPECIAL.contains(letter), false);
        x += w;
      }
      if (last) drawKey(c, x, y, 320 - x, "@delete", false, false);
      y += rowHeight;
    }
    String[] tokens = {"?123", "fa".equals(code) ? "،" : ",", "@globe", language, ".", "@enter"};
    float[] sizes = {1.55f, 1, 1, 4.3f, 1, 1.5f};
    float x = 0;
    for (int i = 0; i < tokens.length; i++) {
      float w = 320f / 10.35f * sizes[i];
      drawKey(c, x, y, w, tokens[i], false, i == 5);
      x += w;
    }
    c.restore();
  }
}
