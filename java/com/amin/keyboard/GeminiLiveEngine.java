// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure-Java Gemini Live WebSocket + REST batch transcription client,
 * ported from dictation-tj-private/GeminiClient.kt with zero external dependencies.
 */
final class GeminiLiveEngine {
  static final long LIVE_FINAL_TAIL_MS = 130L;
  private static final String HOST = "generativelanguage.googleapis.com";
  private static final int PORT = 443;

  static final String[] MODELS = {
    "gemini-transcribe-live-1",
    "gemini-transcribe-1",
    "gemini-2.5-flash",
    "gemini-2.5-flash-lite",
    "gemini-3-flash-preview",
    "gemini-3.5-transcribe-live",
    "gemini-3.5-flash",
    "gemini-3.8-live",
    "gemini-3.8-live-extended-thinking",
    "gemini-4-live"
  };

  static final String[] LANG_MODES = {"TG_RU", "TG_RU_EN", "TG", "RU", "EN", "FA", "AUTO"};
  static final String[] THINKING_LEVELS = {"AUTO", "MINIMAL", "LOW", "MEDIUM", "HIGH"};

  static final class LiveConfig {
    final String modality;
    final String thinkingLevel;
    final String apiVersion;
    final String note;

    LiveConfig(String modality, String thinkingLevel, String apiVersion, String note) {
      this.modality = modality;
      this.thinkingLevel = thinkingLevel;
      this.apiVersion = apiVersion;
      this.note = note;
    }
  }

  interface Callback {
    void onInterim(String finalText, String interimText);
    void onDone(String finalText, String diag, String error);
  }

  static LiveConfig resolveConfig(String model, String requested) {
    String m = model == null ? "" : model.trim().toLowerCase(Locale.ROOT);
    String req = requested == null ? "AUTO" : requested.toUpperCase(Locale.ROOT);
    if (m.contains("transcribe")) {
      return new LiveConfig("TEXT", null, "v1beta", "Transcribe (без thinkingLevel)");
    }
    if ("gemini-3.8-live-extended-thinking".equals(m)) {
      String lvl = ("LOW".equals(req) || "MEDIUM".equals(req) || "HIGH".equals(req)) ? req : "LOW";
      return new LiveConfig("AUDIO", lvl, "v1alpha", "Уровень " + lvl);
    }
    if ("gemini-3.8-live".equals(m)) {
      return new LiveConfig("AUDIO", null, "v1alpha", "gemini-3.8-live");
    }
    String lvl =
        ("MINIMAL".equals(req) || "LOW".equals(req) || "MEDIUM".equals(req) || "HIGH".equals(req))
            ? req
            : null;
    return new LiveConfig("AUDIO", lvl, "v1beta", lvl != null ? "Уровень " + lvl : "Быстрый режим");
  }

  static String[] languageCodes(String langMode, String keyboardLang) {
    if ("TG_RU".equals(langMode)) return new String[] {"tg-TJ", "ru-RU"};
    if ("TG_RU_EN".equals(langMode)) return new String[] {"tg-TJ", "ru-RU", "en-US"};
    if ("TG".equals(langMode)) return new String[] {"tg-TJ"};
    if ("RU".equals(langMode)) return new String[] {"ru-RU"};
    if ("EN".equals(langMode)) return new String[] {"en-US"};
    if ("FA".equals(langMode)) return new String[] {"fa-IR"};
    if ("KEYBOARD".equals(langMode)) {
      if ("ru".equals(keyboardLang)) return new String[] {"ru-RU"};
      if ("en".equals(keyboardLang)) return new String[] {"en-US"};
      if ("fa".equals(keyboardLang)) return new String[] {"fa-IR"};
      return new String[] {"tg-TJ", "ru-RU"};
    }
    return new String[0];
  }

  static String cleanTranscript(String raw) {
    if (raw == null) return "";
    String s = raw.replaceAll("\\[(?:silence|noise|music|applause|laughter|inaudible|blank_audio|тишина|шум|музыка)\\]", " ");
    s = s.replaceAll("[ \\t]{2,}", " ").trim();
    return s;
  }

