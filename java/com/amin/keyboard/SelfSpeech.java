// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.provider.Settings;
import android.database.ContentObserver;
import android.media.AudioAttributes;
import android.os.*;
import android.speech.tts.*;
import android.view.accessibility.AccessibilityManager;
import android.widget.Toast;
import java.util.*;
import org.json.*;

/** Local key feedback, independent of screen-reader announcements and microphone capture. */
final class SelfSpeech {
  private final Context context;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final AccessibilityManager accessibility;
  private final AccessibilityManager.AccessibilityStateChangeListener stateListener;
  private final AccessibilityManager.TouchExplorationStateChangeListener touchListener;
  private ServiceChanges serviceChanges;
  private TextToSpeech tts;
  private boolean active, muted, ready, closed;
  private String pending, pendingLanguage, currentLanguage = "", warning = "";
  private int engineGeneration, utterance;
  private String configuredEngine = "";
  private boolean legacy;
  private Voice activeVoice;
  private String backupFor, backupFrom;
  private ContentObserver systemEngineObserver;
  private String appliedRate;


  SelfSpeech(Context c) {
    context = c.getApplicationContext();
    accessibility = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
    systemEngineObserver = new ContentObserver(main) {
      @Override public void onChange(boolean selfChange) {
        if (closed) return;
        backupFor = backupFrom = null;
        if ("system".equals(configuredEngine)) {
          // Don't replay content that belonged to the old voice or editor.
          suspend();
          if (active && allowed()) ensureEngine();
        }
      }
    };
    try {
      context.getContentResolver().registerContentObserver(
          Settings.Secure.getUriFor(Settings.Secure.TTS_DEFAULT_SYNTH),false,systemEngineObserver);
    } catch (RuntimeException unavailable) {
      systemEngineObserver = null; // A new input session reconnects in any case.
    }
    stateListener = enabled -> readerChanged();
    touchListener = enabled -> readerChanged();
    if (accessibility != null) {
      accessibility.addAccessibilityStateChangeListener(stateListener, main);
      accessibility.addTouchExplorationStateChangeListener(touchListener, main);
      if (Build.VERSION.SDK_INT >= 33)
        serviceChanges = new ServiceChanges(accessibility, this::readerChanged, context);
    }
  }

