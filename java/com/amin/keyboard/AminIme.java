// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 AMIN JON

package com.amin.keyboard;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.media.*;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.json.*;

public final class AminIme extends InputMethodService {
  static volatile boolean voiceRunning = false;
  private LinearLayout root, grid, extra, bottom;
  private TouchBoard scroller;
  private boolean releasing;
  private View space;
  private ImageButton switcher;
  private static final int PAD = 4;
  private final Set<View> directKeys = new HashSet<>();
  private final Set<View> entryKeys = new HashSet<>();
  private final Map<View, String[]> charPopups = new IdentityHashMap<>();
  private final ClipboardHelper clipHelper = new ClipboardHelper();
  private PopupWindow keyPreviewPopup, charChooserPopup;
  private TextView keyPreviewText;
  private volatile GeminiLiveEngine.LiveSession liveSession;
  private volatile String lastVoiceDiag = "";
  private View lastHoverCommitKey;
  private long lastHoverCommitMs = -1;
  private long lastMicToggleMs = -1;
  private String lastMicLabel = "";
  private boolean lastMicRunning;
  private boolean lastMicEnabled = true;
  private boolean inHoverCommit;
  private boolean clipEditMode;
  private final Set<String> clipSelectedIds = new LinkedHashSet<String>();
  private ClipboardManager clipboardManager;
  private final ClipboardManager.OnPrimaryClipChangedListener clipListener =
      () -> ClipboardHelper.recordCurrentClip(AminIme.this);
  private android.icu.text.BreakIterator charIterator;
  private volatile boolean inlineLiveMode;
  private static final long HOVER_DEDUP_MS = 650L;
  private static final long MIC_DEBOUNCE_MS = 650L;
  private static final String GBOARD_KEY_CLASS = "com.android.inputmethod.keyboard.Key";
  private boolean compositionPossible = true;
  private long clickNs = -1, exitNs = -1, hoverGap = -1;
  private View exitedKey;
  private boolean accessibilityClick;

  private void resetTiming() {
    clickNs = exitNs = hoverGap = -1;
    exitedKey = null;
    accessibilityClick = false;
  }

  private final View.AccessibilityDelegate entryDelegate = new View.AccessibilityDelegate() {
    @Override public void onInitializeAccessibilityEvent(View host,
        android.view.accessibility.AccessibilityEvent event) {
      super.onInitializeAccessibilityEvent(host, event);
      event.setClassName(GBOARD_KEY_CLASS);
      if (event.getEventType() == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) {
        event.setEnabled(true);
      }
    }

    @Override public void onInitializeAccessibilityNodeInfo(View host,
        android.view.accessibility.AccessibilityNodeInfo info) {
      super.onInitializeAccessibilityNodeInfo(host,info);
      info.setClassName(GBOARD_KEY_CLASS);
      if (Build.VERSION.SDK_INT >= 29 && entryKeys.contains(host)) info.setTextEntryKey(true);
    }

    @Override public void sendAccessibilityEvent(View host, int eventType) {
      // Only lock clickable=false on HOVER_ENTER (128).
      // Do NOT re-enable clickable=true on HOVER_EXIT (256) mid-slide — that triggers Jieshuo clicks on crossed keys!
      if (gboardHoverModeActive()
          && eventType == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) {
        host.setClickable(false);
      }
      super.sendAccessibilityEvent(host, eventType);
    }

    @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
      if (action != android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
        return super.performAccessibilityAction(host,action,args);
      if (!currentEntry(host)) return false;
      if (scroller!=null) scroller.panelInput.accessibilityClick(host);
      if (host == lastHoverCommitKey && SystemClock.uptimeMillis() - lastHoverCommitMs < HOVER_DEDUP_MS) {
        lastHoverCommitKey = null;
        return true;
      }
      accessibilityClick = true;
      try {
        return super.performAccessibilityAction(host,action,args);
      } finally {
        resetTiming();
      }
    }
  };

  void layoutPanel(PanelInput panel) { panel.layout(directKeys,Ui.dp(this,gap)+1); }
  private long releasedAt=-1, receivedAt=-1;
  void beginRelease(long eventTime) {
    receivedAt=SystemClock.uptimeMillis();
    releasedAt=eventTime;
  }
  void endRelease() { releasedAt=receivedAt=-1; }

  boolean currentEntry(View key) {
    if (voiceRunning || destroyed || !directKeys.contains(key)) return false;
    for (View v=key; v!=null; ) {
      if (!v.isEnabled() || v.getVisibility()!=View.VISIBLE) return false;
      if (v==root) return true;
      ViewParent parent=v.getParent();
      v=parent instanceof View ? (View)parent : null;
    }
    return false;
  }

  boolean gboardHoverModeActive() {
    return !destroyed
        && (!voiceRunning || inlineLiveMode)
        && ModelStore.option(this, "lift_to_type", true)
        && keySpeech != null
        && keySpeech.readerActive();
  }

  void onHoverKeyEnter(View v) {
    if (v == null || destroyed) return;
    exitedKey = null;
    exitNs = -1;
    if (v != lastHoverCommitKey || SystemClock.uptimeMillis() - lastHoverCommitMs > 180L) {
      lastHoverCommitKey = null;
    }
    if (v != mic && voiceRunning && !inlineLiveMode) return;
    v.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
    // Avoid double-speaking/stuttering on mic button when screen reader hover announces it already.
    if (v != mic) exploreKey(v);
  }

  void onHoverKeyExit(View v) {
    if (v == null) return;
    if (!secretField()) {
      exitedKey = v;
      exitNs = SystemClock.elapsedRealtimeNanos();
    }
  }

  private void toggleVoiceDebounced() {
    long now = SystemClock.uptimeMillis();
    if (lastMicToggleMs >= 0 && now - lastMicToggleMs < MIC_DEBOUNCE_MS) return;
    lastMicToggleMs = now;
    if (voiceRunning) requestVoiceStop();
    else startVoice();
  }

  void commitHoverKey(View v) {
    if (v == null || destroyed) return;
    if (v == mic) {
      // Never toggle clickable/longClickable on mic so Accessibility focus stays reliably on mic!
      press(v);
      toggleVoiceDebounced();
      return;
    }
    if (voiceRunning) return;
    if (!v.isEnabled() || v.getVisibility() != View.VISIBLE) return;
    v.setClickable(false);
    v.setLongClickable(false);
    lastHoverCommitKey = v;
    lastHoverCommitMs = SystemClock.uptimeMillis();
    inHoverCommit = true;
    try {
      releaseKey(v);
    } finally {
      inHoverCommit = false;
      final View restore = v;
      ui.postDelayed(() -> {
        if (!destroyed && !gboardHoverModeActive()) {
          restore.setClickable(true);
          restore.setLongClickable(true);
        }
      }, 180L);
    }
  }

  private <T extends View> T entry(T key) {
    entryKeys.add(key);
    directKeys.add(key);
    key.setAccessibilityDelegate(entryDelegate);
    return key;
  }

  long longPressDelayMs() {
    String key = keySpeech != null && keySpeech.readerActive() ? "a11y_long_press_ms" : "long_press_ms";
    String fallback = keySpeech != null && keySpeech.readerActive() ? "600" : "350";
    try {
      return Math.max(200, Math.min(1200, Long.parseLong(ModelStore.saved(this, key, fallback))));
    } catch (Exception e) {
      return 350;
    }
  }

  boolean scrubDeleteEnabled() {
    return !destroyed && !voiceRunning && !secretField() && ModelStore.option(this, "scrub_delete", true);
  }

  boolean flickSymbolsEnabled() {
    return !destroyed && !voiceRunning && page == 0 && ModelStore.option(this, "flick_symbols", false);
  }

  boolean hasCharPopup(View v) {
    String[] alts = charPopups.get(v);
    return alts != null && alts.length > 0;
  }

  boolean insertFlickSymbol(View v) {
    String[] alts = charPopups.get(v);
    if (alts == null || alts.length == 0) return false;
    return insert(alts[0]);
  }

  void showKeyPreview(View v) {
    if (secretField() || !ModelStore.option(this, "key_popup", true) || !isCharacterKey(v) || !(v instanceof Button)) {
      hideKeyPreview();
      return;
    }
    try {
      CharSequence txt = ((Button) v).getText();
      if (txt == null || txt.length() == 0 || txt.length() > 2) return;
      Palette p = Palette.of(this);
      if (keyPreviewPopup == null) {
        keyPreviewText = new TextView(this);
        keyPreviewText.setGravity(Gravity.CENTER);
        keyPreviewText.setTextSize(28);
        keyPreviewText.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        keyPreviewPopup = new PopupWindow(keyPreviewText, Ui.dp(this, 56), Ui.dp(this, 56), false);
        keyPreviewPopup.setTouchable(false);
        keyPreviewPopup.setClippingEnabled(false);
      }
      keyPreviewText.setText(txt);
      keyPreviewText.setTextColor(p.text);
      keyPreviewText.setBackground(Ui.keySurface(this, p.panel, p.accent));
      int[] loc = new int[2];
      v.getLocationInWindow(loc);
      int x = loc[0] + (v.getWidth() - Ui.dp(this, 56)) / 2;
      int y = loc[1] - Ui.dp(this, 62);
      if (keyPreviewPopup.isShowing()) {
        keyPreviewPopup.update(x, y, Ui.dp(this, 56), Ui.dp(this, 56));
      } else if (root != null && root.getWindowToken() != null) {
        keyPreviewPopup.showAtLocation(root, Gravity.NO_GRAVITY, x, y);
      }
    } catch (RuntimeException ignored) {
    }
  }

  void hideKeyPreview() {
    if (keyPreviewPopup != null && keyPreviewPopup.isShowing()) {
      try {
        keyPreviewPopup.dismiss();
      } catch (RuntimeException ignored) {
      }
    }
  }

  private void dismissCharPopup() {
    if (charChooserPopup != null && charChooserPopup.isShowing()) {
      try {
        charChooserPopup.dismiss();
      } catch (RuntimeException ignored) {
      }
    }
  }

