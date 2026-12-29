// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;
import org.json.*;

/**
 * Technical state only. No typed text, recognition output, audio, exception messages or device IDs.
 */
final class Diagnostics {
  private static final AtomicBoolean installed = new AtomicBoolean();
  private static final Set<String> FIELDS =
      new HashSet<String>(
          Arrays.asList(
              "engine",
              "language",
              "status",
              "reason",
              "code",
              "voice",
              "voice_locale",
              "offline",
              "model",
              "count",
              "result",
              "state",
              "millis",
              "frames",
              "legacy"));

  private static File dir(Context c) {
    File d = new File(c.getFilesDir(), "diagnostics");
    d.mkdirs();
    return d;
  }

  static File reports(Context c) {
    File d = new File(c.getCacheDir(), "reports");
    d.mkdirs();
    return d;
  }

  static void install(Context context) {
    final Context c = context.getApplicationContext();
    if (!installed.compareAndSet(false, true)) return;
    final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
    Thread.setDefaultUncaughtExceptionHandler(
        (thread, error) -> {
          try {
            crash(c, error);
          } catch (Throwable ignored) {
          }
          if (previous != null) previous.uncaughtException(thread, error);
          else {
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(10);
          }
        });
    event(c, "app_started", null);
  }

  static synchronized void event(Context c, String name, JSONObject fields) {
    try {
      JSONObject row = new JSONObject();
      row.put("time_ms", System.currentTimeMillis());
      row.put("event", name != null && name.matches("[a-z0-9_]{1,60}") ? name : "unknown_event");
      if (fields != null) {
        JSONObject safe = new JSONObject();
        for (String key : FIELDS)
          if (fields.has(key)) {
            Object value = fields.opt(key);
            if (value instanceof Boolean || value instanceof Number) safe.put(key, value);
            else if (value instanceof String)
              safe.put(
                  key,
                  ((String) value)
                      .replace('\n', ' ')
                      .replace('\r', ' ')
                      .substring(0, Math.min(160, ((String) value).length())));
          }
        row.put("data", safe);
      }
      File log = new File(dir(c), "events.jsonl");
      if (log.length() > 98304) {
        File old = new File(dir(c), "previous.jsonl");
        old.delete();
        log.renameTo(old);
      }
      try (FileOutputStream out = new FileOutputStream(log, true)) {
        out.write((row.toString() + "\n").getBytes(StandardCharsets.UTF_8));
      }
    } catch (Exception ignored) {
    }
  }

  static void state(Context c, String name, String reason, int code) {
    JSONObject fields = new JSONObject();
    try {
      fields.put("reason", reason);
      fields.put("code", code);
    } catch (JSONException ignored) {
    }
    event(c, name, fields);
  }

  static void error(Context c, String name, Throwable error) {
    state(c, name, error.getClass().getName(), 0);
    try {
      JSONObject value = throwable(error);
      value.put("event", name);
      value.put("time_ms", System.currentTimeMillis());
      try (FileOutputStream out = new FileOutputStream(new File(dir(c), "last-error.json"))) {
        out.write(value.toString(2).getBytes(StandardCharsets.UTF_8));
      }
    } catch (Exception ignored) {
    }
  }

  static JSONObject safeFields(JSONObject fields) {
    JSONObject safe = new JSONObject();
    if (fields != null)
      for (String key : FIELDS)
        if (fields.has(key))
          try {
            Object value = fields.opt(key);
            if (value instanceof Number || value instanceof Boolean) safe.put(key, value);
            else if (value instanceof String) {
              String text = ((String) value).replace('\n', ' ').replace('\r', ' ');
              safe.put(key, text.substring(0, Math.min(160, text.length())));
            }
          } catch (JSONException ignored) {
          }
    return safe;
  }

  static synchronized void speech(Context c, JSONObject state) {
    JSONObject safe = safeFields(state);
    String value = safe.toString();
    if (value.equals(ModelStore.saved(c, "last_speech_diagnostic", ""))) return;
    c.getSharedPreferences("amin", 0).edit().putString("last_speech_diagnostic", value).apply();
    event(c, "speech_state", safe);
  }