  static boolean screenReaderActive(Context c) {
    AccessibilityManager a =
        (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
    if (a == null) return false;
    try {
      if (!a.isEnabled()) return false;
      return a.isTouchExplorationEnabled()
          || !a.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
              .isEmpty();
    } catch (RuntimeException e) {
      Diagnostics.error(c, "reader_state_failed", e);
      return true;
    }
  }

  static boolean suppressForReader(Context c) {
    return !ModelStore.saved(c, "key_speech_mode", "auto").equals("force") && screenReaderActive(c);
  }

  // The cheap framework flags remain live. Limit binder calls if a service is
  // active without touch exploration. The system callbacks invalidate early.
  private long spokenUntil;
  private boolean spoken;

  boolean readerActive() {
    try {
      if (accessibility == null || !accessibility.isEnabled()) {
        spokenUntil = 0;
        return false;
      }
      if (accessibility.isTouchExplorationEnabled()) {
        spokenUntil = 0;
        return true;
      }
      long now = SystemClock.uptimeMillis();
      if (now >= spokenUntil) {
        spoken = !accessibility.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty();
        spokenUntil = now + 250;
      }
      return spoken;
    } catch (RuntimeException ignored) {
      return true;
    }
  }

  boolean suppressed() {
    return !"force".equals(ModelStore.saved(context, "key_speech_mode", "auto")) && readerActive();
  }

  private String speechOption = "key_speech";
  private String readingId;
  private boolean defaultSpeechOption() {
    return "key_speech".equals(speechOption) || "edge_gestures".equals(speechOption)
        || "edge_feedback".equals(speechOption);
  }

  private boolean allowed() {
    return !closed
        && SelfSpeechRules.allowed(
            ModelStore.option(context, speechOption, defaultSpeechOption()),
            active,
            muted || AminIme.voiceRunning,
            suppressed());
  }

  private void report(String reason, int code, Voice voice) {
    if (voice == null) voice = activeVoice;
    JSONObject state = new JSONObject();
    try {
      state.put("reason", reason);
      state.put("code", code);
      state.put("engine", configuredEngine);
      state.put("language", pendingLanguage == null ? currentLanguage : pendingLanguage);
      state.put("legacy", legacy);
      if (voice != null) {
        state.put("voice", voice.getName());
        state.put("voice_locale", voice.getLocale().toLanguageTag());
        state.put("offline", !voice.isNetworkConnectionRequired());
      }
    } catch (JSONException ignored) {
    }
    Diagnostics.speech(context, state);
  }

  void setActive(boolean value) {
    active = value;
    if (!value) { backupFor=backupFrom=null; suspend(); }
    else if (allowed()) ensureEngine();
  }

  void setMuted(boolean value) {
    muted = value;
    if (value) stop();
  }

  // Called after commit, even if Android skipped onWindowShown. The normal
  // request path performs the one engine readiness check when speech is wanted.
  void typed(String text, String language) {
    if (closed || muted || AminIme.voiceRunning || !ModelStore.option(context,"key_speech",true)
        || suppressed()) return;
    active = true;
    feedback(text,language);
  }

  void speakLetter(String text, String language) {
    if (!SelfSpeechRules.isLetter(text)) return;
    feedback(text, language);
  }

  void feedback(String text, String language) {
    feedback(text, language, "key_speech");
  }

  // Only fixed interface messages have translations. Never use another voice for typed text.
  private String[] translations;

  void notice(String preferred, String ru, String tg, String en) {
    request(SpokenKeys.local(preferred,ru,tg,en),preferred,"key_speech",new String[]{ru,tg,en});
  }

  void edgeNotice(String preferred,String ru,String tg,String en) {
    request(SpokenKeys.local(preferred,ru,tg,en),preferred,"edge_feedback",new String[]{ru,tg,en});
  }

  void readField(String text,String language) {
    request(text,language,"edge_gestures",null);
  }

  boolean reading() {
    return readingId!=null || (pending!=null && "edge_gestures".equals(speechOption));
  }

  void feedback(String text, String language, String option) {
    request(text,language,option,null);
  }

  private void request(String text, String language, String option, String[] choices) {
    translations = choices;
    speechOption = option;
    readingId=null;
    if (text == null || text.isEmpty() || text.length() > ("edge_gestures".equals(option)?16384:140)) return;
    if (!allowed()) {
      report(
          !active
              ? "keyboard_inactive"
              : muted || AminIme.voiceRunning
                  ? "recording"
                  : !ModelStore.option(context, speechOption, defaultSpeechOption())
                      ? "disabled"
                      : "reader_detected",
          0,
          null);
      stop();
      return;
    }
    pending = text;
    pendingLanguage = language;
    ensureEngine();
    if (ready) speakPending();
  }

  private boolean trySystem() {
    if (pending == null || pendingLanguage == null || "system".equals(configuredEngine)
        || !ModelStore.option(context,"system_tts_backup",false) || !allowed()) return false;
    backupFrom = configuredEngine;
    backupFor = pendingLanguage;
    ensureEngine();
    return true;
  }

  private void ensureEngine() {
    String requested = ModelStore.saved(context, "key_speech_engine", "system");
    if (backupFor != null && (!requested.equals(backupFrom)
        || !ModelStore.option(context,"system_tts_backup",false)
        || (pending != null && !backupFor.equals(pendingLanguage)))) backupFor = backupFrom = null;
    if (backupFor != null) requested = "system";
    if (tts != null && !requested.equals(configuredEngine)) {
      String text = pending, language = pendingLanguage;
      suspend();
      pending = text;
      pendingLanguage = language;
    }
    if (tts != null || closed) return;
    configuredEngine = requested;
    final int token = ++engineGeneration;
    try {
      tts =
          new TextToSpeech(
              context,
              status ->
                  main.post(
                      () -> {
                        if (closed || token != engineGeneration || tts == null) return;
                        ready = status == TextToSpeech.SUCCESS;
                        report(ready ? "engine_ready" : "engine_init_failed", status, null);
                        if (!ready) {
                          if (trySystem()) return;
                          pending = null;
                          tts.shutdown();
                          tts = null;
                          warn(
                              Ui.t(
                                  context,
                                  "Не удалось включить синтезатор речи. Проверьте системные"
                                      + " настройки речи.",
                                  "Синтезатори нутқ фаъол нашуд. Танзимоти системавии нутқро"
                                      + " санҷед."));
                          return;
                        }
                        tts.setAudioAttributes(
                            new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build());
                        tts.setOnUtteranceProgressListener(
                            new UtteranceProgressListener() {
                              @Override
                              public void onStart(String id) {}

                              @Override
                              public void onDone(String id) {
                                main.post(() -> {
                                  if (id!=null && id.equals(readingId)) readingId=null;
                                });
                              }

                              @Override
                              public void onError(String id) {
                                main.post(
                                    () -> {
                                      if (closed || token!=engineGeneration) return;
                                      if (id!=null && id.equals(readingId)) readingId=null;
                                      report("synthesis_error", -1, null);
                                      if (allowed())
                                        warn(
                                            Ui.t(
                                                context,
                                                "Системный голос не смог произнести букву",
                                                "Овози системавӣ ҳарфро хонда натавонист"));
                                    });
                              }
                            });
                        if (allowed() && pending != null) speakPending();
                        else pending = null;
                      }),
              "system".equals(configuredEngine) ? null : configuredEngine);
      report("engine_initializing", 0, null);
      main.postDelayed(
          () -> {
            if (!closed && token == engineGeneration && !ready && tts != null) {
              report("engine_init_timeout", -1, null);
              if (trySystem()) return;
              suspend();
              warn(
                  Ui.t(
                      context,
                      "Синтезатор не ответил. Выберите другой голос в разделе «Озвучивание».",
                      "Синтезатор ҷавоб надод. Дар бахши «Овозхонӣ» овози дигарро интихоб кунед."));
            }
          },
          10000);
    } catch (RuntimeException e) {
      tts = null;
      report("engine_init_failed", -1, null);
      if (trySystem()) return;
      warn(Ui.t(context, "Синтезатор речи недоступен", "Синтезатори нутқ дастрас нест"));
    }
  }

  private static boolean offline(Voice voice, String family) {
    return voice != null
        && !voice.isNetworkConnectionRequired()
        && SelfSpeechRules.family(voice.getLocale().getLanguage()).equals(family)
        && (voice.getFeatures() == null
            || !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED));
  }

