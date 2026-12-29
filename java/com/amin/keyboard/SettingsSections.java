// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

final class SettingsSections {
  static final String[] IDS = {
    "keyboard", "voice", "models", "sounds", "speech", "about", "diagnostics", "design"
  };
  static final String[] RU = {
    "Клавиатура",
    "Диктовка",
    "Модели",
    "Звуки",
    "Озвучивание",
    "О приложении",
    "Диагностика",
    "Дизайн"
  };
  static final String[] TG = {
    "Клавиатура", "Дикта", "Моделҳо", "Садоҳо", "Овозхонӣ", "Дар бораи барнома", "Ташхис", "Намуд"
  };

  static int index(String id) {
    for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
    return 0;
  }

  static String valid(String id) {
    return IDS[index(id)];
  }

  static String title(String id, boolean tajik) {
    return (tajik ? TG : RU)[index(id)];
  }
}
