// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 AMIN JON

package com.amin.keyboard;

import android.content.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.concurrent.*;
import java.util.zip.*;

final class ModelStore {
  static final String REV = "7a22af6ecb5b28aab96afb92be6b528b079a4d7d";
  static final String BASE =
      "https://huggingface.co/TelegramMessenger/TinyASR/resolve/" + REV + "/models/";
  static final String[] IDS = VoiceCatalog.MODEL_IDS;
  static final String[] FILES = VoiceCatalog.FILES;
  static final String[] HASHES = VoiceCatalog.HASHES;
  static final long[] SIZES = VoiceCatalog.SIZES;
  static final ExecutorService EXEC =
      Executors.newSingleThreadExecutor(
          r -> {
            Thread thread = new Thread(r, "AminModels");
            thread.setDaemon(true);
            return thread;
          });
  static volatile boolean busy = false, cancel = false;
  static volatile String status = "";
  static volatile int percent = 0;

  static File dir(Context c) {
    File d = new File(c.getFilesDir(), "models");
    d.mkdirs();
    return d;
  }

  static File file(Context c, int i) {
    return new File(dir(c), i == VoiceCatalog.VAD ? "silero_vad.onnx" : IDS[i] + ".tzf");
  }

  // Keep file I/O off the UI thread, including after updating from a previous release.
  private static final ExecutorService CHECKS = Executors.newSingleThreadExecutor(
      r -> { Thread t = new Thread(r, "AminIntegrity"); t.setDaemon(true); return t; });
  private static final ConcurrentMap<String,String> results = new ConcurrentHashMap<>();
  private static final java.util.Set<String> checking = ConcurrentHashMap.newKeySet();

  private static String stamp(File f) {
    return f.length() + "/" + f.lastModified();
  }

  static boolean verifyFile(File f, int id) {
    String key = f.getAbsolutePath(), before = stamp(f);
    boolean ok = false;
    if (f.length() == VoiceCatalog.UNPACKED[id]) {
      try (InputStream input = new FileInputStream(f)) {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[65536];
        int n;
        while ((n = input.read(buffer)) != -1) md.update(buffer, 0, n);
        ok = hex(md.digest()).equals(VoiceCatalog.DIGESTS[id]);
      } catch (IOException | GeneralSecurityException ignored) {}
    }
    if (!before.equals(stamp(f))) return false;
    results.put(key, (ok ? "+" : "-") + before);
    return ok;
  }

  static void inspect(Context c) {
    for (int i=0; i<IDS.length; i++) {
      final int id=i;
      File f=file(c,i);
      if (f.isFile() && checking.add(f.getAbsolutePath()))
        CHECKS.execute(() -> {
          try { verifyFile(f,id); } finally { checking.remove(f.getAbsolutePath()); }
        });
    }
  }

  private static int state(Context c, int id) {
    File f=file(c,id);
    if (!f.isFile()) return 0;
    if (f.length() != VoiceCatalog.UNPACKED[id]) return -1;
    String key=f.getAbsolutePath(), stamp=stamp(f), known=results.get(key);
    if (("+"+stamp).equals(known)) return 1;
    if (("-"+stamp).equals(known)) return -1;
    if (checking.add(key))
      CHECKS.execute(() -> {
        try { verifyFile(f,id); } finally { checking.remove(key); }
      });
    return 2;
  }

  static boolean ready(Context c, int i) {
    return state(c,i)==1 && state(c,VoiceCatalog.VAD)==1;
  }

  static boolean available(Context c, int i) {
    return state(c,i)>0 && state(c,VoiceCatalog.VAD)>0;
  }

  static boolean damaged(Context c, int i) {
    return state(c,i)<0 || (file(c,i).exists() && state(c,VoiceCatalog.VAD)<0);
  }

  static String saved(Context c, String key, String fallback) {
    return c.getSharedPreferences("amin", 0).getString(key, fallback);
  }

  static boolean option(Context c, String key, boolean fallback) {
    return c.getSharedPreferences("amin", 0).getBoolean(key, fallback);
  }

  static int number(Context c, String key, int fallback) {
    return c.getSharedPreferences("amin", 0).getInt(key, fallback);
  }

  static volatile int queuePosition = 0, queueCount = 0;

  static void restore(Context c) {
    if (!busy && pending(c).length > 0) {
      cancel = true;
      status =
          Ui.t(
              c,
              "Загрузка приостановлена. Можно продолжить очередь.",
              "Боргирӣ боздошта шуд. Навбатро идома додан мумкин аст.");
    }
  }