  private Voice candidate(String language) {
    try {
      Voice current = tts.getVoice();
      if (offline(current, language)) return current;
    } catch (RuntimeException ignored) {
    }
    try {
      Voice preferred = tts.getDefaultVoice();
      if (offline(preferred,language)) return preferred;
    } catch (RuntimeException ignored) {}
    Voice chosen = null;
    try {
      Set<Voice> voices = tts.getVoices();
      if (voices != null)
        for (Voice voice : voices)
          if (offline(voice, language)
              && (chosen == null
                  || voice.getQuality() > chosen.getQuality()
                  || voice.getQuality() == chosen.getQuality()
                      && voice.getLatency() < chosen.getLatency())) chosen = voice;
    } catch (RuntimeException error) {
      Diagnostics.error(context, "tts_voice_list_failed", error);
    }
    return chosen;
  }

  private boolean selectVoice(Voice voice, String language) {
    if (voice == null) return false;
    try {
      Voice current = null;
      try {
        current = tts.getVoice();
      } catch (RuntimeException ignored) {
      }
      boolean alreadySelected =
          offline(current, language) && current.getName().equals(voice.getName());
      if (alreadySelected || tts.setVoice(voice) == TextToSpeech.SUCCESS) {
        currentLanguage = language;
        activeVoice = voice;
        legacy = false;
        warning = "";
        report("voice_ready", 0, voice);
        return true;
      }
    } catch (RuntimeException error) {
      Diagnostics.error(context, "tts_voice_select_failed", error);
    }
    return false;
  }

  private boolean prepareVoice(String language, boolean warnMissing) {
    if (language.equals(currentLanguage)) return true;
    currentLanguage = "";
    activeVoice = null;
    legacy = false;
    if (selectVoice(candidate(language), language)) return true;
    Locale primary = Locale.forLanguageTag(SelfSpeechRules.locale(language));
    Locale[] locales =
        "tg".equals(language)
            ? new Locale[] {primary, new Locale("tg"), new Locale("tgk", "TJK"), new Locale("tgk")}
            : new Locale[] {primary, new Locale(language)};
    int last = TextToSpeech.LANG_NOT_SUPPORTED;
    for (Locale locale : locales) {
      try {
        last = tts.setLanguage(locale);
      } catch (RuntimeException error) {
        Diagnostics.error(context, "tts_language_failed", error);
        continue;
      }
      if (last < TextToSpeech.LANG_AVAILABLE) continue;
      if (selectVoice(candidate(language), language)) return true;
      try {
        Set<Voice> voices = tts.getVoices();
        Set<String> features = tts.getFeatures(locale);
        if ((voices == null || voices.isEmpty())
            && features != null
            && features.contains(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS)) {
          currentLanguage = language;
          legacy = true;
          warning = "";
          report("legacy_offline_ready", last, null);
          return true;
        }
      } catch (RuntimeException error) {
        Diagnostics.error(context, "tts_legacy_probe_failed", error);
      }
    }
    if (!warnMissing) return false;
    report("language_or_offline_voice_unavailable", last, null);
    return missingVoice(language);
  }

  private boolean missingVoice(String language) {
    String name = "fa".equals(language) ? "فارسی" : "en".equals(language) ? "English" : "ru".equals(language) ? "Русский" : "Тоҷикӣ";
    warn(
        Ui.t(
                context,
                "Установите офлайн-голос в системных настройках речи: ",
                "Овози офлайнро дар танзимоти системавии нутқ насб кунед: ")
            + name);
    return false;
  }