  static byte[] wrapWavPcm16(byte[] pcm, int sampleRate) {
    int dataLen = pcm.length;
    ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataLen);
    try {
      out.write("RIFF".getBytes(StandardCharsets.US_ASCII));
      writeIntLE(out, 36 + dataLen);
      out.write("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
      writeIntLE(out, 16);
      writeShortLE(out, 1); // PCM
      writeShortLE(out, 1); // mono
      writeIntLE(out, sampleRate);
      writeIntLE(out, sampleRate * 2);
      writeShortLE(out, 2); // block align
      writeShortLE(out, 16); // bits
      out.write("data".getBytes(StandardCharsets.US_ASCII));
      writeIntLE(out, dataLen);
      out.write(pcm);
    } catch (IOException ignored) {
    }
    return out.toByteArray();
  }

  private static void writeIntLE(OutputStream o, int v) throws IOException {
    o.write(v & 0xff);
    o.write((v >> 8) & 0xff);
    o.write((v >> 16) & 0xff);
    o.write((v >> 24) & 0xff);
  }

  private static void writeShortLE(OutputStream o, int v) throws IOException {
    o.write(v & 0xff);
    o.write((v >> 8) & 0xff);
  }

  static String transcribeBatch(
      String apiKey,
      String model,
      byte[] pcm16,
      int sampleRate,
      String langMode,
      String keyboardLang,
      boolean autoPunctuation)
      throws Exception {
    String key = apiKey == null ? "" : apiKey.trim();
    if (key.isEmpty()) throw new IOException("API-ключ Gemini не задан");
    String m = (model == null || model.trim().isEmpty()) ? "gemini-2.5-flash" : model.trim();
    String lower = m.toLowerCase(Locale.ROOT);
    byte[] wav = wrapWavPcm16(pcm16, sampleRate);
    String b64 = Base64.encodeToString(wav, Base64.NO_WRAP);
    String prompt =
        autoPunctuation
            ? "Транскрибируй это аудио со знаками препинания. Верни только текст транскрипции, без комментариев."
            : "Транскрибируй это аудио. Верни только текст транскрипции, без комментариев.";
    String[] codes = languageCodes(langMode, keyboardLang);
    if (codes.length > 0) prompt += " Языки: " + String.join(", ", codes) + ".";

    boolean isTranscribe = lower.contains("transcribe");
    boolean useInteractions = isTranscribe && !lower.contains("live");
    String urlStr =
        useInteractions
            ? "https://" + HOST + "/v1beta/interactions"
            : "https://" + HOST + "/v1beta/models/" + m + ":generateContent";

    JSONObject body;
    if (useInteractions) {
      body =
          new JSONObject()
              .put("model", m)
              .put(
                  "input",
                  new JSONArray()
                      .put(new JSONObject().put("type", "text").put("text", prompt))
                      .put(
                          new JSONObject()
                              .put("type", "audio")
                              .put("data", b64)
                              .put("mime_type", "audio/wav")));
    } else {
      body =
          new JSONObject()
              .put(
                  "contents",
                  new JSONArray()
                      .put(
                          new JSONObject()
                              .put(
                                  "parts",
                                  new JSONArray()
                                      .put(new JSONObject().put("text", prompt))
                                      .put(
                                          new JSONObject()
                                              .put(
                                                  "inlineData",
                                                  new JSONObject()
                                                      .put("mimeType", "audio/wav")
                                                      .put("data", b64))))));
    }

    HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
    conn.setConnectTimeout(15000);
    conn.setReadTimeout(30000);
    conn.setRequestMethod("POST");
    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
    conn.setRequestProperty("x-goog-api-key", key);
    conn.setDoOutput(true);
    byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
    try (OutputStream out = conn.getOutputStream()) {
      out.write(payload);
    }
    int code = conn.getResponseCode();
    InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
    String raw = readAll(in);
    conn.disconnect();
    if (code < 200 || code >= 300) {
      throw new IOException("HTTP " + code + ": " + raw.substring(0, Math.min(200, raw.length())));
    }
    JSONObject json = new JSONObject(raw);
    if (useInteractions) {
      JSONArray steps = json.optJSONArray("steps");
      if (steps != null) {
        for (int i = 0; i < steps.length(); i++) {
          JSONObject step = steps.optJSONObject(i);
          if (step != null && "model_output".equals(step.optString("type"))) {
            JSONArray content = step.optJSONArray("content");
            if (content != null) {
              for (int j = 0; j < content.length(); j++) {
                JSONObject p = content.optJSONObject(j);
                if (p != null && "text".equals(p.optString("type")) && p.has("text")) {
                  return cleanTranscript(p.optString("text"));
                }
              }
            }
          }
        }
      }
      throw new IOException("Пустой ответ interactions");
    }
    JSONArray candidates = json.optJSONArray("candidates");
    if (candidates != null && candidates.length() > 0) {
      JSONObject cand = candidates.optJSONObject(0);
      JSONObject content = cand == null ? null : cand.optJSONObject("content");
      JSONArray parts = content == null ? null : content.optJSONArray("parts");
      if (parts != null && parts.length() > 0) {
        String txt = cleanTranscript(parts.optJSONObject(0).optString("text"));
        if (!txt.isEmpty()) return txt;
      }
    }
    throw new IOException("Пустой ответ от Gemini");
  }