  static int[] pending(Context c) {
    return DownloadPlan.decode(saved(c, "model_queue", ""));
  }

  static boolean hasPending(Context c) {
    return pending(c).length > 0;
  }

  static void pause(Context c) {
    cancel = true;
    status=Ui.t(c,"Приостанавливаю загрузку…","Боздоштани боргирӣ…");
    c.getSharedPreferences("amin", 0).edit().putBoolean("model_queue_paused", true).apply();
    Diagnostics.state(c, "download_paused", "user", 0);
  }

  static void resume(Context c) {
    downloadMany(c, pending(c));
  }

  static long remainingBytes(Context c, int[] ids) {
    boolean[] installed = new boolean[IDS.length];
    long[] partial = new long[IDS.length];
    for (int i = 0; i < IDS.length; i++) {
      installed[i] = state(c,i)>0;
      partial[i] = new File(dir(c), FILES[i] + ".part").length();
    }
    return DownloadPlan.remaining(ids, installed, partial);
  }

  static String size(Context c, int[] ids) {
    return String.format(java.util.Locale.US, "%.1f", remainingBytes(c, ids) / 1000000.0)
        + " "
        + Ui.t(c, "МБ", "МБ");
  }

  static synchronized void download(Context context, int id) {
    downloadMany(context, new int[] {id});
  }

  private static void saveQueue(Context c, int[] jobs, int from, int[] waiting, boolean paused) {
    int[] queue = new int[jobs.length - from + waiting.length];
    System.arraycopy(jobs,from,queue,0,jobs.length-from);
    System.arraycopy(waiting,0,queue,jobs.length-from,waiting.length);
    c.getSharedPreferences("amin",0).edit().putString("model_queue",DownloadPlan.encode(queue))
      .putBoolean("model_queue_paused",paused).commit();
  }

  static synchronized void downloadMany(Context context, int[] selected) {
    if (busy) return;
    final Context c = context.getApplicationContext();
    java.util.ArrayList<Integer> missing = new java.util.ArrayList<Integer>();
    for (int id : DownloadPlan.unique(selected)) if (!ready(c, id)) missing.add(id);
    // A separate download must not discard or resume unrelated paused jobs.
    java.util.ArrayList<Integer> saved = new java.util.ArrayList<>();
    for (int id : pending(c)) if (!missing.contains(id) && !ready(c,id)) saved.add(id);
    final int[] waiting = new int[saved.size()];
    for (int i=0;i<waiting.length;i++) waiting[i]=saved.get(i);
    if (missing.isEmpty()) {
      saveQueue(c, new int[0], 0, waiting, waiting.length>0);
      status =
          Ui.t(c, "Все выбранные модели установлены", "Ҳамаи моделҳои интихобшуда насб шудаанд");
      return;
    }
    final int[] jobs = new int[missing.size()];
    for (int i = 0; i < jobs.length; i++) jobs[i] = missing.get(i);
    saveQueue(c,jobs,0,waiting,false);
    busy = true;
    cancel = false;
    percent = 0;
    queuePosition = 0;
    queueCount = jobs.length;
    status = Ui.t(c, "Подготовка очереди загрузки", "Омодасозии навбати боргирӣ");
    Diagnostics.state(c, "download_queue_started", "models", jobs.length);
    EXEC.execute(
        () -> {
          try {
            fetch(c, VoiceCatalog.VAD);
            for (int index = 0; index < jobs.length; index++) {
              if (cancel) throw new InterruptedIOException("Пауза");
              queuePosition = index + 1;
              fetch(c, jobs[index]);
              saveQueue(c,jobs,index+1,waiting,index+1==jobs.length && waiting.length>0);
              Diagnostics.state(c, "model_installed", IDS[jobs[index]], jobs[index]);
            }
            status = waiting.length>0
                ? Ui.t(c,"Выбранные модели установлены. Остальная очередь на паузе.",
                      "Моделҳои интихобшуда насб шуданд. Қисми боқимондаи навбат боздошта шуд.")
                : Ui.t(
                    c,
                    "Все модели из очереди скачаны. Можно пользоваться без интернета.",
                    "Ҳамаи моделҳои навбат боргирӣ шуданд. Истифода бе интернет дастрас аст.");
          } catch (Exception e) {
            c.getSharedPreferences("amin", 0).edit().putBoolean("model_queue_paused", true).apply();
            status =
                cancel
                    ? Ui.t(
                        c,
                        "Загрузка приостановлена. Можно продолжить очередь.",
                        "Боргирӣ боздошта шуд. Навбатро идома додан мумкин аст.")
                    : Ui.t(
                            c,
                            "Ошибка загрузки. Очередь сохранена: ",
                            "Хатои боргирӣ. Навбат нигоҳ дошта шуд: ")
                        + message(e);
            if (!cancel) Diagnostics.error(c, "download_failed", e);
          } finally {
            busy = false;
          }
        });
  }