  boolean showCharPopup(View anchor) {
    String[] alts = charPopups.get(anchor);
    if (alts == null || alts.length == 0 || root == null || root.getWindowToken() == null) return false;
    try {
      dismissCharPopup();
      Palette p = Palette.of(this);
      LinearLayout strip = new LinearLayout(this);
      strip.setOrientation(LinearLayout.HORIZONTAL);
      strip.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
      strip.setBackground(Ui.keySurface(this, p.panel, p.accent));
      for (String alt : alts) {
        Button b = Ui.button(this, alt);
        b.setMinimumWidth(Ui.dp(this, 44));
        b.setMinWidth(Ui.dp(this, 44));
        b.setTextSize(20);
        b.setOnClickListener(
            v -> {
              dismissCharPopup();
              if (insert(alt) && page == 0 && shift && !caps) {
                shift = false;
                updateCase();
              }
            });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46));
        lp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        strip.addView(b, lp);
      }
      strip.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
      int pw = strip.getMeasuredWidth();
      int ph = strip.getMeasuredHeight();
      charChooserPopup = new PopupWindow(strip, pw, ph, true);
      charChooserPopup.setOutsideTouchable(true);
      int[] loc = new int[2];
      anchor.getLocationInWindow(loc);
      int screenW = getResources().getDisplayMetrics().widthPixels;
      int x = Math.max(Ui.dp(this, 4), Math.min(screenW - pw - Ui.dp(this, 4), loc[0] + (anchor.getWidth() - pw) / 2));
      int y = Math.max(0, loc[1] - ph - Ui.dp(this, 6));
      charChooserPopup.showAtLocation(root, Gravity.NO_GRAVITY, x, y);
      sounds.touch(false);
      return true;
    } catch (RuntimeException ignored) {
      return false;
    }
  }

  private void runKey(View v, Runnable action) {
    if (voiceRunning || destroyed) return;
    // Block duplicate synthetic click / ACTION_CLICK that Jieshuo sends right after our hover-exit commit.
    if (!inHoverCommit && v == lastHoverCommitKey && SystemClock.uptimeMillis() - lastHoverCommitMs < HOVER_DEDUP_MS) {
      lastHoverCommitKey = null;
      return;
    }
    if (!entryKeys.contains(v)) {
      press(v);
      action.run();
      return;
    }
    if (v != space) resetSpace();
    if (!secretField()) {
      clickNs=SystemClock.elapsedRealtimeNanos();
      hoverGap=exitedKey==v && exitNs>=0 ? clickNs-exitNs : -1;
    }
    try {
      action.run(); // Deliver the character before vibration and other feedback.
      if (!releasing) sounds.touch(isCharacterKey(v));
    } finally {
      resetTiming();
    }
  }

  private void committed() {
    if (clickNs>=0 && !secretField()) {
      long sent=SystemClock.uptimeMillis();
      KeyTiming.record(SystemClock.elapsedRealtimeNanos()-clickNs,accessibilityClick,hoverGap);
      if (!accessibilityClick && releasedAt>=0) KeyTiming.direct(receivedAt-releasedAt,sent-receivedAt);
    }
    clickNs=-1;
  }

  private final Set<View> padKeys = new HashSet<>();
  private ImageButton delete, enterKey;
  private long firstSpaceTime = -1;
  private InputConnection firstSpaceField;

  private void resetSpace() {
    firstSpaceTime = -1;
    firstSpaceField = null;
  }
  private final Map<View, String> actions = new IdentityHashMap<>();

  private boolean enabled(String key) {
    return ModelStore.option(this, key, false);
  }

  boolean readerOwnsGestures() {
    return keySpeech != null && keySpeech.readerActive()
        && !ModelStore.option(this,"reader_direct_gestures",false);
  }

  boolean canExplore() {
    return !destroyed
        && !voiceRunning
        && enabled("slide_input")
        && !readerOwnsGestures();
  }

  boolean isCharacterKey(View v) {
    return padKeys.contains(v) || (v != shiftControl && v != delete && v != space && v.getParent() instanceof LinearLayout
        && ((LinearLayout) v.getParent()).getParent() == grid);
  }

  private boolean speakable() {
    return keySpeech != null
        && !secretField()
        && !voiceRunning
        && !keySpeech.suppressed();
  }

  private void say(String text) {
    say(text, "key_speech");
  }

  private void say(String text, String option) {
    if (text != null && speakable() && ModelStore.option(this, option, "key_speech".equals(option))) {
      keySpeech.setActive(true);
      keySpeech.feedback(text, lang(), option);
    }
  }

  void stopExploring() {
    if (keySpeech != null) keySpeech.stop();
  }

  void exploreKey(View v) {
    boolean character = isCharacterKey(v);
    sounds.touch(character);
    if (!speakable() || !ModelStore.option(this, "key_speech", true)) return;
    String label = String.valueOf(v.getContentDescription()), l = lang();
    if (v == switcher) label = SpokenKeys.local(l, "Сменить язык", "Иваз кардани забон", "Change language");
    else if ("halfSpace".equals(v.getTag())) label=SpokenKeys.symbol("‌",l);
    else if (v == space) label = SpokenKeys.symbol(" ", l);
    else if (v == delete) label = SpokenKeys.local(l, "Удалить", "Нест кардан", "Delete");
    else if (v == shiftControl) label = SpokenKeys.local(l, "Регистр", "Регистр", "Shift");
    else if (v instanceof Button) {
      String text = ((Button) v).getText().toString();
      if ((text.length() == 1 && (character || v.getParent() == bottom))
          || (character && page == 2)) label = SpokenKeys.symbol(text, l);
      else if (v.getParent() == root.getChildAt(0)) label = text;
    } else {
      String action = actions.get(v);
      if (action != null)
        switch (action) {
          case "mic":
            label = SpokenKeys.local(l, "Диктовка", "Дикта", "Dictation");
            break;
          case "settings":
            label = SpokenKeys.local(l, "Настройки", "Танзимот", "Settings");
            break;
          case "clipboard":
            label = SpokenKeys.local(l, "Буфер обмена", "Буфери мубодила", "Clipboard");
            break;
          default:
            if (l.equals("en")) label = action;
        }
    }
    say(label);
  }

  void releaseKey(View v) {
    releasing = true;
    try {
      v.performClick();
    } finally {
      releasing = false;
    }
  }

  private void press(View v) {
    if (v != space) resetSpace();
    if (!releasing) sounds.touch(isCharacterKey(v));
  }

  private void cancelTouch() {
    resetSpace();
    resetTiming();
    if (scroller != null) scroller.cancelGesture();
  }

  private final Handler ui = new Handler();
  private Sounds sounds;
  private SelfSpeech keySpeech;
  private boolean shown = false, shift = false, caps = false;
  private int page = 0, generation = 0;
  private long shiftAt = 0;
  private final ArrayList<Button> letters = new ArrayList<Button>();
  private volatile boolean recording = false, stopRequested = false, cancelRequested = false;
  private volatile AudioRecord recorder;
  private final Object captureLock = new Object();
  private boolean destroyed;

  private TextView voiceState, voiceText;
  private ImageButton mic, shiftControl;
  private int gap = 1;
  private int safeBottom = 0;

  private String t(String ru, String tg) {
    return Ui.t(this, ru, tg);
  }

  private String lang() {
    return ModelStore.saved(this, "layout", "tg");
  }

  private int height() {
    try {
      return Math.max(48, Math.min(80, Integer.parseInt(ModelStore.saved(this, "height", "48"))));
    } catch (Exception e) {
      return 48;
    }
  }

  @Override
  public void onCreate() {
    super.onCreate();
    sounds = new Sounds(this);
    keySpeech = new SelfSpeech(this);
    try {
      clipboardManager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
      if (clipboardManager != null) {
        clipboardManager.addPrimaryClipChangedListener(clipListener);
        ClipboardHelper.recordCurrentClip(this);
      }
    } catch (RuntimeException ignored) {
    }
  }

  @Override
  public View onCreateInputView() {
    cancelTouch();
    scroller = new TouchBoard(this);
    scroller.setFillViewport(false);
    scroller.setBackgroundColor(Palette.of(this).bg);
    scroller.setClipToPadding(false);
    safeBottom = Ui.dp(this, 12);
    scroller.setPadding(0, 0, 0, safeBottom);
    scroller.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          int bottom =
              android.os.Build.VERSION.SDK_INT >= 30
                  ? insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
                  : insets.getStableInsetBottom();
          int next = Math.max(Ui.dp(this, 12), bottom);
          if (safeBottom != next) {
            safeBottom = next;
            v.setPadding(0, 0, 0, safeBottom);
            resize();
          }
          return insets;
        });
    build();
    return scroller;
  }

  private List<Object> rendered;
  private List<Object> appearance() {
    ClipboardHelper.ClipSnapshot pending =
        (!secretField() && ModelStore.option(this, "auto_paste_chip", true))
            ? ClipboardHelper.readUnconsumed(this, ModelStore.number(this, "clipboard_retention_min", 60))
            : null;
    return Arrays.<Object>asList(page,lang(),ModelStore.saved(this,"tg_layout_variant","gboard"),
        Ui.tj(this),enterAction(),voiceLanguage(),height(),
        Palette.index(this),Palette.batterySaverActive(this),Palette.borders(this),
        Palette.gap(this),Palette.radius(this),Palette.fontScale(this),
        ModelStore.option(this,"number_row",true),
        ModelStore.option(this,"number_row_password",true),
        ModelStore.option(this,"toolbar_clipboard",true),
        ModelStore.option(this,"toolbar_settings",true),
        ModelStore.option(this,"heavy_letters",false),
        ModelStore.option(this,"highlight_tajik_letters",false),
        ModelStore.option(this,"hold_enter_emoji",true),
        ModelStore.option(this,"show_comma_key",true),
        ModelStore.option(this,"show_period_key",true),
        ModelStore.option(this,"show_emoji_key",false),
        pending == null ? "" : pending.sig,
        ModelStore.saved(this,"voice_engine","offline"),
        secretField());
  }

  private void build() {
    if (scroller == null) return;
    cancelTouch();
    dismissCharPopup();
    hideKeyPreview();
    actions.clear();
    charPopups.clear();
    gap = Palette.gap(this);
    Palette palette = Palette.of(this);
    scroller.setBackgroundColor(palette.bg);
    scroller.scrollTo(0, 0);
    root = Ui.column(this);
    root.setPadding(Ui.dp(this, 2), Ui.dp(this, 5), Ui.dp(this, 2), Ui.dp(this, 3));
    scroller.removeAllViews();
    scroller.addView(root, new ScrollView.LayoutParams(-1, -2));
    LinearLayout bar = row();
    bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    root.addView(bar);
    boolean fa = lang().equals("fa");
    float fScale = Palette.fontScale(this);
    shiftControl = null;
    delete = switcher = null;
    directKeys.clear();
    entryKeys.clear();
    padKeys.clear();
    if (page == PAD) {
      changePageKey(bar, "😊", t("Эмодзи","Шаклакҳо"), 1, 2);
      if (!fa) icon(bar,"caps",caps ? t("Снять фиксацию регистра","Қулфи ҳарфҳоро кушодан")
          : t("Зафиксировать заглавные буквы","Ҳарфҳои калонро қулф кардан"),1,()->{
        caps=!caps;
        shift=caps;
        page=0;
        build();
        sounds.key("modifier");
      });
      icon(bar,"keyboard",t("Выбрать клавиатуру Android","Интихоби клавиатураи Android"),1,()->
          ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
    }
    else if (page != 0) changePageKey(bar, lettersLabel(), t("Вернуться к буквам", "Бозгашт ба ҳарфҳо"), 1, 0);
    if (ModelStore.option(this, "toolbar_clipboard", true))
      icon(
          bar,
          "clipboard",
          t("Буфер обмена и редактирование", "Буфери мубодила ва таҳрир"),
          1,
          () -> showEditPanel());
    if (ModelStore.option(this, "toolbar_settings", true))
      icon(bar, "settings", t("Настройки", "Танзимот"), 1, () -> settings(false));
    if (page == 0 && !secretField() && ModelStore.option(this, "auto_paste_chip", true)) {
      int maxAge = ModelStore.number(this, "clipboard_retention_min", 60);
      final ClipboardHelper.ClipSnapshot snap = ClipboardHelper.readUnconsumed(this, maxAge);
      if (snap != null) {
        String chip = ClipboardHelper.chipLabel(snap.text, 16);
        final Button[] holder = new Button[1];
        Button cb = key(bar, chip, t("Вставить: ", "Гузоштан: ") + chip, 2.4f, () -> {
          if (insert(snap.text)) {
            ClipboardHelper.markConsumed(this, snap.sig);
            if (holder[0] != null) holder[0].setVisibility(View.GONE);
            rendered = appearance();
          }
        });
        holder[0] = cb;
        cb.setBackground(Ui.states(this, palette.tint, true));
        cb.setTextColor(palette.accent);
        fit(cb, Math.round(13 * fScale));
      }
    }
    if (page != PAD && page != 0) addDelete(bar,1);
    mic = icon(bar, "mic", "", 1, () -> {});
    lastMicLabel = "";
    mic.setOnClickListener(
        v -> {
          press(v);
          toggleVoiceDebounced();
        });
    updateVoiceControl();
    extra = Ui.column(this);
    extra.setVisibility(View.GONE);
    root.addView(extra);
    grid = Ui.column(this);
    root.addView(grid);
    letters.clear();
    boolean showDigits = ModelStore.option(this, "number_row", true)
        || (secretField() && ModelStore.option(this, "number_row_password", true));
    if (page == 0 && showDigits) {
      LinearLayout digits = row();
      grid.addView(digits);
      for (int i = 1; i <= 10; i++) symbolKey(digits, KeyLayouts.digit(lang(),i), 1, Math.round(24 * fScale));
    }
    if (page == PAD) {
      numberPad();
    } else if (page == 2) {
      String[] emojis = {
        "😀", "😊", "😂", "😍", "😘", "😎", "🤔", "😢", "😭", "😡", "👍", "🙏", "❤️", "🎉", "👋",
        "✅", "🌹", "🤝", "🤗", "🙂", "💐"
      };
      for (int i = 0; i < emojis.length; i++) {
        if (i % 7 == 0) grid.addView(row());
        final String e = emojis[i];
        entry(key(
            (LinearLayout) grid.getChildAt(grid.getChildCount() - 1),
            e,
            SpokenKeys.symbol(e, Ui.tj(this) ? "tg" : "ru"),
            1,
            () -> insert(e)));
      }
    } else {
      String[] rows = page == 0
          ? KeyLayouts.letters(lang(), ModelStore.saved(this, "tg_layout_variant", "gboard"))
          : KeyLayouts.symbols(page == 3);
      if (fa && page == 1) {
        rows = new String[] {"۱۲۳۴۵۶۷۸۹۰", "@#€_&-+()/", "*\"'؛:!?،"};
      }
      if (page == 1 || page == 3) {
        LinearLayout er = row();
        grid.addView(er);
        for (String em : KeyLayouts.QUICK_EMOJIS) {
          final String e = em;
          Button eb = entry(key(er, e, SpokenKeys.symbol(e, Ui.tj(this) ? "tg" : "ru"), 1, () -> insert(e)));
          eb.setMinWidth(0);
          eb.setMinimumWidth(0);
          eb.setPadding(0, 0, 0, 0);
          fit(eb, 22);
        }
      }
      boolean secDigits = ModelStore.option(this, "secondary_digits", true);
      boolean secSymbols = ModelStore.option(this, "secondary_symbols", false);
      boolean highlightTj = page == 0 && lang().equals("tg") && ModelStore.option(this, "highlight_tajik_letters", false);
      int max = 0;
      for (String r : rows) max = Math.max(max, r.length());
      for (int ri = 0; ri < rows.length; ri++) {
        String chars = rows[ri];
        LinearLayout r = row();
        grid.addView(r);
        boolean last = ri == rows.length - 1;
        boolean symLast = (page == 1 || page == 3) && last;
        // Keep horizontal margins compact so dense rows (12-15 keys) never clip or squish!
        int gapH = chars.length() >= 13 ? Math.min(gap, 1)
            : chars.length() >= 11 ? Math.min(gap, 2)
            : Math.min(gap, 3);
        float edgePad = 0f;
        if (!last && page == 0 && chars.length() <= 9 && max >= 10) edgePad = 0.25f;
        if (symLast) {
          Button symToggle = changePageKey(
              r,
              page == 1 ? "=\\<" : "?123",
              page == 1 ? t("Дополнительные символы", "Аломатҳои иловагӣ") : t("Основные символы", "Аломатҳои асосӣ"),
              1.4f,
              page == 1 ? 3 : 1);
          fit(symToggle, 15);
        } else if (last && page == 0) {
          if (fa) halfSpace(r, 1.4f);
          else addShift(r, 1.4f);
        } else if (edgePad > 0f) spacer(r, edgePad);
        for (int i = 0; i < chars.length(); i++) {
          final String ch = chars.substring(i, i + 1);
          final int rowIdx = ri, colIdx = i;
          Button b =
              key(
                  r,
                  page == 0 ? caseOf(ch) : ch,
                  page == 0 ? caseOf(ch) : SpokenKeys.symbol(ch, Ui.tj(this) ? "tg" : "ru"),
                  1,
                  () -> {
                    if (insert(page == 0 ? caseOf(ch) : ch) && page == 0 && shift && !caps) {
                      shift = false;
                      updateCase();
                    }
                  });
          LinearLayout.LayoutParams klp = (LinearLayout.LayoutParams) b.getLayoutParams();
          klp.setMargins(Ui.dp(this, gapH), Ui.dp(this, gap), Ui.dp(this, gapH), Ui.dp(this, gap));
          b.setLayoutParams(klp);
          b.setMinWidth(0);
          b.setMinimumWidth(0);
          entry(b);
          int hPad = chars.length() > 10 ? 0 : Ui.dp(this, 1);
          b.setPadding(hPad, 0, hPad, 0);
          b.setSingleLine(true);
          fit(b, Math.round((chars.length() >= 14 ? 22 : 26) * fScale));
          b.setTypeface(android.graphics.Typeface.DEFAULT);
          if (page == 0 && ModelStore.option(this, "heavy_letters", false))
            b.setTypeface(null, android.graphics.Typeface.BOLD);
          if (highlightTj && KeyLayouts.TAJIK_SPECIAL.contains(ch)) {
            b.setTextColor(palette.accent);
            b.setBackground(Ui.states(this, palette.tint));
          }
          if (page == 0) {
            b.setTag(ch);
            letters.add(b);
            String[] alts = KeyLayouts.longPress(lang(), ch, rowIdx, colIdx, secDigits, secSymbols);
            if (alts.length > 0) {
              charPopups.put(b, alts);
              b.setOnLongClickListener(v -> showCharPopup(v));
            }
          }
        }
        if (last) addDelete(r, 1.4f);
        else if (edgePad > 0f) spacer(r, edgePad);
      }
    }
    bottom = row();
    bottom.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    root.addView(bottom);
    if (page == PAD) {
      changePageKey(bottom, lettersLabel(), t("Вернуться к буквам", "Бозгашт ба ҳарфҳо"), 1.5f, 0);
      symbolKey(bottom,",",1,26);
      changePageKey(bottom, "!?#", t("Символы", "Аломатҳо"), 1.4f, 1);
      symbolKey(bottom,"0",2.4f,32);
      symbolKey(bottom,"=",1.4f,25);
      symbolKey(bottom,".",1,26);
    } else if (page == 1 || page == 3) {
      Button back = changePageKey(bottom, lettersLabel(), t("Вернуться к буквам", "Бозгашт ба ҳарфҳо"), 1.55f, 0);
      back.setBackground(Ui.states(this, palette.panel, true));
      symbolKey(bottom, page == 3 ? "<" : ",", 1, 24);
      Button numPad = changePageKey(bottom, "1234", t("Крупные цифры", "Рақамҳои калон"), 1.25f, PAD);
      fit(numPad, 14);
      addSpace(bottom, t("Пробел", "Фосила"), 4.05f);
      symbolKey(bottom, page == 3 ? ">" : ".", 1, 24);
    } else {
      boolean showComma = ModelStore.option(this, "show_comma_key", true);
      boolean showPeriod = ModelStore.option(this, "show_period_key", true);
      boolean showEmojiKey = ModelStore.option(this, "show_emoji_key", false);
      Button mode = changePageKey(bottom, "?123",
          t("Цифры и символы","Рақамҳо ва аломатҳо"), 1.55f, 1);
      mode.setBackground(Ui.states(this, palette.panel, true));
      if (showComma) symbolKey(bottom, fa ? "،" : ",", 1, 26);
      if (showEmojiKey) {
        changePageKey(bottom, "😊", t("Эмодзи","Шаклакҳо"), 1, 2);
      } else {
        addGlobe(bottom);
      }
      float spaceWeight = 4.3f + (showComma ? 0f : 1f) + (showPeriod ? 0f : 1f);
      addSpace(bottom, KeyLayouts.title(lang()), spaceWeight);
      if (showPeriod) symbolKey(bottom, ".", 1, 26);
    }
    String kind = "enter";
    switch (enterAction()) {
      case EditorInfo.IME_ACTION_SEARCH:
        kind = "search";
        break;
      case EditorInfo.IME_ACTION_SEND:
        kind = "send";
        break;
      case EditorInfo.IME_ACTION_DONE:
        kind = "done";
        break;
      case EditorInfo.IME_ACTION_GO:
      case EditorInfo.IME_ACTION_NEXT:
        kind = "next";
        break;
      case EditorInfo.IME_ACTION_PREVIOUS:
        kind = "previous";
        break;
    }
    enterKey = icon(bottom, kind, enterLabel(), 1.5f, () -> enter());
    if (ModelStore.option(this,"hold_enter_emoji",true)) {
      enterKey.setOnLongClickListener(v -> {
        if (voiceRunning || destroyed || v!=enterKey) return true;
        press(v);
        page = 2;
        build();
        sounds.key("modifier");
        announce(t("Эмодзи","Шаклакҳо"));
        announceCommand(lang(),"Эмодзи","Шаклакҳо","Emoji");
        return true;
      });
      enterKey.setAccessibilityDelegate(new View.AccessibilityDelegate() {
        @Override public void onInitializeAccessibilityNodeInfo(View view,
            android.view.accessibility.AccessibilityNodeInfo node) {
          super.onInitializeAccessibilityNodeInfo(view,node);
          node.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
              android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,
              t("Открыть эмодзи","Кушодани шаклакҳо")));
        }
      });
    }
    enterKey.setBackground(Ui.states(this, palette.accent, true));
    ((KeyIcon) enterKey.getDrawable()).color(palette.ink);
    updateShift();
    rendered=appearance();
    resize();
  }

  private void halfSpace(LinearLayout row,float weight) {
    Button b=key(row,"نیم",t("Полупробел","Нимфосила"),weight,()->{
      if(insert("‌") && !releasing) say(SpokenKeys.symbol("‌","fa"));
    });
    b.setBackground(Ui.states(this,Palette.of(this).panel));
    b.setTag("halfSpace");
    entry(b);
  }

  private void addShift(LinearLayout row, float weight) {
    shiftControl = icon(row, "shift", t("Заглавные буквы", "Ҳарфҳои калон"), weight, this::toggleShift);
  }

  private void addDelete(LinearLayout row, float weight) {
    delete = icon(row, "delete", t("Удалить предыдущий символ", "Нест кардани аломати пешина"), weight, this::backspace);
    enableDeleteHold(delete);
  }

  private void addGlobe(LinearLayout row) {
    switcher = icon(row, "globe", t("Сменить язык. Сейчас ", "Иваз кардани забон. Ҳозир ")
        + VoiceCatalog.name(lang()), 1, this::changeLanguage);
  }

  private void addSpace(LinearLayout row, String title, float weight) {
    if (page == PAD) {
      space = icon(row, "space", t("Пробел", "Фосила"), weight, this::typeSpace);
    } else {
      Button label = key(row, title, t("Пробел", "Фосила"), weight, this::typeSpace);
      fit(label,21);
      label.setTypeface(android.graphics.Typeface.DEFAULT);
      space = label;
    }
    entry(space);
    space.setOnLongClickListener(v -> {
      resetSpace();
      ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
      return true;
    });
  }

  private Button changePageKey(LinearLayout row,String title,String desc,float weight,int next) {
    Button b=key(row,title,desc,weight,()->{page=next; build();});
    directKeys.add(b);
    b.setAccessibilityDelegate(entryDelegate);
    b.setBackground(Ui.states(this,Palette.of(this).panel));
    fit(b,18);
    return b;
  }

  private Button symbolKey(LinearLayout row,String text,float weight,int size) {
    Button b=key(row,text,SpokenKeys.symbol(text,Ui.tj(this) ? "tg" : "ru"),weight,()->insert(text));
    b.setTypeface(android.graphics.Typeface.DEFAULT);
    fit(b,size);
    entry(b);
    if(page==PAD) padKeys.add(b);
    return b;
  }

  private int rowPixels() { return Ui.dp(this,height()) + 2 * Ui.dp(this,gap); }

  // Four operators fit alongside three taller digit rows. All are independent buttons.
  private void numberPad() {
    LinearLayout body = row(), ops = Ui.column(this), numbers = Ui.column(this);
    int total=4*rowPixels();
    grid.addView(body,new LinearLayout.LayoutParams(-1,total));
    body.addView(ops,new LinearLayout.LayoutParams(0,total,1.5f));
    body.addView(numbers,new LinearLayout.LayoutParams(0,total,8.7f));
    for (String op : new String[]{"+","-","*","/"}) {
      LinearLayout line=row();
      ops.addView(line);
      Button b=symbolKey(line,op,1,25);
      b.setBackground(Ui.states(this,Palette.of(this).panel));
    }
    for (int r=0;r<3;r++) {
      LinearLayout line=row();
      numbers.addView(line);
      for (int col=1;col<=3;col++) symbolKey(line,String.valueOf(r*3+col),2.4f,34);
      if (r==0) symbolKey(line,"%",1.5f,27).setBackground(Ui.states(this,Palette.of(this).panel));
      else if (r==1) addSpace(line,"",1.5f);
      else addDelete(line,1.5f);
      int pixels=(r+1)*total/3-r*total/3;
      for(int i=0;i<line.getChildCount();i++)
        line.getChildAt(i).getLayoutParams().height=pixels-2*Ui.dp(this,gap);
    }
  }

  private int bodyRows() { return page == PAD || grid == null ? 4 : grid.getChildCount(); }

  private int keyboardHeight() {
    int count = bodyRows();
    int wanted =
        (count + 2) * (Ui.dp(this, height()) + 2 * Ui.dp(this, gap))
            + Ui.dp(this, 5)
            + Ui.dp(this, 3)
            + safeBottom;
    int available = (int) (getResources().getDisplayMetrics().heightPixels * .75);
    return Math.min(wanted, available);
  }

  private void resize() {
    if (scroller == null) return;
    int h = keyboardHeight();
    android.view.ViewGroup.LayoutParams lp = scroller.getLayoutParams();
    if (lp == null) scroller.setLayoutParams(new android.widget.FrameLayout.LayoutParams(-1, h));
    else if (lp.height != h) {
      lp.height = h;
      scroller.setLayoutParams(lp);
    }
  }

  private void spacer(LinearLayout row, float weight) {
    Space v = new Space(this);
    v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(
        v, new LinearLayout.LayoutParams(0, Ui.dp(this, height()) + 2 * Ui.dp(this, gap), weight));
  }

  private String lettersLabel() {
    return lang().equals("fa") ? "ابپ" : lang().equals("en") ? "ABC" : "АБВ";
  }

  private ImageButton icon(
      LinearLayout row, String kind, String label, float weight, Runnable action) {
    ImageButton b = Ui.icon(this, kind, label);
    actions.put(b, kind);
    b.setOnClickListener(v -> runKey(v,action));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, height()), weight);
    int gH = Math.min(gap, 2);
    lp.setMargins(Ui.dp(this, gH), Ui.dp(this, gap), Ui.dp(this, gH), Ui.dp(this, gap));
    row.addView(b, lp);
    return b;
  }

  private void toggleShift() {
    long now = SystemClock.uptimeMillis();
    if (shift && !caps && now - shiftAt < 500) {
      caps = true;
      shift = true;
    } else {
      shift = !shift;
      caps = false;
    }
    shiftAt = now;
    updateCase();
    announce(shiftControl.getContentDescription().toString());
    if (caps) announceCommand(lang(),"Заглавные буквы зафиксированы","Ҳарфҳои калон қулф шудаанд","Caps lock on");
    else if (shift) announceCommand(lang(),"Заглавные буквы включены","Ҳарфҳои калон фаъоланд","Shift on");
    else announceCommand(lang(),"Заглавные буквы выключены","Ҳарфҳои калон хомӯшанд","Shift off");
    sounds.key("modifier");
  }

  private void updateShift() {
    if (shiftControl == null) return;
    String desc =
        caps
            ? t("Заглавные буквы зафиксированы", "Ҳарфҳои калон қулф шудаанд")
            : shift
                ? t("Заглавные буквы включены", "Ҳарфҳои калон фаъоланд")
                : t("Заглавные буквы выключены", "Ҳарфҳои калон хомӯшанд");
    shiftControl.setContentDescription(desc);
    shiftControl.setImageDrawable(new KeyIcon(caps ? "caps" : "shift"));
    shiftControl.setBackground(
        Ui.states(this, shift ? Palette.of(this).accent : Palette.of(this).panel));
    ((KeyIcon) shiftControl.getDrawable())
        .color(shift ? Palette.of(this).ink : Palette.of(this).text);
  }

  View deleteTarget() {
    if (!shown || destroyed || voiceRunning || delete==null || !delete.isEnabled()) return null;
    for (View v=delete; v!=null; ) {
      if (v.getVisibility()!=View.VISIBLE) return null;
      if (v==root) return delete;
      ViewParent parent=v.getParent();
      v=parent instanceof View ? (View)parent : null;
    }
    return null;
  }

  boolean deleteStep() {
    resetSpace();
    return backspace();
  }

  // A standalone accessibility long-click has no matching finger-up event.
  // Never start an open-ended repeat from it.
  private void enableDeleteHold(ImageButton b) {
    b.setMinimumWidth(0);
    b.setOnLongClickListener(v -> {
      if (v!=deleteTarget()) return false;
      if (scroller!=null) scroller.cancelGesture();
      if (secretField()) { backspace(); return true; }
      confirmDeletePrefix();
      return true;
    });
    b.setAccessibilityDelegate(new View.AccessibilityDelegate() {
      @Override public void onInitializeAccessibilityEvent(View view,
          android.view.accessibility.AccessibilityEvent event) {
        super.onInitializeAccessibilityEvent(view, event);
        event.setClassName(GBOARD_KEY_CLASS);
      }
      @Override public void onInitializeAccessibilityNodeInfo(View view,
          android.view.accessibility.AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(view,node);
        node.setClassName(GBOARD_KEY_CLASS);
        if (!secretField()) node.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
            android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,
            t("Удалить до курсора с подтверждением","То курсор бо тасдиқ нест кардан")));
      }
      @Override public void sendAccessibilityEvent(View host, int eventType) {
        if (gboardHoverModeActive()
            && eventType == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) {
          host.setClickable(false);
        }
        super.sendAccessibilityEvent(host, eventType);
      }
      @Override public boolean performAccessibilityAction(View view,int action,Bundle args) {
        if (action==android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
          if (view!=deleteTarget()) return false;
          if (view == lastHoverCommitKey && SystemClock.uptimeMillis() - lastHoverCommitMs < HOVER_DEDUP_MS) {
            lastHoverCommitKey = null;
            return true;
          }
          if (scroller!=null && scroller.cancelDeleteForClick()) return true;
        }
        return super.performAccessibilityAction(view,action,args);
      }
    });
  }

  private void confirmDeletePrefix() {
    final InputConnection target=getCurrentInputConnection();
    if (target==null || extra==null) return;
    cancelTouch();
    final int ticket=generation;
    grid.setVisibility(View.GONE);
    bottom.setVisibility(View.GONE);
    root.getChildAt(0).setVisibility(View.GONE);
    extra.removeAllViews();
    extra.setMinimumHeight(bodyRows()*rowPixels());
    extra.setGravity(Gravity.CENTER_VERTICAL);
    extra.setVisibility(View.VISIBLE);
    final LinearLayout panel=extra;
    String title=t("Удалить текст до курсора?","Матн то курсор нест шавад?");
    panel.addView(Ui.text(this,title,18));
    LinearLayout cancel=row(),confirm=row();
    panel.addView(cancel);panel.addView(confirm);
    String no=t("Отмена","Бекор кардан"),yes=t("Удалить до курсора","То курсор нест кардан");
    key(cancel,no,no,1,this::build);
    key(confirm,yes,yes,1,()->{
      if (extra!=panel || confirm.getParent()!=panel || ticket!=generation || !shown || destroyed
          || voiceRunning || target!=getCurrentInputConnection() || secretField()) return;
      boolean ok=false;
      try {
        CharSequence selected=target.getSelectedText(0);
        if (selected==null || selected.length()==0) {
          CharSequence prefix=target.getTextBeforeCursor(65536,0);
          if (prefix!=null && prefix.length()>0 && prefix.length()<65536)
            ok=target.deleteSurroundingText(prefix.length(),0);
        }
      } catch (RuntimeException ignored) {}
      build();
      if (ok) sounds.key("delete");
      announce(ok ? t("Текст удалён","Матн нест шуд") :
          t("Не удалось удалить. Проверьте курсор и выделение.","Нест нашуд. Курсор ва интихобро санҷед."));
    });
    scroller.scrollTo(0,0);
    announce(title);
  }

  private void contextAction(int id) {
    InputConnection c = getCurrentInputConnection();
    if (c == null) return;
    boolean ok = c.performContextMenuAction(id);
    announce(
        ok
            ? t("Готово", "Омода")
            : t("Поле не поддерживает это действие", "Майдон ин амалро дастгирӣ намекунад"));
    if (ok) sounds.key("modifier");
  }

  View enterShortcut() {
    if (destroyed || voiceRunning || enterKey == null || !enterKey.isLongClickable()
        || readerOwnsGestures()) return null;
    return enterKey;
  }

  View spaceKey() {
    return space;
  }

  boolean cursorGestureEnabled() {
    return !destroyed && !voiceRunning && ModelStore.option(this,"space_cursor",true)
        && !readerOwnsGestures();
  }

  private void moveCursor(int key) {
    moveBy(key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1, false);
  }

  void moveBy(int distance, boolean gesture) {
    resetSpace();
    if (distance == 0 || destroyed || voiceRunning) return;
    InputConnection c = getCurrentInputConnection();
    if (c == null) return;
    int steps = Math.max(-32, Math.min(32, distance));
    boolean speak = !secretField() && speakable() && ModelStore.option(this,"key_speech",true)
        && ModelStore.option(this,"cursor_echo",true);
    if (speak) {
      try {
        CursorControl.Result result = CursorControl.move(c, steps);
        if (result != null) {
          if (result.moved && gesture) sounds.touch(true);
          if (result.crossed != null && c == getCurrentInputConnection() && !secretField())
            say(SpokenKeys.symbol(result.crossed,lang()));
          return;
        }
      } catch (RuntimeException ignored) {
        // Some editors only implement key events.
      }
    }
    if (c != getCurrentInputConnection()) return;
    int key = steps < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
    try {
      for (int i=0; i<Math.abs(steps); i++) {
        boolean down = c.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        boolean up = c.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        if (!down || !up) break;
        if (gesture && i == 0) sounds.touch(true);
      }
    } catch (RuntimeException ignored) {
      // The input connection may have closed while dispatching.
    }
  }

  private void showEditPanel() {
    if (extra.getVisibility() == View.VISIBLE && grid.getVisibility() == View.GONE && !clipEditMode) {
      build();
      return;
    }
    clipEditMode = false;
    clipSelectedIds.clear();
    ClipboardHelper.recordCurrentClip(this);
    renderClipboardPanel();
  }

  private void renderClipboardPanel() {
    Palette p = Palette.of(this);
    grid.setVisibility(View.GONE);
    bottom.setVisibility(View.GONE);
    root.getChildAt(0).setVisibility(View.GONE);
    extra.setMinimumHeight(bodyRows() * rowPixels() + Ui.dp(this, height()));
    extra.setGravity(Gravity.TOP);
    extra.removeAllViews();
    extra.setVisibility(View.VISIBLE);

    // Header bar (Gboard-style): Back | Title / "Выбрано: N" | On/Off switch | Edit pencil
    LinearLayout header = row();
    header.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 4));
    Button backBtn = key(header, "←", t("Закрыть буфер обмена", "Пӯшидани буфери мубодила"), 1.0f, () -> {
      if (clipEditMode) {
        clipEditMode = false;
        clipSelectedIds.clear();
        renderClipboardPanel();
      } else {
        build();
      }
    });
    backBtn.setBackground(Ui.states(this, p.panel, true));
    fit(backBtn, 20);

    String titleText = clipEditMode
        ? (t("Выбрано: ", "Интихобшуда: ") + clipSelectedIds.size())
        : t("Буфер обмена", "Буфери мубодила");
    TextView title = Ui.text(this, titleText, 16);
    title.setTypeface(null, android.graphics.Typeface.BOLD);
    title.setTextColor(p.text);
    header.addView(title, new LinearLayout.LayoutParams(0, -2, 3.6f));

    if (clipEditMode) {
      boolean hasSel = !clipSelectedIds.isEmpty();
      Button pinBtn = key(header, "📌", t("Закрепить или открепить", "Мустаҳкам кардан ё кушодан"), 1.0f, () -> {
        if (clipSelectedIds.isEmpty()) return;
        List<ClipboardHelper.ClipItem> all = ClipboardHelper.loadItems(this, ModelStore.number(this, "clipboard_retention_min", 60));
        boolean anyUnpinned = false;
        for (ClipboardHelper.ClipItem it : all) {
          if (clipSelectedIds.contains(it.id) && !it.pinned) { anyUnpinned = true; break; }
        }
        ClipboardHelper.setPinned(this, clipSelectedIds, anyUnpinned);
        clipSelectedIds.clear();
        clipEditMode = false;
        announce(anyUnpinned ? t("Закреплено", "Мустаҳкам шуд") : t("Откреплено", "Кушода шуд"));
        renderClipboardPanel();
      });
      pinBtn.setEnabled(hasSel);
      Button delBtn = key(header, "🗑", t("Удалить выбранные", "Нест кардани интихобшуда"), 1.0f, () -> {
        if (clipSelectedIds.isEmpty()) return;
        ClipboardHelper.deleteItems(this, clipSelectedIds);
        clipSelectedIds.clear();
        clipEditMode = false;
        announce(t("Удалено", "Нест шуд"));
        renderClipboardPanel();
      });
      delBtn.setEnabled(hasSel);
    } else {
      boolean histOn = ClipboardHelper.isHistoryEnabled(this);
      Switch sw = new Switch(this);
      sw.setChecked(histOn);
      sw.setContentDescription(t("История буфера обмена", "Таърихи буфери мубодила"));
      sw.setOnCheckedChangeListener((btn, checked) -> {
        ClipboardHelper.setHistoryEnabled(this, checked);
        renderClipboardPanel();
      });
      header.addView(sw, new LinearLayout.LayoutParams(-2, Ui.dp(this, 44)));
      Button editBtn = key(header, "✎", t("Редактировать буфер обмена", "Таҳрири буфери мубодила"), 1.0f, () -> {
        clipEditMode = true;
        clipSelectedIds.clear();
        renderClipboardPanel();
      });
      editBtn.setBackground(Ui.states(this, p.panel, true));
      fit(editBtn, 19);
    }
    extra.addView(header);

    // Scrollable 2-column grid of Pinned + Recent items
    ScrollView listScroll = new ScrollView(this);
    LinearLayout listBody = Ui.column(this);
    listScroll.addView(listBody, new ScrollView.LayoutParams(-1, -2));
    int maxAge = ModelStore.number(this, "clipboard_retention_min", 60);
    boolean histOn = ClipboardHelper.isHistoryEnabled(this);
    List<ClipboardHelper.ClipItem> items = histOn
        ? ClipboardHelper.loadItems(this, maxAge)
        : new ArrayList<ClipboardHelper.ClipItem>();

    if (!histOn) {
      listBody.addView(Ui.text(this, t("История буфера обмена выключена.", "Таърихи буфери мубодила хомӯш аст."), 14));
    } else if (items.isEmpty()) {
      listBody.addView(Ui.text(this, t("Пока пусто. Скопируйте любой текст.", "Ҳоло холӣ аст. Матнеро нусхабардорӣ кунед."), 14));
    } else {
      List<ClipboardHelper.ClipItem> pinned = new ArrayList<ClipboardHelper.ClipItem>();
      List<ClipboardHelper.ClipItem> recent = new ArrayList<ClipboardHelper.ClipItem>();
      for (ClipboardHelper.ClipItem it : items) {
        if (it.pinned) pinned.add(it);
        else recent.add(it);
      }
      if (!pinned.isEmpty()) addClipSection(listBody, t("Закреплённые", "Мустаҳкамшуда"), pinned, p);
      if (!recent.isEmpty()) addClipSection(listBody, t("Недавние", "Навтарин"), recent, p);
    }
    int gridHeight = Math.max(Ui.dp(this, 140), bodyRows() * rowPixels() - Ui.dp(this, 56));
    extra.addView(listScroll, new LinearLayout.LayoutParams(-1, gridHeight));

    // Entity extraction chips (OTP / phone / email / URL)
    if (!secretField() && ModelStore.option(this, "entity_extraction", true)) {
      String clip = ClipboardHelper.readLatest(this, maxAge);
      List<ClipboardHelper.Entity> entities = ClipboardHelper.extractEntities(clip);
      if (!entities.isEmpty()) {
        LinearLayout er = row();
        extra.addView(er);
        for (ClipboardHelper.Entity en : entities) {
          String prefix = "otp".equals(en.kind) ? "🔑 " : "phone".equals(en.kind) ? "📞 " : "email".equals(en.kind) ? "✉ " : "🔗 ";
          Button eb = key(er, prefix + ClipboardHelper.chipLabel(en.value, 16), en.value, 1, () -> {
            insert(en.value);
            build();
          });
          eb.setBackground(Ui.states(this, p.tint, true));
          eb.setTextColor(p.accent);
        }
      }
    }

    // Compact quick-edit actions bar
    LinearLayout actionsRow = row();
    extra.addView(actionsRow);
    key(actionsRow, t("Копировать", "Нусха"), t("Копировать выделенный текст", "Нусхабардории матни интихобшуда"), 1.2f, () -> contextAction(android.R.id.copy));
    key(actionsRow, t("Вырезать", "Буридан"), t("Вырезать выделенный текст", "Буридани матни интихобшуда"), 1.1f, () -> contextAction(android.R.id.cut));
    key(actionsRow, t("Всё", "Ҳама"), t("Выделить весь текст", "Интихоби тамоми матн"), 0.8f, () -> contextAction(android.R.id.selectAll));
    key(actionsRow, t("Отмена", "Бекор"), t("Отменить последнее изменение", "Бекор кардани охирин тағйир"), 1.0f, () -> performUndo());
    key(actionsRow, "←", t("Курсор влево", "Курсор ба чап"), 0.7f, () -> moveCursor(KeyEvent.KEYCODE_DPAD_LEFT));
    key(actionsRow, "→", t("Курсор вправо", "Курсор ба рост"), 0.7f, () -> moveCursor(KeyEvent.KEYCODE_DPAD_RIGHT));
    ui.post(() -> scroller.smoothScrollTo(0, 0));
  }

  private void addClipSection(LinearLayout parent, String label, List<ClipboardHelper.ClipItem> list, Palette p) {
    TextView h = Ui.text(this, label, 13);
    h.setTextColor(p.muted);
    h.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 2));
    parent.addView(h);
    for (int i = 0; i < list.size(); i += 2) {
      LinearLayout pair = row();
      pair.setGravity(Gravity.TOP);
      parent.addView(pair);
      addClipCard(pair, list.get(i), p);
      if (i + 1 < list.size()) {
        addClipCard(pair, list.get(i + 1), p);
      } else {
        Space sp = new Space(this);
        pair.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
      }
    }
  }

  private void addClipCard(LinearLayout pair, ClipboardHelper.ClipItem item, Palette p) {
    boolean selected = clipEditMode && clipSelectedIds.contains(item.id);
    String preview = item.text.length() > 80 ? item.text.substring(0, 80) + "…" : item.text;
    String badge = (item.pinned ? "📌 " : "") + (selected ? "✓ " : "");
    Button card = Ui.button(this, badge + preview);
    card.setMinWidth(0);
    card.setMinimumWidth(0);
    card.setMaxLines(3);
    card.setSingleLine(false);
    card.setGravity(Gravity.START | Gravity.TOP);
    card.setTextSize(13);
    card.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
    card.setBackground(Ui.keySurface(this, selected ? p.tint : p.card, selected ? p.accent : p.border));
    card.setTextColor(selected ? p.accent : p.text);
    card.setContentDescription((item.pinned ? t("Закреплено. ", "Мустаҳкамшуда. ") : "") + preview);
    card.setOnClickListener(v -> {
      press(v);
      if (clipEditMode) {
        if (clipSelectedIds.contains(item.id)) clipSelectedIds.remove(item.id);
        else clipSelectedIds.add(item.id);
        announce(t("Выбрано: ", "Интихобшуда: ") + clipSelectedIds.size());
        renderClipboardPanel();
      } else {
        if (insert(item.text)) {
          ClipboardHelper.markCurrentConsumed(this);
          sounds.key("click");
          build();
        }
      }
    });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 78), 1f);
    int m = Ui.dp(this, 3);
    lp.setMargins(m, m, m, m);
    pair.addView(card, lp);
  }

  private void performUndo() {
    InputConnection c = getCurrentInputConnection();
    if (c == null) return;
    ClipboardHelper.UndoEntry entry = clipHelper.popUndo();
    if (entry == null) {
      announce(t("Нечего отменять", "Чизе барои бекор кардан нест"));
      return;
    }
    try {
      if (entry.isInsert) {
        CharSequence before = c.getTextBeforeCursor(entry.text.length(), 0);
        if (before != null && entry.text.contentEquals(before)) {
          c.deleteSurroundingText(entry.text.length(), 0);
          sounds.key("delete");
        }
      } else {
        c.commitText(entry.text, 1);
        sounds.key("click");
      }
    } catch (RuntimeException ignored) {
    }
  }

  private LinearLayout row() {
    LinearLayout r = new LinearLayout(this);
    r.setOrientation(0);
    r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    r.setGravity(Gravity.CENTER);
    return r;
  }

  private Button key(LinearLayout r, String text, String desc, float weight, Runnable action) {
    Button b = Ui.button(this, text);
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
    b.setSingleLine(true);
    b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
    fit(b, text.length() == 1 ? 22 : page == 2 && text.codePointAt(0) > 255 ? 23 : 15);
    b.setContentDescription(desc);
    b.setOnClickListener(v -> runKey(v,action));
    int gH = Math.min(gap, 2);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, height()), weight);
    lp.setMargins(Ui.dp(this, gH), Ui.dp(this, gap), Ui.dp(this, gH), Ui.dp(this, gap));
    r.addView(b, lp);
    return b;
  }

  private void fit(Button b, int max) {
    b.setHorizontallyScrolling(false);
    b.setMaxLines(1);
    b.setEllipsize(null);
    int hi = Math.max(12, Math.min(42, max));
    b.setAutoSizeTextTypeUniformWithConfiguration(
        8, hi, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
  }

  private String caseOf(String s) {
    return shift ? s.toUpperCase(java.util.Locale.ROOT) : s;
  }

  private void updateCase() {
    updateShift();
    for (Button b : letters) {
      String ch = caseOf((String) b.getTag());
      b.setText(ch);
      b.setContentDescription(ch);
    }
  }

  boolean stopFieldReading() {
    if (keySpeech==null || !keySpeech.reading()) return false;
    keySpeech.stop();
    return true;
  }

  private boolean edgeAllowed() {
    return shown && !destroyed && !secretField() && ModelStore.option(this,"edge_gestures",true)
        && !readerOwnsGestures();
  }

  boolean edgeStart(int y) {
    if (grid==null || bottom==null || !edgeAllowed()) return false;
    View body=grid.getVisibility()==View.VISIBLE ? grid : extra;
    return body!=null && body.getVisibility()==View.VISIBLE && y>=body.getTop() && y<body.getBottom();
  }

  private void edgeNotice(String ru,String tg,String en) {
    if (!speakable() || !ModelStore.option(this,"edge_feedback",true)) return;
    keySpeech.setActive(true);
    keySpeech.edgeNotice(lang(),ru,tg,en);
  }

  void edgeAction(int direction,boolean reading,boolean recording) {
    if (!edgeAllowed() || voiceRunning!=recording) return;
    String command=ModelStore.saved(this,EdgeSwipe.keys[direction],EdgeSwipe.actions[direction]);
    if ("none".equals(command) || (voiceRunning && !"voice".equals(command))) return;
    resetSpace();
    sounds.edge();
    switch(command) {
      case "voice":
        if (voiceRunning) requestVoiceStop();
        else startVoice();
        break;
      case "clipboard":
        boolean open=grid.getVisibility()!=View.VISIBLE;
        showEditPanel();
        if (open) edgeNotice("Клавиатура","Клавиатура","Keyboard");
        else edgeNotice("Буфер обмена","Буфери мубодила","Clipboard");
        break;
      case "language": changeLanguage(true); break;
      case "read":
        if (reading) edgeNotice("Чтение остановлено","Хондан қатъ шуд","Reading stopped");
        else readField();
        break;
    }
  }

  private void readField() {
    InputConnection c=getCurrentInputConnection();
    if (c==null || !edgeAllowed() || voiceRunning || keySpeech==null) return;
    try {
      ExtractedTextRequest request=new ExtractedTextRequest();
      request.hintMaxChars=16384;
      ExtractedText snapshot=c.getExtractedText(request,0);
      if (snapshot==null || snapshot.text==null) {
        edgeNotice("Поле недоступно для чтения","Матни майдон дастрас нест","Text unavailable");
        return;
      }
      if (!edgeAllowed() || c!=getCurrentInputConnection() || voiceRunning) return;
      CharSequence content=snapshot.text;
      int count=Math.min(content.length(),16384);
      if (count>0 && Character.isHighSurrogate(content.charAt(count-1))) count--;
      String text=content.subSequence(0,count).toString().trim();
      if (text.isEmpty()) {
        edgeNotice("Поле пустое","Майдон холӣ аст","Empty field");
        return;
      }
      keySpeech.setActive(true);
      keySpeech.readField(text,lang());
    } catch (RuntimeException ignored) {
      edgeNotice("Не удалось прочитать поле","Матн хонда нашуд","Unable to read text");
    }
  }

  private void changeLanguage() { changeLanguage(false); }

  private void changeLanguage(boolean byGesture) {
    String l = lang();
    String next = KeyLayouts.next(l);
    getSharedPreferences("amin", 0).edit().putString("layout", next).apply();
    page = 0;
    shift = false;
    caps = false;
    build();
    sounds.key("modifier");
    String name = VoiceCatalog.name(next);
    announce(name);
    String ru=next.equals("fa") ? "Персидский" : SpokenKeys.local(next,"Русский","Таджикский","Английский");
    String tg=next.equals("fa") ? "Форсӣ" : SpokenKeys.local(next,"Русӣ","Тоҷикӣ","Англисӣ");
    String en=next.equals("fa") ? "Persian" : SpokenKeys.local(next,"Russian","Tajik","English");
    if (byGesture) edgeNotice(ru,tg,en);
    else announceCommand(next,ru,tg,en);
  }

  private boolean insert(String s) {
    InputConnection c = getCurrentInputConnection();
    if (c == null) return false;
    try {
      if (compositionPossible) compositionPossible = !c.finishComposingText();
      String out = s;
      if (!secretField() && s.length() == 1 && ",.!?:;،؟".indexOf(s.charAt(0)) >= 0
          && ModelStore.option(this, "autospace_after_punctuation", false)) {
        out = s + " ";
      }
      boolean ok = c.commitText(out, 1);
      if (ok) {
        committed();
        if (!secretField()) clipHelper.recordInsert(out);
        sounds.key("click");
        if (!releasing && keySpeech != null && !secretField()
            && (SelfSpeechRules.isLetter(s) || (s.length()==1 && Character.isDigit(s.charAt(0)))))
          keySpeech.typed(s, lang());
        if (!caps && page == 0 && !lang().equals("fa") && !secretField()
            && ModelStore.option(this, "auto_capitalization", false)
            && (s.contains(".") || s.contains("!") || s.contains("?") || s.contains("\n"))) {
          shift = true;
          updateCase();
        }
      }
      return ok;
    } catch (Exception e) {
      announce(t("Не удалось вставить текст", "Матн гузошта нашуд"));
      return false;
    }
  }

  void deleteWord() {
    InputConnection c = getCurrentInputConnection();
    if (c == null || secretField()) return;
    try {
      CharSequence before = c.getTextBeforeCursor(64, 0);
      if (before == null || before.length() == 0) return;
      String s = before.toString();
      int end = s.length();
      int i = end;
      while (i > 0 && Character.isWhitespace(s.charAt(i - 1))) i--;
      while (i > 0 && !Character.isWhitespace(s.charAt(i - 1))) i--;
      int len = end - i;
      if (len > 0) {
        String removed = s.substring(i);
        if (c.deleteSurroundingText(len, 0)) {
          clipHelper.recordDelete(removed);
          sounds.key("delete");
        }
      }
    } catch (RuntimeException ignored) {
    }
  }

  // Only replace the space that this keyboard just inserted in the same editor.
  private boolean replaceFirstSpace(InputConnection c) {
    boolean batch=false, removed=false;
    try {
      CharSequence selected=c.getSelectedText(0);
      if (selected!=null && selected.length()!=0) return false;
      CharSequence prev=c.getTextBeforeCursor(1,0);
      if (prev==null || !" ".contentEquals(prev) || c!=getCurrentInputConnection() || secretField()) return false;
      batch=c.beginBatchEdit();
      if (!c.deleteSurroundingText(1,0)) return false;
      removed=true;
      if (!c.commitText(". ",1)) {
        c.commitText("  ",1);
        return true;
      }
    } catch (RuntimeException ignored) {
      if (removed) {
        try { c.commitText(" ",1); } catch (RuntimeException closed) {}
      }
      return removed;
    } finally {
      if (batch) {
        try { c.endBatchEdit(); } catch (RuntimeException closed) {}
      }
    }
    committed();
    sounds.key("click");
    say(SpokenKeys.symbol(".",lang()));
    return true;
  }

  @Override public void onUpdateSelection(int oldStart,int oldEnd,int start,int end,int from,int to) {
    super.onUpdateSelection(oldStart,oldEnd,start,end,from,to);
    if (from>=0 && to>=from) compositionPossible=true;
    if (start!=end || (oldEnd>=0 && start!=oldEnd+1 && start!=oldEnd)) resetSpace();
  }

  private void typeSpace() {
    InputConnection c = getCurrentInputConnection();
    if (c == null) return;
    long now=SystemClock.uptimeMillis();
    boolean shortcut=ModelStore.option(this,"double_space_dot",true) && !secretField();
    boolean twice=shortcut && c==firstSpaceField && firstSpaceTime>=0 && now-firstSpaceTime<=450;
    resetSpace();
    if (twice && replaceFirstSpace(c)) return;
    String word = null;
    if (enabled("read_word") && speakable()) {
      try {
        CharSequence selected = c.getSelectedText(0);
        if (selected == null || selected.length() == 0)
          word = SpokenKeys.word(c.getTextBeforeCursor(65, 0));
      } catch (RuntimeException ignored) {
      }
    }
    if (insert(" ") && c == getCurrentInputConnection()) {
      if (shortcut) {
        firstSpaceTime=now;
        firstSpaceField=c;
      }
      if (word!=null) say(word,"read_word");
    }
  }

  private boolean backspace() {
    InputConnection c = getCurrentInputConnection();
    if (c == null) return false;
    try {
      boolean feedback = enabled("read_delete") && speakable();
      boolean secret = secretField();
      CharSequence selected = c.getSelectedText(0);
      String removed = null;
      boolean ok;
      if (selected != null && selected.length() > 0) {
        if (feedback && Character.codePointCount(selected, 0, selected.length()) == 1)
          removed = selected.toString();
        ok = c.commitText("", 1);
      } else {
        int lookback = secret ? 2 : (feedback ? 32 : 8);
        CharSequence before = c.getTextBeforeCursor(lookback, 0);
        if (before == null || before.length() == 0) return false;
        String suffix = before.toString();
        int len = suffix.length();
        // Fast path for single ASCII/BMP character without allocating BreakIterator.
        char last = suffix.charAt(len - 1);
        int start;
        if (last != '\u200c' && last < 0xD800 && (len < 2 || suffix.charAt(len - 2) < 0x0300)) {
          start = len - 1;
        } else if (suffix.endsWith("\u200c")) {
          start = len - 1;
        } else {
          if (charIterator == null) {
            charIterator = android.icu.text.BreakIterator.getCharacterInstance(Locale.ROOT);
          }
          charIterator.setText(suffix);
          start = charIterator.preceding(len);
          if (start < 0 || (start == 0 && len == lookback))
            start = suffix.offsetByCodePoints(len, -1);
        }
        removed = suffix.substring(start);
        int delChars = len - start;
        ok = c.deleteSurroundingText(delChars, 0);
      }
      if (ok) {
        if (removed != null && !secret) clipHelper.recordDelete(removed);
        sounds.key("delete");
        if (feedback && c == getCurrentInputConnection()) say(SpokenKeys.deleted(removed, lang()), "read_delete");
      }
      return ok;
    } catch (Exception ignored) {
      return false;
    }
  }

  private int enterAction() {
    EditorInfo e = getCurrentInputEditorInfo();
    if (e == null || (e.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0)
      return EditorInfo.IME_ACTION_NONE;
    return e.imeOptions & EditorInfo.IME_MASK_ACTION;
  }

  private String enterLabel() {
    switch (enterAction()) {
      case EditorInfo.IME_ACTION_SEND:
        return t("Отправить", "Фиристодан");
      case EditorInfo.IME_ACTION_SEARCH:
        return t("Поиск", "Ҷустуҷӯ");
      case EditorInfo.IME_ACTION_DONE:
        return t("Готово", "Омода");
      case EditorInfo.IME_ACTION_GO:
        return t("Перейти", "Гузаштан");
      case EditorInfo.IME_ACTION_NEXT:
        return t("Следующее поле", "Майдони навбатӣ");
      case EditorInfo.IME_ACTION_PREVIOUS:
        return t("Предыдущее поле", "Майдони пешина");
      default:
        return t("Новая строка", "Сатри нав");
    }
  }

  private void enter() {
    InputConnection c = getCurrentInputConnection();
    if (c == null) return;
    int action = enterAction();
    boolean ok;
    if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED)
      ok = c.performEditorAction(action);
    else ok = c.commitText("\n", 1);
    if (ok) sounds.key("modifier");
  }

  private void paste() {
    try {
      ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
      if (!cm.hasPrimaryClip()
          || cm.getPrimaryClip() == null
          || cm.getPrimaryClip().getItemCount() == 0) {
        announce(t("Буфер обмена пуст", "Буфери мубодила холӣ аст"));
        return;
      }
      CharSequence text = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
      if (text != null) {
        if (insert(text.toString())) ClipboardHelper.markCurrentConsumed(this);
      }
    } catch (Exception e) {
      announce(t("Буфер обмена недоступен", "Буфери мубодила дастрас нест"));
    }
  }

  private void settings(boolean microphone) {
    settings(microphone, microphone ? "voice" : null);
  }

  private void settings(boolean microphone, String section) {
    Intent in = new Intent(this, SettingsActivity.class);
    if (section != null) in.putExtra("settings_tab", section);
    if ("models".equals(section)) in.putExtra("voice_model_missing", true);
    in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    in.putExtra("microphone", microphone);
    startActivity(in);
  }

  private void announceCommand(String preferred,String ru,String tg,String en) {
    if (speakable() && ModelStore.option(this, "key_speech", true)) {
      keySpeech.setActive(true);
      keySpeech.notice(preferred,ru,tg,en);
    }
  }

  private void announce(String s) {
    if (root != null) root.announceForAccessibility(s);
  }

  @Override
  public void onStartInput(EditorInfo info, boolean restarting) {
    cancelTouch();
    super.onStartInput(info, restarting);
    compositionPossible=true;
    boolean secure = secretField(info) || secretField();
    if (keySpeech != null) keySpeech.stop();
    if (!restarting || secure) {
      generation++;
      cancelVoice();
      shift = false;
      caps = false;
      int kind = info == null ? 0 : (info.inputType & android.text.InputType.TYPE_MASK_CLASS);
      page = kind == android.text.InputType.TYPE_CLASS_NUMBER || kind == android.text.InputType.TYPE_CLASS_PHONE ? PAD : 0;
    }
  }

  private void maybeAutoCap(EditorInfo info) {
    if (caps || page != 0 || lang().equals("fa") || secretField(info)
        || !ModelStore.option(this, "auto_capitalization", false)) return;
    InputConnection c = getCurrentInputConnection();
    if (c == null || info == null) return;
    try {
      int mode = c.getCursorCapsMode(info.inputType);
      boolean want = mode != 0;
      if (want != shift) {
        shift = want;
        updateCase();
      }
    } catch (RuntimeException ignored) {
    }
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting) {
    super.onStartInputView(info, restarting);
    if (!secretField(info)) ClipboardHelper.recordCurrentClip(this);
    boolean reuse = restarting && !secretField(info) && !voiceRunning && rendered!=null
        && grid!=null && grid.getVisibility()==View.VISIBLE && extra.getVisibility()==View.GONE
        && mic.isEnabled() && rendered.equals(appearance());
    if (!reuse && (!voiceRunning || cancelRequested)) build();
    maybeAutoCap(info);
    if (keySpeech != null) keySpeech.setActive(true);
    if (!restarting && !voiceRunning && !secretField(info)
        && ModelStore.option(this, "auto_start_dictation", false)) {
      ui.postDelayed(() -> {
        if (shown && !voiceRunning && !secretField()) startVoice();
      }, 220);
    }
  }

  @Override
  public boolean onEvaluateFullscreenMode() {
    return false;
  }

  @Override
  public void onWindowShown() {
    super.onWindowShown();
    if (!shown) {
      shown = true;
      if (keySpeech != null) keySpeech.setActive(true);
      sounds.play("open");
    }
  }

  @Override
  public void onFinishInputView(boolean finishingInput) {
    cancelTouch();
    if (keySpeech != null) keySpeech.setActive(false);
    super.onFinishInputView(finishingInput);
  }

  @Override
  public void onWindowHidden() {
    if (shown) {
      shown = false;
      sounds.play("close");
    }
    if (keySpeech != null) keySpeech.setActive(false);
    page = 0;
    cancelVoice();
    cancelTouch();
    super.onWindowHidden();
  }

  @Override
  public void onFinishInput() {
    cancelTouch();
    page = 0;
    generation++;
    if (keySpeech != null) keySpeech.stop();
    cancelVoice();
    super.onFinishInput();
  }

  @Override
  public void onDestroy() {
    cancelTouch();
    dismissCharPopup();
    hideKeyPreview();
    if (clipboardManager != null) {
      try {
        clipboardManager.removePrimaryClipChangedListener(clipListener);
      } catch (RuntimeException ignored) {
      }
    }
    destroyed = true;
    cancelVoice();
    if (keySpeech != null) keySpeech.close();
    if (sounds != null) sounds.release();
    super.onDestroy();
  }

  private String voiceLanguage() {
    return VoiceCatalog.resolve(ModelStore.saved(this, "voice_language", "keyboard"), lang());
  }

  private void updateVoiceControl() {
    if (mic == null) return;
    boolean finishing = voiceRunning && (stopRequested || cancelRequested);
    boolean enabledNow = !finishing;
    String label =
        voiceRunning
            ? finishing
                ? t("Завершение голосового ввода", "Анҷоми воридкунии овозӣ")
                : t("Остановить голосовой ввод", "Боздоштани воридкунии овозӣ")
            : t("Начать голосовой ввод. Язык: ", "Оғози воридкунии овозӣ. Забон: ")
                + VoiceCatalog.name(voiceLanguage());
    if (!label.equals(lastMicLabel) || lastMicRunning != voiceRunning || lastMicEnabled != enabledNow) {
      lastMicLabel = label;
      lastMicRunning = voiceRunning;
      lastMicEnabled = enabledNow;
      mic.setContentDescription(label);
      mic.setImageDrawable(new KeyIcon(voiceRunning ? "stop" : "mic"));
      mic.setBackground(Ui.states(this, voiceRunning ? 0xffa51e42 : Palette.of(this).tint));
      ((KeyIcon) mic.getDrawable()).color(voiceRunning ? 0xffffffff : Palette.of(this).accent);
      mic.setEnabled(enabledNow);
      mic.setFocusable(true);
      mic.setClickable(enabledNow);
    }
  }

  private void requestVoiceStop() {
    if (!voiceRunning || stopRequested) return;
    Diagnostics.state(this, "dictation_stop_requested", "button", 0);
    stopRequested = true;
    stopRecorder();
    updateVoiceControl();
    if (voiceState != null) voiceState.setText(t("Обрабатываю запись", "Коркарди сабт"));
  }

  private void panel(String state) {
    LinearLayout toolbar = (LinearLayout) root.getChildAt(0);
    for (int i = 0; i < toolbar.getChildCount(); i++)
      toolbar.getChildAt(i).setEnabled(toolbar.getChildAt(i) == mic);
    extra.removeAllViews();
    extra.setGravity(Gravity.CENTER_VERTICAL);
    extra.setVisibility(View.VISIBLE);
    extra.setMinimumHeight(bodyRows()*rowPixels());
    grid.setVisibility(View.GONE);
    for (int i = 0; i < bottom.getChildCount(); i++)
      bottom.getChildAt(i).setEnabled(false);
    voiceState = Ui.text(this, state, 18);
    voiceState.setTextColor(Palette.of(this).accent);
    voiceState.setTypeface(null, android.graphics.Typeface.BOLD);
    voiceState.setCompoundDrawablesRelative(
        SettingsUi.glyph(this, "sounds", Palette.of(this).accent, 24), null, null, null);
    voiceState.setCompoundDrawablePadding(Ui.dp(this, 10));
    // Do not speak frequently changing text into the recording microphone.
    voiceState.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
    extra.addView(voiceState);
    voiceText = Ui.text(this, "", 17);
    voiceText.setMaxLines(2);
    extra.addView(voiceText);
    Button cancel = Ui.button(this, t("Отменить диктовку", "Бекор кардани дикта"));
    cancel.setOnClickListener(
        v -> {
          cancelVoice();
          updateVoiceControl();
          voiceState.setText(t("Отменено", "Бекор карда шуд"));
        });
    extra.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
    updateVoiceControl();
    scroller.scrollTo(0, 0);
    if (mic != null) {
      mic.post(() -> {
        if (mic != null && mic.isShown()) {
          mic.performAccessibilityAction(
              android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
      });
    }
  }

  private boolean secretField() {
    return secretField(getCurrentInputEditorInfo());
  }

  private static boolean secretField(EditorInfo info) {
    if (info == null) return false;
    int v = info.inputType & InputType.TYPE_MASK_VARIATION,
        cls = info.inputType & InputType.TYPE_MASK_CLASS;
    return (cls == InputType.TYPE_CLASS_TEXT
            && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        || (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
  }

  private void startVoice() {
    if (secretField()) {
      announce(
          t(
              "Голосовой ввод в поле пароля отключён",
              "Воридкунии овозӣ дар майдони рамз хомӯш аст"));
      return;
    }
    if (voiceRunning) return;
    final String engineMode = ModelStore.saved(this, "voice_engine", "offline");
    final boolean useCloud = "gemini_live".equals(engineMode) || "gemini_batch".equals(engineMode);
    if (useCloud) {
      if (ModelStore.saved(this, "gemini_api_key", "").trim().isEmpty()) {
        announce(t("Сначала введите API-ключ Gemini в настройках диктовки", "Аввал калиди API Gemini-ро дар танзимоти дикта ворид кунед"));
        settings(false, "voice");
        return;
      }
      if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        settings(true);
        return;
      }
      final int token = generation;
      final InputConnection target = getCurrentInputConnection();
      if (target == null) return;
      voiceRunning = true;
      if (keySpeech != null) keySpeech.setMuted(true);
      recording = false;
      stopRequested = false;
      cancelRequested = false;
      if ("gemini_live".equals(engineMode)) {
        boolean rt = ModelStore.option(this, "gemini_realtime_insert", true);
        if (rt) {
          // Keep the keyboard visible on screen — just turn mic button into red Stop!
          inlineLiveMode = true;
          updateVoiceControl();
        } else {
          inlineLiveMode = false;
          panel("Gemini Live — " + t("подготовка микрофона", "омодасозии микрофон"));
        }
        new Thread(() -> recognizeGeminiLive(lang(), token, target), "AminGeminiLive").start();
      } else {
        inlineLiveMode = false;
        panel("Gemini — " + t("подготовка микрофона", "омодасозии микрофон"));
        new Thread(() -> recognizeGeminiBatch(lang(), token, target), "AminGeminiBatch").start();
      }
      return;
    }
    final String language = voiceLanguage();
    final int model = VoiceCatalog.model(language);
    if (!ModelStore.available(this, model)) {
      announce(
          t("Сначала скачайте модель в настройках", "Аввал моделро дар танзимот боргирӣ кунед"));
      settings(false, "models");
      return;
    }
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) {
      settings(true);
      return;
    }
    final int token = generation;
    final InputConnection target = getCurrentInputConnection();
    if (target == null) return;
    Diagnostics.state(this, "dictation_started", language, model);
    voiceRunning = true;
    if (keySpeech != null) keySpeech.setMuted(true);
    recording = false;
    stopRequested = false;
    cancelRequested = false;
    panel(
        t("Подготовка микрофона и модели", "Омодасозии микрофон ва модел")
            + " — "
            + VoiceCatalog.name(language));
    new Thread(() -> recognize(model, language, token, target), "AminVoice").start();
  }

  private void stopRecorder() {
    synchronized (captureLock) {
      AudioRecord r = recorder;
      if (r != null)
        try {
          r.stop();
        } catch (Exception ignored) {
        }
      recording = false;
    }
  }

  private void cancelVoice() {
    if (voiceRunning) {
      cancelRequested = true;
      stopRequested = true;
      GeminiLiveEngine.LiveSession ls = liveSession;
      if (ls != null) { ls.close(); liveSession = null; }
      stopRecorder();
    }
  }

  private void startSignal(int token) throws InterruptedException {
    int delayMs = ModelStore.number(this, "voice_a11y_start_delay_ms", 250);
    if (!ModelStore.option(this, "voice_sounds", true)) delayMs = Math.min(delayMs, 200);
    final int waitMs = Math.max(0, Math.min(1200, delayMs));
    final java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
    ui.post(
        () -> {
          if (destroyed || token != generation || stopRequested || cancelRequested) {
            ready.countDown();
            return;
          }
          sounds.voice(true);
          if (waitMs <= 0) ready.countDown();
          else ui.postDelayed(() -> ready.countDown(), waitMs);
        });
    while (!ready.await(80, java.util.concurrent.TimeUnit.MILLISECONDS))
      if (stopRequested || cancelRequested) return;
  }

  private AudioRecord openMicWithOptions(boolean aecWanted) {
    int sr = 16000;
    int minBuf = Math.max(4096, AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2);
    boolean recSrc = ModelStore.option(this, "voice_rec_source", false);
    int primary = aecWanted ? MediaRecorder.AudioSource.VOICE_COMMUNICATION
        : (recSrc ? MediaRecorder.AudioSource.VOICE_RECOGNITION : MediaRecorder.AudioSource.MIC);
    int[] order = new int[] {primary, MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC};
    for (int src : order) {
      try {
        AudioRecord r = new AudioRecord(src, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf);
        if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
        r.release();
      } catch (RuntimeException ignored) {
      }
    }
    return null;
  }

  private float micGainFactor() {
    try {
      return Math.max(1.0f, Math.min(3.0f, Float.parseFloat(ModelStore.saved(this, "live_mic_gain", "1.0"))));
    } catch (Exception e) {
      return 1.0f;
    }
  }

  private void setBluetoothSco(boolean on) {
    if (!ModelStore.option(this, "use_bluetooth_mic", false)) return;
    try {
      AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
      if (am == null) return;
      if (on) { am.startBluetoothSco(); am.setBluetoothScoOn(true); }
      else { am.setBluetoothScoOn(false); am.stopBluetoothSco(); }
    } catch (RuntimeException ignored) {
    }
  }

  private void recognizeGeminiLive(String keyboardLang, int token, InputConnection target) {
    final boolean realtimeInsert = ModelStore.option(this, "gemini_realtime_insert", true);
    final boolean aecWanted = ModelStore.option(this, "live_aec_enabled", true);
    final float gain = micGainFactor();
    final int pause = VoiceCatalog.pauseSeconds(ModelStore.saved(this, "voice_pause", "0"));
    final java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(1);
    final StringBuilder finalBuf = new StringBuilder();
    final String[] errHolder = new String[] {""};
    final java.util.concurrent.atomic.AtomicBoolean liveDone = new java.util.concurrent.atomic.AtomicBoolean(false);
    final boolean[] hadComposing = new boolean[] {false};

    GeminiLiveEngine.LiveSession session =
        new GeminiLiveEngine.LiveSession(
            this,
            keyboardLang,
            new GeminiLiveEngine.Callback() {
              @Override
              public void onInterim(String finalText, String interimText) {
                if (cancelRequested || token != generation || liveDone.get()) return;
                final String shownText =
                    (finalText + (interimText.isEmpty() ? "" : (finalText.isEmpty() ? "" : " ") + interimText)).trim();
                ui.post(() -> {
                  if (token != generation || cancelRequested || liveDone.get()) return;
                  if (voiceText != null) voiceText.setText(shownText);
                  if (realtimeInsert && !shownText.isEmpty() && !secretField() && target == getCurrentInputConnection()) {
                    try {
                      // Single atomic composing replacement — never duplicates text!
                      target.setComposingText(shownText, 1);
                      hadComposing[0] = true;
                    } catch (RuntimeException ignored) {
                    }
                  }
                });
              }

              @Override
              public void onDone(String finalText, String diag, String error) {
                liveDone.set(true);
                lastVoiceDiag = diag;
                getSharedPreferences("amin", 0).edit().putString("last_gemini_diag", diag).apply();
                finalBuf.setLength(0);
                finalBuf.append(finalText);
                if (error != null && !error.isEmpty()) errHolder[0] = error;
                doneLatch.countDown();
              }
            });
    liveSession = session;
    session.start();

    AudioRecord audio = null;
    AcousticEchoCanceler aec = null;
    try {
      setBluetoothSco(true);
      audio = openMicWithOptions(aecWanted);
      if (audio == null) throw new IllegalStateException(t("Не удалось включить микрофон", "Микрофон фаъол нашуд"));
      if (aecWanted) {
        try {
          if (AcousticEchoCanceler.isAvailable()) {
            aec = AcousticEchoCanceler.create(audio.getAudioSessionId());
            if (aec != null) aec.setEnabled(true);
          }
        } catch (RuntimeException ignored) {
        }
      }
      startSignal(token);
      synchronized (captureLock) {
        if (stopRequested || cancelRequested) return;
        recorder = audio;
        audio.startRecording();
        recording = true;
      }
      ui.post(() -> {
        if (token == generation && voiceState != null && !stopRequested && !cancelRequested)
          voiceState.setText("Gemini Live · " + t("Слушаю", "Гӯш мекунам"));
      });
      short[] buf = new short[1024];
      VoiceEndpoint endpoint = new VoiceEndpoint(pause);
      while (!stopRequested && !cancelRequested) {
        int n = audio.read(buf, 0, buf.length);
        if (n <= 0) { if (n < 0) break; continue; }
        byte[] pcm = new byte[n * 2];
        for (int i = 0; i < n; i++) {
          int v = gain > 1.01f ? Math.max(-32768, Math.min(32767, Math.round(buf[i] * gain))) : buf[i];
          buf[i] = (short) v;
          pcm[i * 2] = (byte) (v & 0xff);
          pcm[i * 2 + 1] = (byte) ((v >> 8) & 0xff);
        }
        session.sendPcm16(pcm);
        if (endpoint.accept(buf, n)) stopRequested = true;
      }
      if (!cancelRequested) {
        ui.post(() -> {
          sounds.voice(false);
          if (token == generation && voiceState != null)
            voiceState.setText(t("Завершаю Gemini Live…", "Анҷоми Gemini Live…"));
        });
        session.endStream();
        doneLatch.await(16, java.util.concurrent.TimeUnit.SECONDS);
      }
    } catch (Throwable e) {
      if (!cancelRequested) errHolder[0] = ModelStore.message(e);
    } finally {
      stopRequested = true;
      synchronized (captureLock) {
        if (audio != null) {
          try { audio.stop(); } catch (Exception ignored) {}
          audio.release();
          if (recorder == audio) recorder = null;
        }
        recording = false;
      }
      if (aec != null) {
        try { aec.setEnabled(false); aec.release(); } catch (RuntimeException ignored) {}
      }
      setBluetoothSco(false);
      session.close();
      liveSession = null;
      final String fullText = finalBuf.toString().trim();
      final String err = errHolder[0];
      ui.post(() -> {
        liveDone.set(true);
        boolean wasInline = inlineLiveMode;
        inlineLiveMode = false;
        voiceRunning = false;
        if (keySpeech != null) keySpeech.setMuted(false);
        if (destroyed || !shown) return;
        boolean cancelled = cancelRequested;
        if (wasInline) updateVoiceControl();
        else build();
        try {
          if (token == generation && !secretField() && target == getCurrentInputConnection()) {
            if (realtimeInsert) {
              if (cancelled || fullText.isEmpty()) {
                if (hadComposing[0]) {
                  target.setComposingText("", 1);
                  target.finishComposingText();
                }
              } else {
                // Atomically replace any composing text with the single final string.
                target.setComposingText(fullText, 1);
                target.finishComposingText();
                clipHelper.recordInsert(fullText);
              }
            } else if (!cancelled && !fullText.isEmpty()) {
              target.commitText(fullText, 1);
              clipHelper.recordInsert(fullText);
            }
          }
        } catch (RuntimeException ignored) {
        }
        if (cancelled) message(t("Запись отменена", "Сабт бекор шуд"));
        else if (!err.isEmpty() && fullText.isEmpty()) message("Gemini Live: " + err);
        else if (fullText.isEmpty()) message(t("Речь не распознана", "Сухан шинохта нашуд"));
      });
    }
  }

  private void recognizeGeminiBatch(String keyboardLang, int token, InputConnection target) {
    final boolean aecWanted = ModelStore.option(this, "live_aec_enabled", true);
    final float gain = micGainFactor();
    final int pause = VoiceCatalog.pauseSeconds(ModelStore.saved(this, "voice_pause", "0"));
    AudioRecord audio = null;
    AcousticEchoCanceler aec = null;
    ByteArrayOutputStream pcmAll = new ByteArrayOutputStream();
    String err = "";
    String result = "";
    try {
      setBluetoothSco(true);
      audio = openMicWithOptions(aecWanted);
      if (audio == null) throw new IllegalStateException(t("Не удалось включить микрофон", "Микрофон фаъол нашуд"));
      if (aecWanted) {
        try {
          if (AcousticEchoCanceler.isAvailable()) {
            aec = AcousticEchoCanceler.create(audio.getAudioSessionId());
            if (aec != null) aec.setEnabled(true);
          }
        } catch (RuntimeException ignored) {
        }
      }
      startSignal(token);
      synchronized (captureLock) {
        if (stopRequested || cancelRequested) return;
        recorder = audio;
        audio.startRecording();
        recording = true;
      }
      ui.post(() -> {
        if (token == generation && voiceState != null && !stopRequested && !cancelRequested)
          voiceState.setText("Gemini · " + t("Слушаю", "Гӯш мекунам"));
      });
      short[] buf = new short[1024];
      VoiceEndpoint endpoint = new VoiceEndpoint(pause);
      while (!stopRequested && !cancelRequested) {
        int n = audio.read(buf, 0, buf.length);
        if (n <= 0) { if (n < 0) break; continue; }
        for (int i = 0; i < n; i++) {
          int v = gain > 1.01f ? Math.max(-32768, Math.min(32767, Math.round(buf[i] * gain))) : buf[i];
          buf[i] = (short) v;
          pcmAll.write(v & 0xff);
          pcmAll.write((v >> 8) & 0xff);
        }
        if (endpoint.accept(buf, n)) stopRequested = true;
      }
      if (!cancelRequested && pcmAll.size() > 0) {
        ui.post(() -> {
          sounds.voice(false);
          if (token == generation && voiceState != null)
            voiceState.setText(t("Отправка в Gemini…", "Фиристодан ба Gemini…"));
        });
        result = GeminiLiveEngine.transcribeBatch(
            ModelStore.saved(this, "gemini_api_key", ""),
            ModelStore.saved(this, "gemini_model", "gemini-2.5-flash"),
            pcmAll.toByteArray(),
            16000,
            ModelStore.saved(this, "gemini_lang_mode", "TG_RU"),
            keyboardLang,
            ModelStore.option(this, "voice_auto_punctuation", true));
      }
    } catch (Throwable e) {
      if (!cancelRequested) err = ModelStore.message(e);
    } finally {
      stopRequested = true;
      synchronized (captureLock) {
        if (audio != null) {
          try { audio.stop(); } catch (Exception ignored) {}
          audio.release();
          if (recorder == audio) recorder = null;
        }
        recording = false;
      }
      if (aec != null) {
        try { aec.setEnabled(false); aec.release(); } catch (RuntimeException ignored) {}
      }
      setBluetoothSco(false);
      final String outText = result.trim();
      final String error = err;
      ui.post(() -> {
        voiceRunning = false;
        if (keySpeech != null) keySpeech.setMuted(false);
        if (destroyed || !shown) return;
        boolean cancelled = cancelRequested;
        build();
        if (cancelled) message(t("Запись отменена", "Сабт бекор шуд"));
        else if (!error.isEmpty()) message("Gemini: " + error);
        else if (outText.isEmpty()) message(t("Речь не распознана", "Сухан шинохта нашуд"));
        else if (token == generation && !secretField() && target == getCurrentInputConnection()) {
          try {
            target.commitText(outText, 1);
            clipHelper.recordInsert(outText);
          } catch (RuntimeException ignored) {
          }
        }
      });
    }
  }

  private void capture(AudioRecord audio, VoiceBuffer pipe, int token, int pause) {
    Exception failure = null;
    VoiceEndpoint endpoint = new VoiceEndpoint(pause);
    try {
      short[] buffer = new short[1600];
      while (!stopRequested && !cancelRequested) {
        int n = audio.read(buffer, 0, buffer.length);
        if (n < 0) {
          if (stopRequested || cancelRequested) break;
          throw new IllegalStateException("Ошибка записи " + n);
        }
        if (n == 0) continue;
        pipe.add(buffer, n);
        if (endpoint.accept(buffer, n)) stopRequested = true;
      }
    } catch (Exception e) {
      if (!cancelRequested) failure = e;
      stopRequested = true;
    } finally {
      synchronized (captureLock) {
        try {
          audio.stop();
        } catch (Exception ignored) {
        }
        audio.release();
        if (recorder == audio) recorder = null;
        recording = false;
      }
      pipe.close(failure);
      ui.post(
          () -> {
            if (!destroyed && token == generation && shown) {
              sounds.voice(false);
              updateVoiceControl();
              if (voiceState != null)
                voiceState.setText(
                    cancelRequested
                        ? t("Отменено", "Бекор карда шуд")
                        : t(
                            "Микрофон выключен. Обрабатываю запись",
                            "Микрофон хомӯш шуд. Коркарди сабт"));
            }
          });
    }
  }

  private void recognize(int model, String language, int token, InputConnection target) {
    long engine = 0;
    AudioRecord audio = null;
    Thread captureThread = null;
    String error = null;
    final StringBuilder finalText = new StringBuilder();
    try {
      if (!ModelStore.verifyFile(ModelStore.file(this, model),model)
          || !ModelStore.verifyFile(ModelStore.file(this, VoiceCatalog.VAD),VoiceCatalog.VAD))
        throw new java.io.IOException(t("Повреждена модель. Скачайте её заново.", "Модел вайрон аст. Онро аз нав боргирӣ кунед."));
      if (cancelRequested || stopRequested) return;
      engine =
          NativeAsr.open(
              ModelStore.file(this, model).getAbsolutePath(),
              ModelStore.file(this, VoiceCatalog.VAD).getAbsolutePath(),
              language);
      if (cancelRequested || stopRequested) return;
      int size =
          AudioRecord.getMinBufferSize(
              16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
      if (size < 0) throw new IllegalStateException("Микрофон не поддерживает запись речи");
      audio =
          new AudioRecord(
              MediaRecorder.AudioSource.VOICE_RECOGNITION,
              16000,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
              Math.max(size, 16000));
      if (audio.getState() != AudioRecord.STATE_INITIALIZED)
        throw new IllegalStateException("Не удалось включить микрофон");
      startSignal(token);
      synchronized (captureLock) {
        if (stopRequested || cancelRequested) return;
        recorder = audio;
        audio.startRecording();
        if (audio.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
          throw new IllegalStateException("Не удалось начать запись");
        recording = true;
      }
      ui.post(
          () -> {
            if (token == generation && voiceState != null && !stopRequested && !cancelRequested)
              voiceState.setText(t("Слушаю. ", "Гӯш мекунам. ") + VoiceCatalog.name(language));
          });
      final VoiceBuffer pipe = new VoiceBuffer();
      final AudioRecord input = audio;
      final int pause = VoiceCatalog.pauseSeconds(ModelStore.saved(this, "voice_pause", "0"));
      captureThread = new Thread(() -> capture(input, pipe, token, pause), "AminCapture");
      captureThread.start();
      while (!cancelRequested && !pipe.drained()) {
        short[] chunk = pipe.take();
        if (chunk == null) continue;
        String shownText = events(NativeAsr.push(engine, chunk, chunk.length), finalText);
        ui.post(
            () -> {
              if (token == generation && voiceText != null && !cancelRequested)
                voiceText.setText(shownText);
            });
      }
      if (pipe.failure() != null) throw pipe.failure();
      if (!cancelRequested) events(NativeAsr.finish(engine), finalText);
    } catch (Throwable e) {
      if (!cancelRequested) {
        Diagnostics.error(this, "dictation_failed", e);
        error = ModelStore.message(e);
      }
    } finally {
      stopRequested = true;
      stopRecorder();
      if (captureThread != null) {
        try {
          captureThread.join();
        } catch (InterruptedException ignored) {
          Thread.currentThread().interrupt();
        }
      } else if (audio != null) {
        synchronized (captureLock) {
          audio.release();
          if (recorder == audio) recorder = null;
        }
      }
      if (engine != 0) NativeAsr.close(engine);
      final String failure = error;
      ui.post(
          () -> {
            voiceRunning = false;
            if (keySpeech != null) keySpeech.setMuted(false);
            if (destroyed || !shown) return;
            if (token != generation || secretField() || target != getCurrentInputConnection()) {
              build();
              return;
            }
            boolean cancelled = cancelRequested;
            build();
            if (failure != null)
              message(t("Ошибка голосового ввода. ", "Хатои воридкунии овозӣ. ") + failure);
            else if (cancelled) message(t("Запись отменена", "Сабт бекор шуд"));
            else if (finalText.toString().trim().isEmpty())
              message(t("Речь не распознана", "Сухан шинохта нашуд"));
            else {
              boolean ok = false;
              try {
                target.finishComposingText();
                if (token == generation && !secretField() && target == getCurrentInputConnection() && !cancelRequested)
                  ok = target.commitText(finalText.toString().trim(), 1);
              } catch (RuntimeException commitFailure) {
                Diagnostics.error(this, "dictation_commit_failed", commitFailure);
              }
              if (!ok) announceCommand(Ui.tj(this) ? "tg" : "ru","Не удалось вставить текст","Матн гузошта нашуд","Could not insert text");
              announce(
                  ok
                      ? t("Текст вставлен", "Матн гузошта шуд")
                      : t("Не удалось вставить текст", "Матн гузошта нашуд"));
            }
            if (mic != null)
              mic.performAccessibilityAction(
                  android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
                  null);
          });
    }
  }

  private void message(String s) {
    if (extra == null) return;
    extra.removeAllViews();
    extra.setVisibility(View.VISIBLE);
    TextView text = Ui.text(this, s, 17);
    text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    extra.addView(text);
    Button close = Ui.button(this, t("Закрыть сообщение", "Пӯшидани паём"));
    close.setOnClickListener(
        v -> {
          press(v);
          build();
        });
    extra.addView(close);
    announce(s);
    String preferred = Ui.tj(this) ? "tg" : "ru";
    if (s.equals(t("Речь не распознана", "Сухан шинохта нашуд")))
      announceCommand(preferred,"Речь не распознана","Сухан шинохта нашуд","Speech not recognized");
    else if (s.equals(t("Запись отменена", "Сабт бекор шуд")))
      announceCommand(preferred,"Запись отменена","Сабт бекор шуд","Recording cancelled");
    else announceCommand(preferred,"Ошибка голосового ввода. Проверьте микрофон и модель в настройках.",
            "Хатои воридкунии овозӣ. Микрофон ва моделро дар танзимот санҷед.",
            "Dictation failed. Check the microphone and the model in settings.");
  }

  private String events(String json, StringBuilder text) throws JSONException {
    JSONArray a = new JSONArray(json);
    String partial = "";
    for (int i = 0; i < a.length(); i++) {
      JSONObject e = a.getJSONObject(i);
      String type = e.optString("type");
      if (type.equals("commit")) words(text, e.optJSONArray("words"));
      else if (type.equals("replace")) {
        text.setLength(0);
        words(text, e.optJSONArray("words"));
      } else if (type.equals("partial")) {
        StringBuilder p = new StringBuilder();
        words(p, e.optJSONArray("open"));
        words(p, e.optJSONArray("tail"));
        partial = p.toString();
      }
    }
    return text.toString() + (partial.isEmpty() ? "" : (text.length() > 0 ? " " : "") + partial);
  }

  private void words(StringBuilder s, JSONArray a) throws JSONException {
    if (a == null) return;
    for (int i = 0; i < a.length(); i++) {
      JSONObject w = a.getJSONObject(i);
      String text = w.optString("text");
      if (text.isEmpty()) continue;
      boolean join = w.optBoolean("join", false) || text.matches("^[.,!?;:…\\)\\]]+.*");
      if (s.length() > 0
          && !join
          && !Character.isWhitespace(s.charAt(s.length() - 1))
          && !Character.isWhitespace(text.charAt(0))) s.append(' ');
      s.append(text);
    }
  }
}