  private static String readAll(InputStream in) throws IOException {
    if (in == null) return "";
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[4096];
    int n;
    while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
    return out.toString("UTF-8");
  }

  // ---- Pure-Java RFC 6455 TLS WebSocket Live Session ----

  static final class LiveSession {
    private final String apiKey;
    private final String model;
    private final String langMode;
    private final String keyboardLang;
    private final String thinkingLevel;
    private final boolean smartMode;
    private final String customVocab;
    private final Callback callback;
    private final LiveConfig cfg;
    private final android.os.HandlerThread timerThread;
    private final Handler timer;
    private final SecureRandom rng = new SecureRandom();
    private final Object sendLock = new Object();
    private final List<String> pending = new ArrayList<String>();
    private final StringBuilder finalSb = new StringBuilder();
    private final Set<String> statuses = new LinkedHashSet<String>();
    private final Runnable finishRunnable = this::finishOnce;

    private volatile SSLSocket socket;
    private volatile OutputStream wsOut;
    private volatile boolean setupDone;
    private volatile boolean closed;
    private volatile boolean finished;
    private volatile boolean modalityRetried;
    private volatile long endRequestedAt;
    private volatile long finishDeadlineAt;
    private volatile String lastErr = "";
    private String longestInterim = "";
    private int chunksSent, msgCount, inputChunks, interimCount;

    LiveSession(
        Context c,
        String keyboardLang,
        Callback callback) {
      this.apiKey = ModelStore.saved(c, "gemini_api_key", "").trim();
      this.model = ModelStore.saved(c, "gemini_model", "gemini-transcribe-live-1").trim().toLowerCase(Locale.ROOT);
      this.langMode = ModelStore.saved(c, "gemini_lang_mode", "TG_RU");
      this.keyboardLang = keyboardLang;
      this.thinkingLevel = ModelStore.saved(c, "gemini_thinking_level", "AUTO");
      this.smartMode = ModelStore.option(c, "gemini_smart_mode", true);
      this.customVocab = ModelStore.saved(c, "gemini_custom_vocab", "");
      this.callback = callback;
      this.cfg = resolveConfig(this.model, this.thinkingLevel);
      this.timerThread = new android.os.HandlerThread("AminGeminiTimer");
      this.timerThread.start();
      this.timer = new Handler(this.timerThread.getLooper());
    }

    void start() {
      if (apiKey.isEmpty()) {
        lastErr = "API-ключ Gemini не задан";
        finishOnce();
        return;
      }
      new Thread(() -> connectAndRead(cfg.modality), "AminGeminiWS").start();
    }