  static JSONObject throwable(Throwable error) throws JSONException {
    JSONObject out = new JSONObject();
    out.put("exception_class", error.getClass().getName());
    JSONArray stack = new JSONArray();
    int count = 0;
    for (StackTraceElement frame : error.getStackTrace()) {
      if (++count > 50) break;
      stack.put(
          frame.getClassName()
              + "."
              + frame.getMethodName()
              + "("
              + frame.getFileName()
              + ":"
              + frame.getLineNumber()
              + ")");
    }
    out.put("stack_frames", stack);
    if (error.getCause() != null && error.getCause() != error)
      out.put("cause_class", error.getCause().getClass().getName());
    return out;
  }

  static synchronized void crash(Context c, Throwable error) throws Exception {
    JSONObject value = throwable(error);
    value.put("time_ms", System.currentTimeMillis());
    try (FileOutputStream out = new FileOutputStream(new File(dir(c), "last-crash.json"))) {
      out.write(value.toString(2).getBytes(StandardCharsets.UTF_8));
      out.getFD().sync();
    }
  }

  static JSONObject snapshot(Context c) throws Exception {
    JSONObject out = new JSONObject();
    out.put("schema", 1);
    out.put("created_ms", System.currentTimeMillis());
    PackageInfo pkg = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
    out.put("app_version", pkg.versionName);
    out.put(
        "version_code", Build.VERSION.SDK_INT >= 28 ? pkg.getLongVersionCode() : pkg.versionCode);
    out.put("package", c.getPackageName());
    out.put("android_api", Build.VERSION.SDK_INT);
    out.put("android_release", Build.VERSION.RELEASE);
    out.put("manufacturer", Build.MANUFACTURER);
    out.put("device_model", Build.MODEL);
    out.put("supported_abis", new JSONArray(Arrays.asList(Build.SUPPORTED_ABIS)));
    out.put("keyboard_enabled", InputSettings.enabled(c));
    out.put("keyboard_selected", InputSettings.selected(c));
    out.put(
        "record_audio_granted",
        c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED);
    out.put(
        "microphone_present",
        c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE));
    out.put("microphone_check", "permission_and_hardware_only_no_recording");
    out.put("key_speech_mode", ModelStore.saved(c, "key_speech_mode", "auto"));
    for (String key :
        new String[] {"slide_input", "read_word", "read_delete", "vibration", "key_patterns"})
      out.put(key, ModelStore.option(c, key, key.equals("key_patterns")));
    for (String key : new String[]{"toolbar_settings","toolbar_clipboard","hold_enter_emoji","double_space_dot","space_cursor","cursor_echo"})
      out.put(key, ModelStore.option(c, key, true));
    out.put("key_speech_enabled", ModelStore.option(c, "key_speech", true));
    out.put("system_tts_backup", ModelStore.option(c, "system_tts_backup", false));
    out.put("key_speech_engine", ModelStore.saved(c, "key_speech_engine", "system"));
    out.put(
        "system_tts_engine",
        Settings.Secure.getString(c.getContentResolver(), "tts_default_synth"));
    JSONArray engines = new JSONArray();
    for (SpeechEngines.Entry engine : SpeechEngines.list(c)) {
      JSONObject entry = new JSONObject();
      entry.put("id", engine.id);
      entry.put("label", engine.label);
      engines.put(entry);
    }
    out.put("installed_tts_engines", engines);
    out.put("keyboard_language", ModelStore.saved(c, "layout", "tg"));
    out.put("voice_language", ModelStore.saved(c, "voice_language", "keyboard"));
    out.put("reader_direct_gestures",ModelStore.option(c,"reader_direct_gestures",false));
    out.put("key_timing",KeyTiming.snapshot());
    out.put("number_row",ModelStore.option(c,"number_row",true));
    out.put("voice_pause", ModelStore.saved(c, "voice_pause", "0"));
    try {
      out.put(
          "last_speech_state",
          safeFields(new JSONObject(ModelStore.saved(c, "last_speech_diagnostic", "{}"))));
    } catch (JSONException ignored) {
    }
    AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    if (audio != null) {
      out.put("media_volume", audio.getStreamVolume(AudioManager.STREAM_MUSIC));
      out.put("media_volume_max", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
      out.put("ringer_mode", audio.getRingerMode());
    }
    AccessibilityManager a =
        (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
    JSONArray readers = new JSONArray();
    if (a != null) {
      out.put("accessibility_enabled", a.isEnabled());
      out.put("touch_exploration", a.isTouchExplorationEnabled());
      for (AccessibilityServiceInfo info :
          a.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
        JSONObject service = new JSONObject();
        service.put("id", info.getId());
        service.put("feedback_type", info.feedbackType);
        readers.put(service);
      }
    }
    out.put("enabled_accessibility_services", readers);
    out.put("own_speech_reader_guard", SelfSpeech.screenReaderActive(c));
    JSONArray models = new JSONArray();
    for (int i = 0; i < VoiceCatalog.MODEL_IDS.length; i++) {
      JSONObject model = new JSONObject();
      model.put("id", VoiceCatalog.MODEL_IDS[i]);
      model.put("installed_bytes", ModelStore.file(c, i).length());
      model.put(
          "part_bytes", new File(ModelStore.dir(c), VoiceCatalog.FILES[i] + ".part").length());
      models.put(model);
    }
    out.put("models", models);
    out.put("pending_models", ModelStore.saved(c, "model_queue", ""));
    out.put("download_busy", ModelStore.busy);
    out.put("download_percent", ModelStore.percent);
    out.put("setup_complete", ModelStore.option(c, "setup_complete", false));
    if (Build.VERSION.SDK_INT >= 30) out.put("recent_process_exits", ExitReasons.read(c));
    out.put(
        "privacy",
        "No typed text, dictated text, audio, exception messages, passwords, API keys, device"
            + " identifiers or native memory dumps are collected.");
    return out;
  }

  static synchronized File createReport(Context c) throws Exception {
    JSONObject data = snapshot(c);
    File directory = reports(c);
    File[] old =
        directory.listFiles(
            (d, n) -> n.startsWith("Amin-Keyboard-Diagnostics-") && n.endsWith(".zip"));
    if (old != null && old.length > 9) {
      Arrays.sort(old, Comparator.comparingLong(File::lastModified));
      for (int i = 0; i < old.length - 9; i++) old[i].delete();
    }
    String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date());
    File report = new File(directory, "Amin-Keyboard-Diagnostics-" + stamp + ".zip");
    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(report))) {
      put(zip, "report.json", data.toString(2).getBytes(StandardCharsets.UTF_8));
      String text =
          "Amin Keyboard — диагностика\n\nВерсия: "
              + data.optString("app_version")
              + "\nAndroid: "
              + data.optString("android_release")
              + " (API "
              + Build.VERSION.SDK_INT
              + ")\nУстройство: "
              + Build.MANUFACTURER
              + " "
              + Build.MODEL
              + "\nКлавиатура выбрана: "
              + data.optBoolean("keyboard_selected")
              + "\nМикрофон разрешён: "
              + data.optBoolean("record_audio_granted")
              + "\nСкринридер/исследование касанием: "
              + data.optBoolean("own_speech_reader_guard")
              + "\n\n"
              + "Подробности находятся в report.json.\n"
              + "Отчёт не содержит набранный текст, аудио или пароли.\n";
      put(zip, "report.txt", text.getBytes(StandardCharsets.UTF_8));
      for (String name :
          new String[] {"events.jsonl", "previous.jsonl", "last-crash.json", "last-error.json"}) {
        File file = new File(dir(c), name);
        if (file.isFile()) put(zip, name, read(file));
      }
    }
    return report;
  }

  private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
    zip.putNextEntry(new ZipEntry(name));
    zip.write(bytes);
    zip.closeEntry();
  }

  private static byte[] read(File file) throws IOException {
    try (InputStream in = new FileInputStream(file);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] b = new byte[8192];
      int n;
      while ((n = in.read(b)) != -1) out.write(b, 0, n);
      return out.toByteArray();
    }
  }

  private static final class ExitReasons {
    static JSONArray read(Context c) {
      JSONArray out = new JSONArray();
      try {
        ActivityManager manager = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager != null)
          for (ApplicationExitInfo exit :
              manager.getHistoricalProcessExitReasons(c.getPackageName(), 0, 5)) {
            JSONObject row = new JSONObject();
            row.put("time_ms", exit.getTimestamp());
            row.put("reason", exit.getReason());
            row.put("status", exit.getStatus());
            out.put(row);
          }
      } catch (Exception ignored) {
      }
      return out;
    }
  }
}
