// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.content.Context;
import org.json.*;

final class SpeechStatus {
  static String text(Context c) {
    if (!ModelStore.option(c, "key_speech", true))
      return Ui.t(c, "Озвучивание букв и цифр выключено", "Хондани ҳарфҳо ва рақамҳо хомӯш аст");
    if (SelfSpeech.suppressForReader(c))
      return Ui.t(
          c,
          "Android сообщает, что скринридер включён. Чтобы слышать клавиатуру, включите"
              + " «Говорить даже при включённом скринридере».",
          "Android хабар медиҳад, ки экранхон фаъол аст. Барои шунидани клавиатура «Ҳатто бо экранхони фаъол хондан»-ро фаъол кунед.");
    String reason = "";
    try {
      reason =
          new JSONObject(ModelStore.saved(c, "last_speech_diagnostic", "{}")).optString("reason");
    } catch (JSONException ignored) {
    }
    switch (reason) {
      case "engine_initializing":
        return Ui.t(c, "Подключаю синтезатор речи…", "Пайвастшавӣ ба синтезатори нутқ…");
      case "language_or_offline_voice_unavailable":
        return Ui.t(
            c,
            "Для этого языка не найден установленный офлайн-голос. Выберите синтезатор или"
                + " установите голос.",
            "Барои ин забон овози офлайни насбшуда ёфт нашуд. Синтезаторро интихоб ё овозро насб"
                + " кунед.");
      case "engine_init_failed":
      case "engine_init_timeout":
      case "speak_request_failed":
      case "speak_exception":
      case "synthesis_error":
        return Ui.t(
            c,
            "Голос не отвечает или сообщил об ошибке. Выберите другой синтезатор либо сохраните"
                + " диагностику.",
            "Овоз ҷавоб намедиҳад ё хато хабар дод. Синтезатори дигарро интихоб ё ташхисро нигоҳ"
                + " доред.");
      case "voice_ready":
      case "legacy_offline_ready":
      case "speak_requested":
        return Ui.t(
            c,
            "Буква передана синтезатору. Если её не слышно, проверьте громкость мультимедиа.",
            "Ҳарф ба синтезатор фиристода шуд. Агар шунида нашавад, баландии садои медиаро"
                + " санҷед.");
      default:
        return Ui.t(
            c,
            "Нажмите «Проверить озвучивание». Для букв используется выбранный системный"
                + " офлайн-голос.",
            "«Санҷиши овозхонӣ»-ро пахш кунед. Барои ҳарфҳо овози офлайни интихобшуда истифода"
                + " мешавад.");
    }
  }
}