    private void connectAndRead(String modality) {
      SSLSocket s = null;
      try {
        String path =
            "/ws/google.ai.generativelanguage."
                + cfg.apiVersion
                + ".GenerativeService.BidiGenerateContent";
        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        s = (SSLSocket) factory.createSocket(HOST, PORT);
        s.setSoTimeout(0);
        s.setTcpNoDelay(true);
        s.startHandshake();
        socket = s;

        byte[] keyBytes = new byte[16];
        rng.nextBytes(keyBytes);
        String wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP);
        OutputStream rawOut = new BufferedOutputStream(s.getOutputStream());
        String req =
            "GET " + path + " HTTP/1.1\r\n"
                + "Host: " + HOST + "\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n"
                + "x-goog-api-key: " + apiKey + "\r\n\r\n";
        rawOut.write(req.getBytes(StandardCharsets.US_ASCII));
        rawOut.flush();

        BufferedInputStream in = new BufferedInputStream(s.getInputStream());
        String statusLine = readHttpLine(in);
        if (statusLine == null || !statusLine.contains("101")) {
          throw new IOException("WS handshake failed: " + statusLine);
        }
        String line;
        while ((line = readHttpLine(in)) != null && !line.isEmpty()) {
          // drain headers
        }
        synchronized (sendLock) {
          wsOut = rawOut;
        }

        // Build setup JSON matching dictation-tj-private/GeminiClient.kt
        JSONObject genCfg =
            new JSONObject().put("responseModalities", new JSONArray().put(modality));
        if (cfg.thinkingLevel != null) {
          genCfg.put("thinkingConfig", new JSONObject().put("thinkingLevel", cfg.thinkingLevel));
        }
        JSONObject setup =
            new JSONObject()
                .put("model", "models/" + model)
                .put("generationConfig", genCfg)
                .put(
                    "realtimeInputConfig",
                    new JSONObject()
                        .put("automaticActivityDetection", new JSONObject().put("disabled", true)));
        JSONArray langArr = new JSONArray();
        for (String lc : languageCodes(langMode, keyboardLang)) langArr.put(lc);
        if ("AUDIO".equals(modality)) {
          setup.put(
              "systemInstruction",
              new JSONObject()
                  .put(
                      "parts",
                      new JSONArray()
                          .put(
                              new JSONObject()
                                  .put(
                                      "text",
                                      "Always listen carefully and respond to every user utterance."))));
          setup.put("inputAudioTranscription", new JSONObject().put("languageCodes", langArr));
          setup.put("outputAudioTranscription", new JSONObject());
        } else {
          JSONObject iat = new JSONObject().put("languageCodes", langArr);
          if (model.contains("transcribe")) {
            if (smartMode) iat.put("mode", "SMART");
            String[] tokens = customVocab.split("[,;\\r\\n]+");
            Set<String> uniq = new LinkedHashSet<String>();
            for (String tk : tokens) {
              String t = tk.trim();
              if (!t.isEmpty() && uniq.size() < 1000) uniq.add(t);
            }
            if (!uniq.isEmpty()) {
              JSONArray vocab = new JSONArray();
              for (String v : uniq) vocab.put(v);
              iat.put("customVocabulary", vocab);
            }
          }
          setup.put("inputAudioTranscription", iat);
        }
        String setupMsg = new JSONObject().put("setup", setup).toString().replace("\\/", "/");
        sendFrame(0x1, setupMsg.getBytes(StandardCharsets.UTF_8));

        ByteArrayOutputStream frag = new ByteArrayOutputStream();
        while (!closed) {
          int b0 = in.read();
          if (b0 < 0) break;
          int b1 = in.read();
          if (b1 < 0) break;
          boolean fin = (b0 & 0x80) != 0;
          int opcode = b0 & 0x0f;
          boolean masked = (b1 & 0x80) != 0;
          long len = b1 & 0x7f;
          if (len == 126) {
            len = ((readByte(in)) << 8) | readByte(in);
          } else if (len == 127) {
            len = 0;
            for (int i = 0; i < 8; i++) len = (len << 8) | readByte(in);
          }
          byte[] mask = new byte[4];
          if (masked) readFully(in, mask);
          if (len > 16 * 1024 * 1024) throw new IOException("WS frame too large");
          byte[] payload = new byte[(int) len];
          readFully(in, payload);
          if (masked) {
            for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];
          }
          if (opcode == 0x8) {
            int code = payload.length >= 2 ? ((payload[0] & 0xff) << 8) | (payload[1] & 0xff) : 1000;
            String reason =
                payload.length > 2
                    ? new String(payload, 2, payload.length - 2, StandardCharsets.UTF_8)
                    : "";
            if (code == 1007 && reason.toLowerCase(Locale.ROOT).contains("modalit") && !modalityRetried) {
              retryAudio(s);
              return;
            }
            if (code != 1000 && lastErr.isEmpty()) lastErr = "closed:" + code + ":" + reason;
            break;
          } else if (opcode == 0x9) {
            sendFrame(0xA, payload); // pong
          } else if (opcode == 0x1 || opcode == 0x2 || opcode == 0x0) {
            frag.write(payload);
            if (fin) {
              String text = frag.toString("UTF-8");
              frag.reset();
              if (handleMessage(text, s)) return;
            }
          }
        }
      } catch (Exception e) {
        if (!closed && lastErr.isEmpty()) {
          lastErr = "ws:" + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
      } finally {
        closeSocket(s);
        if (!modalityRetried || finished || closed) {
          finishOnce();
        }
      }
    }