  static String message(Throwable t) {
    String s = t.getMessage();
    return s == null ? t.getClass().getSimpleName() : s;
  }

  static String hex(byte[] b) {
    StringBuilder s = new StringBuilder();
    for (byte v : b) s.append(String.format(java.util.Locale.US, "%02x", v & 255));
    return s.toString();
  }

  static void fetch(Context c, int i) throws Exception {
    if (cancel) throw new InterruptedIOException("Пауза");
    if (verifyFile(file(c,i),i)) return;
    percent = 0;
    File part = new File(dir(c), FILES[i] + ".part"),
        temp = new File(dir(c), FILES[i] + ".unpacking");
    long have = part.length();
    if (have > SIZES[i]) {
      part.delete();
      have = 0;
    }
    status =
        Ui.t(c, "Скачивание ", "Боргирӣ ")
            + (i == VoiceCatalog.VAD
                ? Ui.t(c, "компонента обработки речи", "ҷузъи коркарди садо")
                : VoiceCatalog.MODEL_NAMES[i]);
    if (have < SIZES[i]) {
      HttpURLConnection conn = (HttpURLConnection) new URL(BASE + FILES[i]).openConnection();
      conn.setConnectTimeout(20000);
      conn.setReadTimeout(20000);
      conn.setRequestProperty("Accept-Encoding", "identity");
      if (have > 0) conn.setRequestProperty("Range", "bytes=" + have + "-");
      try {
        int code = conn.getResponseCode();
        if (code != 200 && code != 206) throw new IOException("HTTP " + code);
        if (code == 200) have = 0;
        if (code == 206) {
          String range = conn.getHeaderField("Content-Range");
          if (range == null || !range.startsWith("bytes " + have + "-"))
            throw new IOException("Сервер вернул неверную часть файла");
        }
        try (InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(part, have > 0)) {
          byte[] b = new byte[65536];
          int n;
          long total = have;
          while ((n = in.read(b)) != -1) {
            if (cancel) throw new InterruptedIOException("Пауза");
            total += n;
            if (total > SIZES[i]) throw new IOException("Неверный размер модели");
            out.write(b, 0, n);
            percent = (int) (total * 100 / SIZES[i]);
          }
        }
      } finally {
        conn.disconnect();
      }
    }
    if (cancel) throw new InterruptedIOException("Пауза");
    if (part.length() != SIZES[i]) throw new IOException("Файл загружен не полностью");
    status = Ui.t(c, "Проверка модели", "Санҷиши модел");
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    try (InputStream in = new FileInputStream(part)) {
      byte[] b = new byte[65536];
      int n;
      while ((n = in.read(b)) != -1) {
        if (cancel) throw new InterruptedIOException("Пауза");
        md.update(b, 0, n);
      }
    }
    if (!hex(md.digest()).equals(HASHES[i])) {
      part.delete();
      throw new IOException("Проверка файла не пройдена. Повторите скачивание.");
    }
    status = Ui.t(c, "Распаковка модели", "Кушодани бойгонии модел");
    long total = 0;
    try (InputStream in = new GZIPInputStream(new FileInputStream(part));
        OutputStream out = new FileOutputStream(temp)) {
      byte[] b = new byte[65536];
      int n;
      while ((n = in.read(b)) != -1) {
        if (cancel) throw new InterruptedIOException("Пауза");
        total += n;
        if (total > 150000000) throw new IOException("Модель слишком велика");
        out.write(b, 0, n);
      }
    } catch (Exception e) {
      temp.delete();
      throw e;
    }
    if (!verifyFile(temp,i)) {
      temp.delete();
      throw new IOException("Повреждён распакованный файл модели");
    }
    if (cancel) { temp.delete(); throw new InterruptedIOException("Пауза"); }
    if (!temp.renameTo(file(c, i))) throw new IOException("Не удалось сохранить модель");
    File installed=file(c,i);
    results.put(installed.getAbsolutePath(),"+"+stamp(installed));
    part.delete();
  }

  static synchronized void delete(Context c, int i) {
    if (busy) return;
    file(c, i).delete();
    new File(dir(c), FILES[i] + ".part").delete();
    new File(dir(c), FILES[i] + ".unpacking").delete();
  }
}
