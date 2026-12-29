// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.app.Activity;
import android.content.*;
import android.provider.Settings;
import android.view.inputmethod.*;
import android.widget.Toast;

final class InputSettings {
  static void open(Activity activity) {
    try {
      activity.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
    } catch (ActivityNotFoundException | SecurityException e) {
      Diagnostics.error(activity, "input_settings_unavailable", e);
      try {
        activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
      } catch (ActivityNotFoundException | SecurityException fallback) {
        Diagnostics.error(activity, "system_settings_unavailable", fallback);
        Toast.makeText(
                activity,
                Ui.t(
                    activity,
                    "Откройте настройки языка и способов ввода Android",
                    "Танзимоти забон ва усулҳои воридкунии Android-ро кушоед"),
                Toast.LENGTH_LONG)
            .show();
      }
    }
  }

  static boolean selected(Context c) {
    try {
      String value =
          Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
      ComponentName name = value == null ? null : ComponentName.unflattenFromString(value);
      return name != null
          && name.getPackageName().equals(c.getPackageName())
          && name.getClassName().equals(AminIme.class.getName());
    } catch (RuntimeException e) {
      Diagnostics.error(c, "input_selection_read_failed", e);
      return false;
    }
  }

  static boolean enabled(Context c) {
    InputMethodManager manager =
        (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
    if (manager == null) return false;
    for (InputMethodInfo info : manager.getEnabledInputMethodList())
      if (info.getPackageName().equals(c.getPackageName())) return true;
    return false;
  }
}