    private void retryAudio(SSLSocket old) {
      modalityRetried = true;
      synchronized (sendLock) {
        setupDone = false;
        wsOut = null;
      }
      closeSocket(old);
      new Thread(() -> connectAndRead("AUDIO"), "AminGeminiWSRetry").start();
    }

    private boolean handleMessage(String raw, SSLSocket cur) {
      String trimmed = raw.trim();
      if (!trimmed.startsWith("{")) return false;
      msgCount++;
      try {
        JSONObject resp = new JSONObject(trimmed);
        JSONObject err = resp.optJSONObject("error");
        if (err != null) {
          String et = err.toString();
          if (et.toLowerCase(Locale.ROOT).contains("modalit") && !modalityRetried) {
            retryAudio(cur);
            return true;
          }
          lastErr = "server:" + et;
          finishOnce();
          return true;
        }
        if (resp.has("setupComplete")) {
          synchronized (sendLock) {
            sendFrame(
                0x1,
                "{\"realtimeInput\":{\"activityStart\":{}}}".getBytes(StandardCharsets.UTF_8));
            for (String m : pending) {
              sendFrame(0x1, m.getBytes(StandardCharsets.UTF_8));
              if (m.startsWith("{\"realtimeInput\":{\"audio\":")) chunksSent++;
            }
            pending.clear();
            setupDone = true;
          }
          return false;
        }
        JSONObject sc = resp.optJSONObject("serverContent");
        if (sc != null) {
          String st = sc.optString("interactionStatus");
          if (!st.isEmpty()) statuses.add(st);
          JSONObject interObj = sc.optJSONObject("interimInputTranscription");
          if (interObj != null) {
            String inter = interObj.optString("text");
            if (!inter.isEmpty()) {
              interimCount++;
              if (inter.length() >= longestInterim.length()) longestInterim = inter;
              callback.onInterim(finalSb.toString(), inter);
              if (endRequestedAt > 0) {
                long now = System.currentTimeMillis();
                long rem = 15000L - (now - endRequestedAt);
                if (rem > 0 && finishDeadlineAt - now < 3000L) {
                  scheduleFinish(Math.min(3000L, rem));
                }
              }
            }
          }
          JSONObject finObj = sc.optJSONObject("inputTranscription");
          if (finObj != null) {
            String txt = finObj.optString("text");
            if (!txt.isEmpty()) {
              inputChunks++;
              finalSb.append(txt);
              callback.onInterim(finalSb.toString(), "");
              if (endRequestedAt > 0) scheduleFinish(LIVE_FINAL_TAIL_MS);
            }
          }
          if (sc.optBoolean("turnComplete")
              && endRequestedAt > 0
              && (finalSb.length() > 0 || !longestInterim.trim().isEmpty())) {
            timer.removeCallbacks(finishRunnable);
            finishOnce();
            return true;
          }
        }
      } catch (Exception ignored) {
      }
      return false;
    }

    void sendPcm16(byte[] pcm) {
      String b64 = Base64.encodeToString(pcm, Base64.NO_WRAP);
      String msg =
          "{\"realtimeInput\":{\"audio\":{\"data\":\"" + b64 + "\",\"mimeType\":\"audio/pcm;rate=16000\"}}}";
      sendOrQueue(msg);
    }

    void endStream() {
      endRequestedAt = System.currentTimeMillis();
      sendOrQueue("{\"realtimeInput\":{\"activityEnd\":{}}}");
      long waitMs =
          finalSb.length() > 0
              ? LIVE_FINAL_TAIL_MS
              : (!longestInterim.trim().isEmpty() ? 5000L : (model.contains("transcribe") ? 12000L : 8000L));
      scheduleFinish(waitMs);
    }