  private void speakPending() {
    String text = pending, language = pendingLanguage;
    pending = null;
    if (text == null || !allowed()) return;
    try {
      if (!prepareVoice(language, false)) {
        if (translations == null) {
          pending=text;
          if (trySystem()) return;
          pending=null;
          report("language_or_offline_voice_unavailable",TextToSpeech.LANG_NOT_SUPPORTED,null);
          missingVoice(language);
          return;
        }
        String[] alternatives = Ui.tj(context) ? new String[]{"tg","ru","en"} : new String[]{"ru","tg","en"};
        boolean found = false;
        for (String code: alternatives) {
          if (!code.equals(language) && prepareVoice(code,false)) {
            pendingLanguage = code;
            text = SpokenKeys.local(code,translations[0],translations[1],translations[2]);
            found = true;
            break;
          }
        }
        if (!found) {
          report("language_or_offline_voice_unavailable",TextToSpeech.LANG_NOT_SUPPORTED,null);
          missingVoice(language);
          return;
        }
      }
      String rate = ModelStore.saved(context,"key_speech_rate","100");
      if (!rate.equals(appliedRate) && tts.setSpeechRate(SelfSpeechRules.rate(rate))==TextToSpeech.SUCCESS)
        appliedRate=rate;
      Bundle parameters = new Bundle();
      if (legacy) parameters.putString(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS, "true");
      boolean field="edge_gestures".equals(speechOption);
      int result=TextToSpeech.SUCCESS;
      for (int position=0; position<text.length();) {
        int end=Math.min(text.length(),position+1000);
        if (end<text.length()) {
          int split=text.lastIndexOf(' ',end-1);
          if (split>position+600) end=split+1;
          if (Character.isHighSurrogate(text.charAt(end-1))) end--;
        }
        String id=(field?"amin-read-":"amin-letter-")+(++utterance);
        if (field) readingId=id;
        result=tts.speak(text.substring(position,end),
            position==0?TextToSpeech.QUEUE_FLUSH:TextToSpeech.QUEUE_ADD,parameters,id);
        if (result==TextToSpeech.ERROR) { stop(); break; }
        position=end;
      }
      report(
          result == TextToSpeech.ERROR ? "speak_request_failed" : "speak_requested", result, null);
      if (result == TextToSpeech.ERROR)
        warn(Ui.t(context, "Не удалось произнести букву", "Ҳарф хонда нашуд"));
    } catch (RuntimeException e) {
      Diagnostics.error(context, "tts_speak_failed", e);
      report("speak_exception", -1, null);
      currentLanguage = "";
      warn(
          Ui.t(
              context,
              "Проверьте системный голос для этого языка",
              "Овози системавии ин забонро санҷед"));
    }
  }

  private void warn(String message) {
    if (closed || message.equals(warning)) return;
    warning = message;
    Toast.makeText(context, message, Toast.LENGTH_LONG).show();
  }

  private void readerChanged() {
    spokenUntil = 0;
    if (suppressed()) suspend();
    else if (allowed()) ensureEngine();
  }

  void stop() {
    readingId=null;
    pending = null;
    if (tts != null)
      try {
        tts.stop();
      } catch (RuntimeException ignored) {
      }
  }

  private void suspend() {
    stop();
    ++engineGeneration;
    appliedRate=null;
    ready = false;
    currentLanguage = "";
    activeVoice = null;
    legacy = false;
    if (tts != null) {
      tts.shutdown();
      tts = null;
    }
  }

  void close() {
    if (closed) return;
    closed = true;
    if (systemEngineObserver!=null) {
      try { context.getContentResolver().unregisterContentObserver(systemEngineObserver); }
      catch (RuntimeException ignored) {}
      systemEngineObserver=null;
    }
    suspend();
    main.removeCallbacksAndMessages(null);
    if (accessibility != null) {
      accessibility.removeAccessibilityStateChangeListener(stateListener);
      accessibility.removeTouchExplorationStateChangeListener(touchListener);
      if (serviceChanges != null) serviceChanges.close();
    }
  }

  private static final class ServiceChanges {
    final AccessibilityManager manager;
    final AccessibilityManager.AccessibilityServicesStateChangeListener listener;

    ServiceChanges(AccessibilityManager a, Runnable changed, Context context) {
      manager = a;
      listener = ignored -> changed.run();
      manager.addAccessibilityServicesStateChangeListener(context.getMainExecutor(), listener);
    }

    void close() {
      manager.removeAccessibilityServicesStateChangeListener(listener);
    }
  }
}
