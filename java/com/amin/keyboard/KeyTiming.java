// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import org.json.JSONException;
import org.json.JSONObject;

/** Only process-local aggregates. No characters, individual timings or editor identifiers. */
final class KeyTiming {
  private static final class Metric {
    long count, total, peak;
    void add(long ns) {
      if (ns < 0) return;
      count++;
      total += ns;
      peak = Math.max(peak, ns);
    }
    void reset() { count = total = peak = 0; }
    double ms(long ns) { return Math.round(ns / 100000.0) / 10.0; }
    JSONObject json() throws JSONException {
      JSONObject obj = new JSONObject().put("samples",count);
      if (count > 0) obj.put("mean_ms",ms(total/count)).put("max_ms",ms(peak));
      return obj;
    }
    String line(boolean tg) {
      if (count == 0) return tg ? "ҳоло маълумот нест" : "пока нет данных";
      return count + (tg ? " ченкунӣ, миёна " : " замеров, в среднем ") + ms(total/count)
          + (tg ? " мс, ҳадди аксар " : " мс, максимум ") + ms(peak) + " мс";
    }
  }

  private static final Metric all = new Metric(), accessible = new Metric(), hover = new Metric(), directInput = new Metric(), queue = new Metric(), handling = new Metric();

  static synchronized void record(long elapsed, boolean a11y, long gap) {
    all.add(elapsed);
    if (a11y) {
      accessible.add(elapsed);
      if (gap>=0 && gap<=1000000000L) hover.add(gap);
    }
  }

  static synchronized void direct(long before, long inside) {
    if (before<0 || inside<0 || before+inside>=60000) return;
    directInput.add((before+inside)*1000000L);
    queue.add(before*1000000L);
    handling.add(inside*1000000L);
  }
  static synchronized void reset() { queue.reset(); handling.reset(); directInput.reset(); all.reset(); accessible.reset(); hover.reset(); }

  static synchronized JSONObject snapshot() throws JSONException {
    return new JSONObject().put("click_to_commit",all.json())
        .put("direct_up_to_commit",directInput.json())
        .put("up_event_to_panel",queue.json())
        .put("panel_to_commit",handling.json())
        .put("accessibility_click_to_commit",accessible.json())
        .put("hover_exit_to_accessibility_click",hover.json());
  }

  static synchronized String summary(boolean tg) {
    return (tg ? "Аз пахш то фиристодани аломат — " : "От нажатия до передачи символа — ")
        + all.line(tg)
        + (tg ? ".\nАз бардоштани ангушт то фиристодани аломат — " : ".\nОт отпускания при прямом касании до передачи символа — ")
        + directInput.line(tg)
        + (tg ? ".\nТо расидани рӯйдод ба клавиатура — " : ".\nДо получения события клавиатурой — ")
        + queue.line(tg)
        + (tg ? ".\nДар дохили клавиатура — " : ".\nВнутри клавиатуры — ")
        + handling.line(tg)
        + (tg ? ".\nАз ҷумла бо амали экранхон — " : ".\nЧерез команду доступности — ")
        + accessible.line(tg)
        + (tg ? ".\nАз тарки тугма то амали экранхон — " : ".\nОт ухода с клавиши до команды доступности — ")
        + hover.line(tg) + ".";
  }
}