    private void scheduleFinish(long delayMs) {
      finishDeadlineAt = System.currentTimeMillis() + delayMs;
      timer.removeCallbacks(finishRunnable);
      timer.postDelayed(finishRunnable, delayMs);
    }

    private void sendOrQueue(String msg) {
      synchronized (sendLock) {
        if (setupDone && wsOut != null && !closed) {
          try {
            sendFrame(0x1, msg.getBytes(StandardCharsets.UTF_8));
            if (msg.startsWith("{\"realtimeInput\":{\"audio\":")) chunksSent++;
          } catch (IOException e) {
            if (lastErr.isEmpty()) lastErr = "send:" + e.getMessage();
          }
        } else if (!closed) {
          pending.add(msg);
        }
      }
    }

    private void sendFrame(int opcode, byte[] data) throws IOException {
      synchronized (sendLock) {
        OutputStream out = wsOut;
        if (out == null) return;
        out.write(0x80 | opcode);
        int len = data.length;
        if (len < 126) {
          out.write(0x80 | len);
        } else if (len < 65536) {
          out.write(0x80 | 126);
          out.write((len >> 8) & 0xff);
          out.write(len & 0xff);
        } else {
          out.write(0x80 | 127);
          for (int i = 7; i >= 0; i--) out.write((int) (((long) len >> (8 * i)) & 0xff));
        }
        byte[] mask = new byte[4];
        rng.nextBytes(mask);
        out.write(mask);
        byte[] masked = new byte[len];
        for (int i = 0; i < len; i++) masked[i] = (byte) (data[i] ^ mask[i & 3]);
        out.write(masked);
        out.flush();
      }
    }

    void close() {
      closed = true;
      timer.removeCallbacks(finishRunnable);
      final SSLSocket s = socket;
      socket = null;
      wsOut = null;
      closeSocketAsync(s);
      try {
        timerThread.quitSafely();
      } catch (RuntimeException ignored) {
      }
    }

    private void closeSocketAsync(final SSLSocket s) {
      if (s == null) return;
      if (Looper.myLooper() == Looper.getMainLooper()) {
        new Thread(() -> closeSocket(s), "AminGeminiClose").start();
      } else {
        closeSocket(s);
      }
    }

    private void closeSocket(SSLSocket s) {
      if (s != null) {
        try {
          s.close();
        } catch (IOException ignored) {
        }
      }
    }

    private void finishOnce() {
      if (finished) return;
      finished = true;
      closed = true;
      timer.removeCallbacks(finishRunnable);
      String text = cleanTranscript(finalSb.toString());
      String rawInter = cleanTranscript(longestInterim);
      if (text.isEmpty() && !rawInter.isEmpty()) text = rawInter;
      if (!text.isEmpty() && smartMode && model.contains("transcribe") && rawInter.length() >= 80 && text.length() < (int) (rawInter.length() * 0.65)) {
        text = rawInter;
      }
      long elapsed = endRequestedAt > 0 ? Math.max(0L, System.currentTimeMillis() - endRequestedAt) : 0L;
      String diag =
          "Gemini Live · " + model + " (" + cfg.apiVersion + ")\n"
              + "setupComplete: " + (setupDone ? "да" : "нет")
              + " | чанков: " + chunksSent
              + " | кадров: " + msgCount + "/" + inputChunks + "/" + interimCount
              + " | хвост: " + elapsed + " мс\n"
              + (lastErr.isEmpty() ? "ошибка: нет" : "ошибка: " + lastErr);
      close();
      callback.onDone(text, diag, lastErr);
    }

    private static int readByte(InputStream in) throws IOException {
      int b = in.read();
      if (b < 0) throw new EOFException();
      return b;
    }

    private static void readFully(InputStream in, byte[] dst) throws IOException {
      int off = 0;
      while (off < dst.length) {
        int n = in.read(dst, off, dst.length - off);
        if (n < 0) throw new EOFException();
        off += n;
      }
    }

    private static String readHttpLine(InputStream in) throws IOException {
      ByteArrayOutputStream buf = new ByteArrayOutputStream();
      int b;
      while ((b = in.read()) >= 0) {
        if (b == '\n') break;
        if (b != '\r') buf.write(b);
      }
      if (b < 0 && buf.size() == 0) return null;
      return buf.toString("US-ASCII");
    }
  }
}
