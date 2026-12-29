// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.graphics.*;
import android.graphics.drawable.Drawable;

final class KeyIcon extends Drawable {
  private final String kind;
  private final Paint p = new Paint(3);
  private int color = 0xffffffff;

  KeyIcon(String kind) {
    this.kind = kind;
    p.setStrokeWidth(1.9f);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
  }

  void color(int c) {
    color = c;
    invalidateSelf();
  }

  public int getIntrinsicWidth() {
    return 24;
  }

  public int getIntrinsicHeight() {
    return 24;
  }

  private void line(Canvas c, float x, float y, float a, float b) {
    c.drawLine(x, y, a, b, p);
  }

  private void path(Canvas c, float... xy) {
    Path s = new Path();
    s.moveTo(xy[0], xy[1]);
    for (int i = 2; i < xy.length; i += 2) s.lineTo(xy[i], xy[i + 1]);
    c.drawPath(s, p);
  }

  @Override
  public void draw(Canvas canvas) {
    Rect b = getBounds();
    canvas.save();
    canvas.translate(b.left, b.top);
    canvas.scale(b.width() / 24f, b.height() / 24f);
    p.setColor(color);
    p.setStyle(Paint.Style.STROKE);
    switch (kind) {
      case "space":
        path(canvas, 3, 10, 3, 15, 21, 15, 21, 10);
        break;
      case "globe":
        canvas.drawCircle(12, 12, 9.5f, p);
        canvas.drawOval(8, 2.5f, 16, 21.5f, p);
        line(canvas, 3, 9, 21, 9);
        line(canvas, 3, 15, 21, 15);
        break;
      case "keyboard":
        canvas.drawRoundRect(2, 5, 22, 19, 3, 3, p);
        for (int i = 0; i < 4; i++) {
          line(canvas, 6 + 4 * i, 9, 6.1f + 4 * i, 9);
          line(canvas, 6 + 4 * i, 12, 6.1f + 4 * i, 12);
        }
        line(canvas, 9, 15.5f, 15, 15.5f);
        break;
      case "design":
        canvas.drawCircle(12, 12, 9, p);
        p.setStyle(Paint.Style.FILL);
        canvas.drawArc(6, 6, 18, 18, 90, 180, true, p);
        break;
      case "models":
        path(canvas, 6, 9, 12, 15, 18, 9);
        line(canvas, 12, 3, 12, 15);
        path(canvas, 3, 15, 3, 20, 21, 20, 21, 15);
        break;
      case "sounds":
        for (int i = 0; i < 5; i++) {
          int v = 2 + (2 - Math.abs(i - 2)) * 3;
          line(canvas, 4 + 4 * i, 12 - v, 4 + 4 * i, 12 + v);
        }
        break;
      case "speech":
        path(canvas, 3, 9, 7, 9, 12, 5, 12, 19, 7, 15, 3, 15, 3, 9);
        canvas.drawArc(11, 7, 18, 17, -50, 100, false, p);
        canvas.drawArc(10, 4, 22, 20, -55, 110, false, p);
        break;
      case "diagnostics":
        path(canvas, 2, 12, 6, 12, 9, 4, 14, 20, 17, 12, 22, 12);
        break;
      case "about":
        canvas.drawCircle(12, 12, 9, p);
        line(canvas, 12, 11, 12, 16);
        line(canvas, 12, 7, 12, 7.3f);
        break;
      case "brand":
        p.setStrokeWidth(3.2f);
        path(canvas, 4, 17, 11, 4, 13, 4, 20, 17);
        line(canvas, 9, 13, 15, 13);
        p.setStrokeWidth(1.7f);
        for (int i = 0; i < 4; i++) line(canvas, 5 + 4 * i, 21, 6 + 4 * i, 21);
        break;
      case "menu":
        for (int i = 0; i < 4; i++) {
          int x = 3 + (i % 2) * 10, y = 3 + (i / 2) * 10;
          canvas.drawRoundRect(x, y, x + 7, y + 7, 2, 2, p);
        }
        break;
      case "down":
        path(canvas, 6, 9, 12, 15, 18, 9);
        break;
      case "search":
        canvas.drawCircle(10, 10, 6.5f, p);
        line(canvas, 15, 15, 21, 21);
        break;
      case "send":
        path(canvas, 3, 3, 22, 12, 3, 21, 6, 12, 3, 3);
        line(canvas, 6, 12, 15, 12);
        break;
      case "done":
        path(canvas, 3, 12, 9, 18, 21, 5);
        break;
      case "next":
        path(canvas, 12, 5, 19, 12, 12, 19);
        line(canvas, 4, 12, 19, 12);
        break;
      case "previous":
        path(canvas, 12, 5, 5, 12, 12, 19);
        line(canvas, 5, 12, 20, 12);
        break;
      case "caps":
        line(canvas, 7, 22, 17, 22);
        path(canvas, 4, 11, 12, 3, 20, 11, 16, 11, 16, 18, 8, 18, 8, 11, 4, 11);
        break;
      case "shift":
        path(canvas, 4, 11, 12, 3, 20, 11, 16, 11, 16, 21, 8, 21, 8, 11, 4, 11);
        break;
      case "delete":
        path(canvas, 8, 5, 21, 5, 21, 19, 8, 19, 2, 12, 8, 5);
        line(canvas, 12, 9, 17, 15);
        line(canvas, 17, 9, 12, 15);
        break;
      case "enter":
        path(canvas, 20, 5, 20, 13, 5, 13, 10, 8);
        line(canvas, 5, 13, 10, 18);
        break;
      case "stop":
        p.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(5, 5, 19, 19, 2, 2, p);
        break;
      case "mic":
        canvas.drawRoundRect(9, 3, 15, 14, 3, 3, p);
        canvas.drawArc(6, 7, 18, 18, 0, 180, false, p);
        line(canvas, 12, 18, 12, 22);
        line(canvas, 8, 22, 16, 22);
        break;
      case "clipboard":
        canvas.drawRoundRect(5, 5, 19, 22, 2, 2, p);
        canvas.drawRoundRect(9, 2, 15, 7, 1, 1, p);
        line(canvas, 9, 11, 15, 11);
        line(canvas, 9, 15, 15, 15);
        break;
      case "settings":
        canvas.drawCircle(12, 12, 3, p);
        canvas.drawCircle(12, 12, 7, p);
        for (int i = 0; i < 8; i++) {
          double a = i * Math.PI / 4;
          line(
              canvas,
              12 + 7 * (float) Math.cos(a),
              12 + 7 * (float) Math.sin(a),
              12 + 10 * (float) Math.cos(a),
              12 + 10 * (float) Math.sin(a));
        }
        break;
    }
    canvas.restore();
  }

  @Override
  public void setAlpha(int a) {
    p.setAlpha(a);
    invalidateSelf();
  }

  @Override
  public void setColorFilter(ColorFilter f) {
    p.setColorFilter(f);
    invalidateSelf();
  }

  @Override
  public int getOpacity() {
    return PixelFormat.TRANSLUCENT;
  }
}
