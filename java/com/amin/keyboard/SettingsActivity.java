// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 AMIN JON

package com.amin.keyboard;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.json.*;

public final class SettingsActivity extends Activity {
  private LinearLayout root, models;
  private TextView downloadState;
  private final Handler handler = new Handler();
  private String section = "keyboard";
  private ScrollView scroll, directory;
  private BoardPreview sample;
  private Button menu;
  private static final int[] ORDER = {0, 7, 1, 2, 3, 4, 6, 5};

  private void sections(boolean visible) {
    directory.setVisibility(visible ? View.VISIBLE : View.GONE);
    scroll.setVisibility(visible ? View.GONE : View.VISIBLE);
    String action = visible ? t("Закрыть", "Пӯшидан") : t("Все разделы", "Ҳамаи бахшҳо");
    menu.setText(action);
    menu.setContentDescription(action);
    if (visible) directory.scrollTo(0, 0);
    View destination = visible ? tabs[0] : findViewById(1300);
    if (destination != null)
      destination.post(
          () -> {
            android.view.accessibility.AccessibilityManager manager =
                (android.view.accessibility.AccessibilityManager)
                    getSystemService(ACCESSIBILITY_SERVICE);
            if (manager != null
                && manager.isTouchExplorationEnabled()
                && destination.isShown()
                && (visible || scroll.getScrollY() == 0))
              destination.performAccessibilityAction(
                  android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
                  null);
          });
    if (Build.VERSION.SDK_INT >= 28)
      (visible ? directory : scroll)
          .setAccessibilityPaneTitle(
              visible
                  ? t("Все разделы", "Ҳамаи бахшҳо")
                  : SettingsSections.title(section, Ui.tj(this)));
  }

  @Override
  public void onBackPressed() {
    if (directory != null && directory.getVisibility() == View.GONE) sections(true);
    else super.onBackPressed();
  }

  private void registerBackHandler() {
    if (Build.VERSION.SDK_INT >= 33) {
      getOnBackInvokedDispatcher()
          .registerOnBackInvokedCallback(
              android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
              () -> {
                if (directory != null && directory.getVisibility() == View.GONE) sections(true);
                else finish();
              });
    }
  }

  private final RadioButton[] tabs = new RadioButton[SettingsSections.IDS.length];
  private final int[] scrollPositions = new int[SettingsSections.IDS.length];
  private TextView speechStatus;
  private SelfSpeech previewSpeech;
  private Sounds previewSounds;
  private TextView inputStatus, batchSummary, diagnosticStatus, timingStatus;
  private Button batchSelected, batchAll;
  private File pendingReport;
  private boolean reportBusy, diagnosticRunning;
  private TextView reportStatus;

  private void reportState(String ru, String tg) {
    if (reportStatus != null && !isDestroyed()) {
      reportStatus.setVisibility(View.VISIBLE);
      reportStatus.setText(t(ru,tg));
    }
  }
  private final boolean[] batchChoice = new boolean[VoiceCatalog.MODEL_IDS.length];
  private ProgressBar modelProgress;
  private Button modelPause;
  private final TextView[] modelStatuses = new TextView[VoiceCatalog.MODEL_IDS.length];
  private final Button[] modelDownloads = new Button[VoiceCatalog.MODEL_IDS.length];
  private final Button[] modelDeletes = new Button[VoiceCatalog.MODEL_IDS.length];

  private String t(String ru, String tg) {
    return Ui.t(this, ru, tg);
  }

  private void pref(String k, String v) {
    getSharedPreferences("amin", 0).edit().putString(k, v).apply();
  }

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    setVolumeControlStream(AudioManager.STREAM_MUSIC);
    for (int id : DownloadPlan.decode(ModelStore.saved(this, "setup_models", "0,1")))
      batchChoice[id] = true;
    if (b != null) {
      String name = b.getString("pending_report", "");
      if (name.matches("Amin-Keyboard-Diagnostics-[0-9-]+\\.zip")) {
        File f = new File(Diagnostics.reports(this), name);
        if (f.isFile()) pendingReport = f;
      }
    }
    getWindow().setStatusBarColor(Palette.of(this).bg);
    getWindow().setNavigationBarColor(Palette.of(this).bg);
    section =
        SettingsSections.valid(
            b == null
                ? ModelStore.saved(this, "settings_section", "keyboard")
                : b.getString("section", "keyboard"));
    if (b != null) {
      int[] saved = b.getIntArray("positions");
      if (saved != null && saved.length == scrollPositions.length)
        System.arraycopy(saved, 0, scrollPositions, 0, saved.length);
    }
    if (b == null && getIntent().hasExtra("settings_tab"))
      section = SettingsSections.valid(getIntent().getStringExtra("settings_tab"));
    if (b == null && getIntent().getBooleanExtra("microphone", false)) section = "voice";
    show();
    registerBackHandler();
    if (b != null && b.getBoolean("menu")) sections(true);
    if (!ModelStore.option(this, "setup_complete", false)
        && b == null
        && !getIntent().getBooleanExtra("skip_setup", false))
      startActivityForResult(new Intent(this, SetupActivity.class), 700);
    else if (getIntent().getBooleanExtra("microphone", false)) permission();
    else if (b == null && "models".equals(section) && getIntent().getBooleanExtra("voice_model_missing",false)
        && ModelStore.option(this,"key_speech",true) && !SelfSpeech.suppressForReader(this)) {
      // The IME is about to be hidden. The foreground screen owns this announcement.
      previewSpeech = new SelfSpeech(this);
      previewSpeech.setActive(true);
      String code=VoiceCatalog.resolve(ModelStore.saved(this,"voice_language","keyboard"),ModelStore.saved(this,"layout","tg"));
      String name=VoiceCatalog.name(code);
      previewSpeech.notice(Ui.tj(this) ? "tg" : "ru", "Для диктовки скачайте модель. "+name,
          "Барои дикта моделро боргирӣ кунед. "+name,"Download the dictation model. "+name);
    }
  }

  void show() {
    LinearLayout shell = Ui.column(this);
    shell.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 12));
    shell.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          int top, bottom;
          if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars =
                insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = bars.top;
            bottom = bars.bottom;
          } else {
            top = insets.getSystemWindowInsetTop();
            bottom = insets.getSystemWindowInsetBottom();
          }
          v.setPadding(
              Ui.dp(this, 16), top + Ui.dp(this, 12), Ui.dp(this, 16), bottom + Ui.dp(this, 8));
          return insets;
        });
    setContentView(shell);
    Palette.bars(this);
    Palette palette = Palette.of(this);
    LinearLayout brand = SettingsUi.brand(this);
    menu = SettingsUi.button(this, t("Все разделы", "Ҳамаи бахшҳо"), false);
    menu.setId(1400);
    menu.setTextSize(14);
    menu.setCompoundDrawablesRelative(
        SettingsUi.glyph(this, "menu", palette.accent, 19), null, null, null);
    menu.setCompoundDrawablePadding(Ui.dp(this, 7));
    menu.setOnClickListener(v -> sections(directory.getVisibility() != View.VISIBLE));
    boolean compact =
        getResources().getConfiguration().fontScale > 1.25f
            || getResources().getConfiguration().screenWidthDp < 370;
    if (compact) {
      brand.removeViewAt(1);
      LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, -2, 1);
      mlp.leftMargin = Ui.dp(this, 12);
      brand.addView(menu, mlp);
    } else brand.addView(menu);
    SettingsUi.add(shell, brand);
    directory = new ScrollView(this);
    LinearLayout navigation = new LinearLayout(this);
    navigation.setOrientation(1);
    SettingsUi.add(navigation, SettingsUi.heading(this, t("Все разделы", "Ҳамаи бахшҳо"), 26));
    for (int i : ORDER) {
      String id = SettingsSections.IDS[i];
      RadioButton tab = SettingsUi.tab(this, SettingsSections.title(id, Ui.tj(this)));
      tab.setId(2000 + i);
      tab.setContentDescription(SettingsSections.title(id, Ui.tj(this)));
      tab.setOnClickListener(
          v -> {
            select(id);
            sections(false);
          });
      SettingsUi.add(navigation, tab);
      tabs[i] = tab;
    }
    directory.addView(navigation);
    directory.setVisibility(View.GONE);
    shell.addView(directory, new LinearLayout.LayoutParams(-1, 0, 1));
    scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setClipToPadding(false);
    root = new LinearLayout(this);
    root.setOrientation(1);
    root.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
    scroll.addView(root, new ScrollView.LayoutParams(-1, -2));
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    render();
    shell.requestApplyInsets();
  }

  private void select(String id) {
    id = SettingsSections.valid(id);
    if (id.equals(section)) return;
    scrollPositions[SettingsSections.index(section)] = scroll.getScrollY();
    section = id;
    pref("settings_section", id);
    render();
  }

  private void render() {
    root.removeAllViews();
    sample = null;
    models = null;
    downloadState = null;
    speechStatus = null;
    inputStatus = null;
    batchSummary = null;
    batchSelected = batchAll = null;
    diagnosticStatus = timingStatus = null;
    diagnosticRunning = false;
    reportStatus = null;
    modelProgress = null;
    modelPause = null;
    java.util.Arrays.fill(modelStatuses, null);
    java.util.Arrays.fill(modelDownloads, null);
    java.util.Arrays.fill(modelDeletes, null);
    for (int i = 0; i < tabs.length; i++) {
      boolean checked = SettingsSections.IDS[i].equals(section);
      tabs[i].setChecked(checked);
      tabs[i].setSelected(checked);
      Palette pal = Palette.of(this);
      int fg = checked ? pal.ink : pal.text;
      tabs[i].setTextColor(fg);
      tabs[i].setCompoundDrawablesRelative(
          SettingsUi.glyph(
              this, i == 1 ? "mic" : SettingsSections.IDS[i], checked ? fg : pal.accent, 24),
          null,
          checked ? SettingsUi.glyph(this, "done", fg, 20) : null,
          null);
      tabs[i].setBackground(SettingsUi.buttonBackground(this, checked));
    }
    String title = SettingsSections.title(section, Ui.tj(this));
    TextView heading = SettingsUi.heading(this, title, 26);
    heading.setId(1300);
    SettingsUi.add(root, heading);
    if (Build.VERSION.SDK_INT >= 28) scroll.setAccessibilityPaneTitle(title);
    switch (section) {
      case "design":
        designPage();
        break;
      case "voice":
        voicePage();
        break;
      case "models":
        modelsPage();
        break;
      case "sounds":
        soundsPage();
        break;
      case "speech":
        speechPage();
        break;
      case "about":
        aboutPage();
        break;
      case "diagnostics":
        diagnosticsPage();
        break;
      default:
        keyboardPage();
    }
    String expected = section;
    int y = scrollPositions[SettingsSections.index(section)];
    scroll.post(
        () -> {
          if (!isFinishing() && expected.equals(section)) scroll.scrollTo(0, y);
        });
  }

  @Override
  public void onSaveInstanceState(Bundle state) {
    if (scroll != null) scrollPositions[SettingsSections.index(section)] = scroll.getScrollY();
    if (pendingReport != null) state.putString("pending_report", pendingReport.getName());
    state.putBoolean("menu", directory.getVisibility() == View.VISIBLE);
    state.putString("section", section);
    state.putIntArray("positions", scrollPositions);
    super.onSaveInstanceState(state);
  }

  private LinearLayout card(String ru, String tg) {
    return SettingsUi.card(root, t(ru, tg), null);
  }

  private void previewCard(boolean edit) {
    LinearLayout card = SettingsUi.card(root, t("Предпросмотр", "Пешнамоиш"), null);
    sample = new BoardPreview(this);
    SettingsUi.add(card, sample);
    if (!edit) {
      Button customize = SettingsUi.button(this, t("Настроить дизайн", "Танзими намуд"), true);
      customize.setOnClickListener(v -> select("design"));
      SettingsUi.add(card, customize);
    }
  }

  private void designPage() {
    previewCard(true);
    LinearLayout styles = card("Цветовая тема", "Мавзӯи ранг");
    int current = Palette.index(this);
    String[] names = Palette.labels(this);
    for (int i = 0; i < names.length; i++) {
      final int k = i;
      Palette theme = Palette.ALL[i];
      RadioButton option = SettingsUi.tab(this, names[i]);
      option.setId(3000 + i);
      option.setChecked(i == current);
      option.setTextColor(theme.text);
      android.graphics.drawable.StateListDrawable bg =
          new android.graphics.drawable.StateListDrawable();
      bg.addState(
          new int[] {android.R.attr.state_pressed},
          SettingsUi.surface(this, theme.tint, theme.accent));
      bg.addState(
          new int[] {android.R.attr.state_focused},
          SettingsUi.surface(this, theme.bg, theme.accent));
      bg.addState(
          new int[] {},
          SettingsUi.surface(this, theme.bg, i == current ? theme.accent : theme.border));
      option.setBackground(bg);
      option.setCompoundDrawablesRelative(
          SettingsUi.glyph(this, "design", theme.accent, 24),
          null,
          i == current ? SettingsUi.glyph(this, "done", theme.accent, 22) : null,
          null);
      option.setOnClickListener(
          v -> {
            if (Palette.index(this) == k) return;
            pref("visual_theme", Palette.IDS[k]);
            scrollPositions[SettingsSections.index(section)] = scroll.getScrollY();
            show();
            View selected = findViewById(3000 + k);
            selected.post(
                () -> {
                  selected.requestFocus();
                  selected.announceForAccessibility(names[k]);
                });
          });
      SettingsUi.add(styles, option);
    }
    LinearLayout keys = card("Клавиши", "Тугмаҳо");
    selector(
        keys,
        t("Форма клавиш", "Шакли тугмаҳо"),
        "key_shape",
        new String[] {"soft", "flat"},
        new String[] {t("Скруглённые", "Мудаввар"), t("Прямоугольные", "Росткунҷа")},
        "soft",
        false);
    selector(
        keys,
        t("Расстояние между клавишами", "Фосилаи байни тугмаҳо"),
        "key_spacing",
        new String[] {"normal", "wide", "large", "max"},
        new String[] {
          t("Обычное (1 dp)", "Одатӣ (1 dp)"),
          t("Среднее (2 dp)", "Миёна (2 dp)"),
          t("Большое (4 dp)", "Калон (4 dp)"),
          t("Максимальное (6 dp)", "Максимум (6 dp)")
        },
        "normal",
        false);
    selector(
        keys,
        t("Высота клавиш", "Баландии тугмаҳо"),
        "height",
        new String[] {"48", "56", "64", "72", "80"},
        new String[] {"48 dp", "56 dp", "64 dp", "72 dp", "80 dp"},
        "48",
        false);
    toggle(keys, t("Жирные буквы", "Ҳарфҳои ғафс"), "heavy_letters", false);
    toggle(keys, t("Рамки вокруг клавиш", "Ҳошияи тугмаҳо"), "key_borders", true);
    toggle(keys, t("Всплывающее окно при нажатии буквы", "Намоиши ҳарф ҳангоми пахш"), "key_popup", true);
    toggle(
        keys,
        t("Авто чисто-чёрная тема при энергосбережении (OLED)", "Мавзӯи сиёҳи холис ҳангоми сарфаи қувва (OLED)"),
        "battery_saver_black",
        false);
    selector(
        keys,
        t("Размер шрифта клавиш", "Андозаи ҳарфи тугмаҳо"),
        "key_font_scale",
        new String[] {"85", "100", "115", "130", "150", "170"},
        new String[] {"85%", "100%", "115%", "130%", "150%", "170%"},
        "100",
        false);
    Button test = SettingsUi.button(this, t("Попробовать ввод", "Санҷиши воридкунӣ"), true);
    test.setOnClickListener(v -> tryTyping());
    SettingsUi.add(keys, test);
  }

  private void tryTyping() {
    android.app.AlertDialog.Builder builder = SettingsUi.dialog(this);
    EditText field = new EditText(builder.getContext());
    field.setSaveEnabled(false);
    field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    field.setHint(t("Введите несколько букв", "Чанд ҳарф нависед"));
    field.setMinLines(2);
    field.setMaxLines(5);
    field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    AlertDialog dialog =
        builder
            .setTitle(t("Проверка ввода", "Санҷиши воридкунӣ"))
            .setView(field)
            .setPositiveButton(t("Закрыть", "Пӯшидан"), null)
            .create();
    dialog.setOnDismissListener(d -> field.getText().clear());
    dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    dialog.show();
    field.requestFocus();
  }

  private void keyboardPage() {
    LinearLayout page = root;
    previewCard(false);
    root = card("Начало работы", "Оғози кор");
    button(
        root,
        t("1. Включить клавиатуру", "1. Фаъол кардани клавиатура"),
        () -> InputSettings.open(this));
    button(
        root,
        t("2. Выбрать Amin Keyboard", "2. Интихоби Amin Keyboard"),
        () -> InputSettings.open(this));
    inputStatus = SettingsUi.text(this, "", 15, false);
    inputStatus.setTextColor(Palette.of(this).accent);
    inputStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    SettingsUi.add(root, inputStatus);
    refreshInputStatus();
    button(
        root,
        t("Пошаговая настройка первого запуска", "Танзими қадам ба қадами оғози аввал"),
        () ->
            startActivityForResult(
                new Intent(this, SetupActivity.class).putExtra("restart", true), 700));
    root = page;
    root = card("Верхняя панель", "Панели болоӣ");
    toggle(root, t("Показывать кнопку «Настройки»", "Нишон додани тугмаи «Танзимот»"), "toolbar_settings", true);
    toggle(root, t("Показывать кнопку «Буфер обмена»", "Нишон додани тугмаи «Буфери мубодила»"), "toolbar_clipboard", true);
    SettingsUi.add(root, SettingsUi.text(this, t(
        "Вернуть скрытые кнопки можно здесь, в разделе «Клавиатура».",
        "Тугмаҳои пинҳоншударо дар ҳамин бахш баргардондан мумкин аст."), 15, true));
    root = page;
    root = card("Быстрые действия", "Амалҳои зуд");
    toggle(root, t("Эмодзи при удержании ввода", "Шаклакҳо бо нигоҳ доштани тугмаи воридкунӣ"), "hold_enter_emoji", true);
    toggle(root, t("Точка и пробел двойным нажатием пробела", "Нуқта ва фосила бо ду пахши фосила"), "double_space_dot", true);
    toggle(root, t("Автопробел после знаков препинания", "Фосилаи худкор пас аз аломатҳои китобат"), "autospace_after_punctuation", false);
    toggle(root, t("Заглавная буква в начале предложения", "Ҳарфи калон дар аввали ҷумла"), "auto_capitalization", false);
    toggle(root, t("Удаление слов свайпом влево от Backspace", "Нест кардани калима бо лағжиш ба чап аз Backspace"), "scrub_delete", true);
    toggle(root, t("Цифры долгим нажатием на верхний ряд", "Рақамҳо бо пахши дароз дар қатори боло"), "secondary_digits", true);
    toggle(root, t("Символы долгим нажатием на буквы", "Аломатҳо бо пахши дароз дар ҳарфҳо"), "secondary_symbols", false);
    toggle(root, t("Свайп вниз по клавише для доп. символа", "Ба поён кашидан барои аломати иловагӣ"), "flick_symbols", false);
    selector(
        root,
        t("Длительность долгого нажатия", "Муддати пахши дароз"),
        "long_press_ms",
        new String[] {"250", "350", "450", "600"},
        new String[] {"250 мс", "350 мс", "450 мс", "600 мс"},
        "350",
        false);
    SettingsUi.add(root,SettingsUi.text(this,t(
        "Удерживайте клавишу ввода в правом нижнем углу. Эмодзи откроются без отправки сообщения. Дважды быстро нажмите пробел, чтобы поставить точку с пробелом.",
        "Тугмаи воридкуниро дар поён аз тарафи рост нигоҳ доред. Шаклакҳо бе фиристодани паём кушода мешаванд. Барои нуқта ва фосила ду бор зуд фосиларо пахш кунед."),15,true));
    root = page;
    root = card("Буфер обмена", "Буфери мубодила");
    toggle(root, t("История буфера обмена (как в Gboard)", "Таърихи буфери мубодила (мисли Gboard)"), "clipboard_history_enabled", true);
    toggle(root, t("Показывать чип последнего скопированного текста", "Нишон додани охирин матни нусхашуда"), "auto_paste_chip", true);
    toggle(root, t("Извлекать коды, телефоны, ссылки и почту", "Ҷудо кардани рамзҳо, телефонҳо, пайвандҳо ва почта"), "entity_extraction", true);
    selector(
        root,
        t("Хранить буфер обмена", "Нигоҳ доштани буфери мубодила"),
        "clipboard_retention_min",
        new String[] {"15", "60", "360", "0"},
        new String[] {
          t("15 минут", "15 дақиқа"),
          t("1 час", "1 соат"),
          t("6 часов", "6 соат"),
          t("Без ограничения", "Бе маҳдудият")
        },
        "60",
        false);
    root = page;
    root = card("Раскладка", "Ҷойгиршавии тугмаҳо");
    toggle(root, t("Показывать ряд цифр", "Нишон додани қатори рақамҳо"), "number_row", true);
    toggle(root, t("Ряд цифр в полях пароля", "Қатори рақамҳо дар майдони рамз"), "number_row_password", true);
    toggle(root, t("Подсвечивать таджикские буквы (ғ ё ӯ қ ҳ ҷ ӣ)", "Ранг кардани ҳарфҳои тоҷикӣ (ғ ё ӯ қ ҳ ҷ ӣ)"), "highlight_tajik_letters", false);
    toggle(root, t("Показывать клавишу запятой", "Нишон додани вергул"), "show_comma_key", true);
    toggle(root, t("Показывать клавишу точки", "Нишон додани нуқта"), "show_period_key", true);
    toggle(root, t("Показывать кнопку эмодзи вместо переключателя языка", "Тугмаи шаклакҳо ба ҷои забон"), "show_emoji_key", false);
    selector(
        root,
        t("Вариант таджикской раскладки", "Намуди ҷойгиршавии ҳарфҳои тоҷикӣ"),
        "tg_layout_variant",
        new String[] {"gboard", "full"},
        new String[] {
          t("Gboard (3 ряда, ғ/ё/ӯ на удержании)", "Gboard (3 қатор, ғ/ё/ӯ бо нигоҳ доштан)"),
          t("Все 35 букв отдельно (ӯ рядом с у, ё между к и е, ғ между н и г)", "Ҳамаи 35 ҳарф ҷудо (ӯ назди у, ё байни к ва е, ғ байни н ва г)")
        },
        "gboard",
        false);
    SettingsUi.add(root,SettingsUi.text(this,t("Выберите Gboard (компактнее, ӯ/ё/ғ долгим нажатием на у/е/г) или полную раскладку, где все 35 букв вынесены отдельными клавишами.",
        "Gboard (ихчамтар, ӯ/ё/ғ бо пахши дарози у/е/г) ё ҷойгиршавии пурраро интихоб кунед, ки ҳамаи 35 ҳарф тугмаҳои ҷудогонаанд."),15,true));
    selector(
        root,
        t("Язык клавиатуры", "Забони клавиатура"),
        "layout",
        new String[] {"tg", "ru", "en", "fa"},
        new String[] {"Тоҷикӣ", "Русский", "English", t("Персидский · فارسی","Форсӣ · فارسی")},
        "tg",
        false);
    root = page;
  }

  private void voicePage() {
    LinearLayout page = root;
    root = card("Диктовка без интернета", "Дикта бе интернет");
    Ui.add(
        root,
        Ui.text(
            this,
            t(
                "Нажмите микрофон для начала и ещё раз для остановки. Скачанные модели работают без"
                    + " интернета.",
                "Барои оғоз микрофонро пахш кунед ва барои боздоштан боз пахш кунед. Моделҳои"
                    + " боргиришуда бе интернет кор мекунанд."),
            16));
    String[] voiceLabels = VoiceCatalog.NAMES.clone();
    voiceLabels[4] = t("Фарси / فارسی", "Форсӣ / فارسی");
    voiceLabels[5] = t("Узбекский — латиница", "Ӯзбекӣ — лотинӣ");
    voiceLabels[6] = t("Узбекский — кириллица", "Ӯзбекӣ — кириллӣ");
    voiceLabels[7] = t("Казахский / Қазақша", "Қазоқӣ / Қазақша");
    voiceLabels[8] = t("Кыргызский / Кыргызча", "Қирғизӣ / Кыргызча");
    voiceLabels[9] = t("Арабский / العربية", "Арабӣ / العربية");
    voiceLabels[10] = t("Турецкий / Türkçe", "Туркӣ / Türkçe");
    voiceLabels[11] = t("Азербайджанский / Azərbaycanca", "Озарбойҷонӣ / Azərbaycanca");
    voiceLabels[0] = t("Как язык клавиатуры", "Мувофиқи забони клавиатура");
    selector(
        root,
        t("Язык диктовки", "Забони дикта"),
        "voice_language",
        VoiceCatalog.CODES,
        voiceLabels,
        "keyboard",
        false);
    selector(
        root,
        t("Остановка после тишины", "Боздоштан пас аз хомӯшӣ"),
        "voice_pause",
        new String[] {"0", "2", "3", "5"},
        new String[] {
          t("Вручную", "Дастӣ"),
          t("2 секунды", "2 сония"),
          t("3 секунды", "3 сония"),
          t("5 секунд", "5 сония")
        },
        "0",
        false);
    button(root, t("Разрешить доступ к микрофону", "Иҷозат ба микрофон"), () -> permission());

    button(root, t("Открыть модели", "Кушодани моделҳо"), () -> select("models"));
    button(root, t("Звуки и вибрация диктовки", "Садо ва ларзиши дикта"), () -> select("sounds"));
    root = page;
    root = card("Облачная диктовка Gemini Live и эхоподавление", "Диктаи абрии Gemini Live ва зиддиэхо");
    selector(
        root,
        t("Движок диктовки", "Муҳаррики дикта"),
        "voice_engine",
        new String[] {"offline", "gemini_live", "gemini_batch"},
        new String[] {
          t("Офлайн (TinyASR)", "Офлайн (TinyASR)"),
          t("Gemini Live (в реальном времени)", "Gemini Live (дар вақти воқеӣ)"),
          t("Gemini (после остановки записи)", "Gemini (пас аз анҷоми сабт)")
        },
        "offline",
        false);
    button(
        root,
        t("API-ключ Gemini", "Калиди API Gemini"),
        () -> editSecretPref("gemini_api_key", t("API-ключ Gemini", "Калиди API Gemini"), true));
    selector(
        root,
        t("Модель Gemini", "Модели Gemini"),
        "gemini_model",
        GeminiLiveEngine.MODELS,
        GeminiLiveEngine.MODELS,
        "gemini-transcribe-live-1",
        false);
    selector(
        root,
        t("Языки Gemini Live", "Забонҳои Gemini Live"),
        "gemini_lang_mode",
        GeminiLiveEngine.LANG_MODES,
        new String[] {
          t("Таджикский + Русский", "Тоҷикӣ + Русӣ"),
          t("Таджикский + Русский + Английский", "Тоҷикӣ + Русӣ + Англисӣ"),
          t("Только таджикский", "Танҳо тоҷикӣ"),
          t("Только русский", "Танҳо русӣ"),
          t("Только английский", "Танҳо англисӣ"),
          t("Только персидский", "Танҳо форсӣ"),
          t("Автоопределение", "Худмуайянкунӣ")
        },
        "TG_RU",
        false);
    selector(
        root,
        t("Уровень мышления Live", "Сатҳи фикрронии Live"),
        "gemini_thinking_level",
        GeminiLiveEngine.THINKING_LEVELS,
        GeminiLiveEngine.THINKING_LEVELS,
        "AUTO",
        false);
    toggle(root, t("Вставка текста в реальном времени", "Гузоштани матн дар вақти воқеӣ"), "gemini_realtime_insert", true);
    toggle(root, t("SMART-режим (модели Transcribe)", "Реҷаи SMART (моделҳои Transcribe)"), "gemini_smart_mode", true);
    toggle(root, t("Автопунктуация", "Аломатҳои китобати худкор"), "voice_auto_punctuation", true);
    toggle(root, t("Эхоподавление (AEC — защита от голоса скринридера)", "Зиддиэхо (AEC — ҳифз аз овози экранхон)"), "live_aec_enabled", true);
    toggle(root, t("Источник VOICE_RECOGNITION (если AEC выкл)", "Манбаи VOICE_RECOGNITION (бе AEC)"), "voice_rec_source", false);
    toggle(root, t("Bluetooth-микрофон", "Микрофони Bluetooth"), "use_bluetooth_mic", false);
    toggle(root, t("Автозапуск диктовки при открытии клавиатуры", "Оғози худкори дикта ҳангоми кушодани клавиатура"), "auto_start_dictation", false);
    selector(
        root,
        t("Усиление микрофона", "Тақвияти микрофон"),
        "live_mic_gain",
        new String[] {"1.0", "1.5", "2.0", "3.0"},
        new String[] {"1.0x", "1.5x", "2.0x", "3.0x"},
        "1.0",
        false);
    selector(
        root,
        t("Задержка старта записи (под скринридер)", "Таъхири оғози сабт (барои экранхон)"),
        "voice_a11y_start_delay_ms",
        new String[] {"0", "150", "250", "400", "600"},
        new String[] {"0 мс", "150 мс", "250 мс", "400 мс", "600 мс"},
        "250",
        false);
    button(
        root,
        t("Пользовательский словарь Gemini", "Луғати корбарии Gemini"),
        () -> editSecretPref("gemini_custom_vocab", t("Слова через запятую", "Калимаҳо бо вергул"), false));
    button(
        root,
        t("Последняя диагностика Gemini Live", "Охирин ташхиси Gemini Live"),
        () -> {
          String d = ModelStore.saved(this, "last_gemini_diag", t("Данных пока нет.", "Ҳоло маълумот нест."));
          SettingsUi.dialog(this).setTitle("Gemini Live").setMessage(d).setPositiveButton(t("Закрыть", "Пӯшидан"), null).show();
        });
    root = page;
  }

  private void modelsPage() {
    LinearLayout page = root;
    root = card("Загрузка моделей", "Боргирии моделҳо");
    Ui.add(
        root,
        SettingsUi.text(
            this,
            t(
                "Скачивайте только нужные языки. Общий компонент 1,94 МБ загружается один раз.",
                "Танҳо забонҳои лозимиро боргирӣ кунед. Ҷузъи умумии 1,94 МБ як бор боргирӣ"
                    + " мешавад."),
            15,
            true));
    downloadState = SettingsUi.text(this, "", 16, false);
    downloadState.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
    Ui.add(root, downloadState);
    modelProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    modelProgress.setMax(100);
    modelProgress.setProgressBackgroundTintList(ColorStateList.valueOf(Palette.of(this).border));
    modelProgress.setProgressTintList(ColorStateList.valueOf(Palette.of(this).accent));
    modelProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    Ui.add(root, modelProgress);
    modelPause = SettingsUi.button(this, t("Приостановить загрузку", "Таваққуфи боргирӣ"), false);
    modelPause.setOnClickListener(
        v -> {
          if (ModelStore.busy) ModelStore.pause(this);
          else ModelStore.resume(this);
          refreshModelRows();
        });
    Ui.add(root, modelPause);
    button(
        root,
        t("Проверить состояние загрузки", "Санҷиши ҳолати боргирӣ"),
        () ->
            SettingsUi.dialog(this)
                .setTitle(t("Загрузка", "Боргирӣ"))
                .setMessage(progressText())
                .setPositiveButton(t("Закрыть", "Пӯшидан"), null)
                .show());
    batchSummary = SettingsUi.text(this, "", 15, true);
    SettingsUi.add(root, batchSummary);
    batchSelected = SettingsUi.button(this, t("Скачать выбранные", "Боргирии интихобшудаҳо"), true);
    batchSelected.setOnClickListener(v -> confirmModels(chosenModels()));
    SettingsUi.add(root, batchSelected);
    batchAll = SettingsUi.button(this, t("Скачать все модели", "Боргирии ҳамаи моделҳо"), false);
    batchAll.setOnClickListener(v -> confirmModels(DownloadPlan.all()));
    SettingsUi.add(root, batchAll);
    root = page;
    models = new LinearLayout(this);
    models.setOrientation(1);
    Ui.add(root, models);
    modelButtons();
    refreshModelRows();
  }

  private void soundsPage() {
    LinearLayout page = root;
    root = card("Клавиатура", "Клавиатура");
    toggle(root, t("Звуки нажатий", "Садои пахши тугмаҳо"), "key_sounds", true);
    toggle(
        root,
        t("Звук открытия и закрытия клавиатуры", "Садои кушодан ва пӯшидани клавиатура"),
        "window_sounds",
        true);
    toggle(root, t("Вибрация при вводе", "Ларзиш ҳангоми воридкунӣ"), "vibration", false);
    selector(
        root,
        t("Звуковая тема", "Мавзӯи садо"),
        "theme",
        new String[] {"classic", "modern"},
        new String[] {t("Классическая", "Классикӣ"), t("Современная", "Муосир")},
        "classic",
        false);
    final TextView vol =
        Ui.text(
            this,
            t("Громкость сигналов", "Баландии садои аломатҳо")
                + " — "
                + ModelStore.number(this, "volume", 35)
                + "%",
            16);
    Ui.add(root, vol);
    SeekBar seek = new SeekBar(this);
    seek.setProgressTintList(ColorStateList.valueOf(Palette.of(this).accent));
    seek.setThumbTintList(ColorStateList.valueOf(Palette.of(this).accent));
    seek.setProgressBackgroundTintList(ColorStateList.valueOf(Palette.of(this).border));
    seek.setMax(100);
    seek.setProgress(ModelStore.number(this, "volume", 35));
    seek.setContentDescription(t("Громкость сигналов", "Баландии садои аломатҳо"));
    seek.setMinimumHeight(Ui.dp(this, 48));
    seek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar s, int p, boolean user) {
            if (user) {
              getSharedPreferences("amin", 0).edit().putInt("volume", p).apply();
              vol.setText(t("Громкость сигналов", "Баландии садои аломатҳо") + " — " + p + "%");
            }
          }

          public void onStartTrackingTouch(SeekBar s) {}

          public void onStopTrackingTouch(SeekBar s) {}
        });
    Ui.add(root, seek);
    button(root, t("Послушать звук нажатия", "Шунидани садои пахш"), () -> preview("click"));
    button(
        root, t("Послушать открытие клавиатуры", "Шунидани садои кушодан"), () -> preview("open"));
    button(
        root, t("Послушать закрытие клавиатуры", "Шунидани садои пӯшидан"), () -> preview("close"));

    root = page;
    root = card("Сигналы диктовки iPhone", "Аломатҳои диктаи iPhone");
    toggle(
        root,
        t("Сигналы начала и остановки записи", "Садои оғоз ва боздоштани сабт"),
        "voice_sounds",
        true);
    toggle(
        root,
        t("Вибрация начала и остановки записи", "Ларзиши оғоз ва боздоштани сабт"),
        "voice_vibration",
        true);
    button(
        root,
        t("Послушать начало диктовки iPhone", "Шунидани оғози диктаи iPhone"),
        () -> preview("voice_start"));
    button(
        root,
        t("Послушать остановку диктовки iPhone", "Шунидани боздоштани диктаи iPhone"),
        () -> preview("voice_stop"));

    root = page;
  }

  private void speechPage() {
    LinearLayout page = root;
    LinearLayout paused = card("Совместная работа с Jieshuo", "Кор бо Jieshuo");
    toggle(paused,t("Жесты Amin при паузе жестов Jieshuo","Ишораҳои Amin ҳангоми таваққуфи ишораҳои Jieshuo"),
        "reader_direct_gestures",false);
    toggle(paused,t("Мгновенный ввод при отпускании пальца с экранхоном (Lift-to-Type)","Воридкунии фаврӣ ҳангоми бардоштани ангушт бо экранхон (Lift-to-Type)"),
        "lift_to_type",true);
    selector(
        paused,
        t("Долгое нажатие со скринридером", "Пахши дароз бо экранхон"),
        "a11y_long_press_ms",
        new String[] {"400", "500", "600", "800", "1000"},
        new String[] {"400 мс", "500 мс", "600 мс", "800 мс", "1000 мс"},
        "600",
        false);
    SettingsUi.add(paused,SettingsUi.text(this,t(
        "Включите, если Jieshuo передаёт клавиатуре обычные касания. Для набора со скольжением включите также «Ввод при отпускании пальца». Голос клавиатуры включается отдельно.",
        "Агар Jieshuo ламсҳоро ба клавиатура гузаронад, фаъол кунед. Барои лағжиш «Воридкунӣ ҳангоми бардоштани ангушт»-ро низ фаъол кунед. Овози клавиатура алоҳида фаъол мешавад."),15,true));
    LinearLayout access = card("Набор текста", "Воридкунии матн");
    SettingsUi.add(
        access,
        SettingsUi.text(
            this,
            t(
                "Ведите одним пальцем по буквам. Отпустите на нужной букве, чтобы ввести её. Для"
                    + " отмены уведите палец за край или коснитесь экрана вторым пальцем.",
                "Як ангуштро рӯи ҳарфҳо ҳаракат диҳед. Барои ворид кардан ангуштро аз ҳарфи лозима"
                    + " бардоред. Барои бекор кардан ангуштро аз канор бароред ё бо ангушти дуюм"
                    + " ламс кунед."),
            15,
            true));
    Button preset = SettingsUi.button(this, t("Включить весь набор", "Ҳамаро фаъол кардан"), true);
    preset.setOnClickListener(
        v -> {
          SharedPreferences.Editor changes = getSharedPreferences("amin", 0).edit();
          for (String key :
              new String[] {
                "key_speech", "slide_input", "space_cursor", "cursor_echo", "read_word", "read_delete", "vibration", "key_patterns"
              }) changes.putBoolean(key, true);
          changes.apply();
          scrollPositions[SettingsSections.index(section)] = 0;
          render();
          String message =
              t(
                  "Включены скольжение, озвучивание и вибрация",
                  "Лағжиш, овозхонӣ ва ларзиш фаъол шуданд");
          Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        });
    SettingsUi.add(access, preset);
    toggle(
        access,
        t("Ввод при отпускании пальца", "Воридкунӣ ҳангоми бардоштани ангушт"),
        "slide_input",
        false);
    toggle(access, t("Читать удалённый символ", "Хондани аломати нестшуда"), "read_delete", false);
    toggle(
        access,
        t("Читать слово после пробела", "Хондани калима пас аз фосила"),
        "read_word",
        false);
    toggle(access, t("Вибрация при вводе", "Ларзиш ҳангоми воридкунӣ"), "vibration", false);
    toggle(
        access,
        t("Двойная вибрация служебных клавиш", "Ларзиши дукаратаи тугмаҳои хизматӣ"),
        "key_patterns",
        true);
    button(access, t("Попробовать ввод", "Санҷиши воридкунӣ"), this::tryTyping);
    SettingsUi.add(
        access,
        SettingsUi.text(
            this,
            t(
                "Чтение слов и удалённых символов работает независимо от озвучивания букв. Служебные кнопки нажимайте отдельно."
                    + " Для повтора удерживайте удаление. Если скринридер передал только долгое нажатие, подтвердите удаление до курсора. При скольжении удержание пробела выключено. Для прокрутки"
                    + " используйте два пальца. По умолчанию активный скринридер управляет жестами.",
                "Хондани калимаҳо ва аломатҳои нестшуда аз овозхонии ҳарфҳо мустақил аст. Тугмаҳои хизматиро ҷудогона"
                    + " пахш кунед. Барои несткунии такрорӣ тугмаи несткуниро нигоҳ доред. Агар экранхон танҳо пахши дарозро фиристад, несткуниро то курсор тасдиқ кунед. Ҳангоми лағжиш нигоҳ доштани фосила"
                    + " ғайрифаъол аст. Барои паймоиш ду ангуштро истифода баред. Бо экранхон имову"
                    + " ишораҳои он амал мекунанд."),
            15,
            true));
    root = card("Жесты от центра к краю", "Ишораҳо аз марказ ба канор");
    toggle(root, t("Включить жесты у края", "Ишораҳо дар канор"), "edge_gestures", true);
    SettingsUi.add(root,SettingsUi.text(this,t(
        "Быстро проведите одним пальцем от букв до края клавиатуры и отпустите. Не начинайте с пробела или верхних кнопок. Для отмены верните палец с края внутрь. При работе скринридера и в полях пароля жесты отключены.",
        "Аз ҳарфҳо бо як ангушт зуд то канори клавиатура кашед ва ангуштро бардоред. Аз фосила ё тугмаҳои боло оғоз накунед. Барои бекор кардан ангуштро ба дарун баргардонед. Бо экранхон ва дар майдони рамз ишораҳо кор намекунанд."),15,true));
    selector(root,t("Чувствительность жестов","Ҳассосияти ишораҳо"),"edge_sensitivity",
        new String[]{"low","normal","high"},
        new String[]{t("Низкая","Паст"),t("Средняя","Миёна"),t("Высокая","Баланд")},"normal",false);
    String[] labels={t("Вверх","Ба боло"),t("Вниз","Ба поён"),t("Вправо","Ба рост"),t("Влево","Ба чап")};
    for (int i=0;i<4;i++)
      selector(root,labels[i],EdgeSwipe.keys[i],EdgeSwipe.actions,
          new String[]{t("Начать или остановить диктовку","Оғоз ё қатъи дикта"),
            t("Буфер обмена","Буфери мубодила"),t("Сменить язык","Ивази забон"),
            t("Прочитать текст поля","Хондани матни майдон"),t("Отключено","Хомӯш")},
          EdgeSwipe.actions[i],false);
    toggle(root,t("Вибрация при жесте","Ларзиш ҳангоми ишора"),"edge_vibrate",true);
    toggle(root,t("Голосовые подсказки для жестов","Роҳнамоии овозии ишораҳо"),"edge_feedback",true);
    SettingsUi.add(root,SettingsUi.text(this,t(
        "Чтение работает по отдельной команде, даже если озвучивание букв отключено. Повторите жест, чтобы остановить чтение. Во время записи доступна только остановка диктовки.",
        "Хондан бо фармони алоҳида ҳатто бе овозхонии ҳарфҳо кор мекунад. Барои қатъи хондан ишораро такрор кунед. Ҳангоми сабт танҳо қатъи дикта дастрас аст."),15,true));
    root = page;
    root = card("Управление курсором", "Идоракунии курсор");
    toggle(root, t("Двигать курсор по пробелу", "Ҳаракати курсор бо фосила"), "space_cursor", true);
    toggle(root, t("Читать символы при движении курсора", "Хондани аломатҳо ҳангоми ҳаракати курсор"), "cursor_echo", true);
    SettingsUi.add(root,SettingsUi.text(this,t(
        "Коснитесь пробела и ведите палец влево или вправо. Для чтения включите озвучивание букв. В полях пароля чтение отключено. При включённом скринридере используйте стрелки на панели редактирования.",
        "Тугмаи фосиларо ламс карда, ангуштро ба чап ё рост баред. Барои хондан овозхонии ҳарфҳоро фаъол кунед. Дар майдони рамз хондан хомӯш аст. Бо экранхон аз тирчаҳои панели таҳрир истифода баред."),15,true));
    root = page;
    root = card("Буквы вслух", "Ҳарфҳо бо овоз");
    toggle(root, t("Озвучивать буквы и цифры", "Хондани ҳарфҳо ва рақамҳо"), "key_speech", true);
    Switch independent=new Switch(this);
    independent.setText(t("Говорить даже при включённом скринридере","Ҳатто бо экранхони фаъол хондан"));
    independent.setTextColor(Palette.of(this).text);
    independent.setTextSize(16);
    independent.setMinHeight(Ui.dp(this,56));
    independent.setChecked("force".equals(ModelStore.saved(this,"key_speech_mode","auto")));
    independent.setOnCheckedChangeListener((button,checked)->{
      pref("key_speech_mode",checked?"force":"auto");
      if (previewSpeech!=null) previewSpeech.stop();
      refreshSpeechStatus();
    });
    SettingsUi.add(root,independent);
    engineSelector(root);
    toggle(root, t("Системный синтезатор как запасной", "Синтезатори системавӣ ҳамчун эҳтиётӣ"),
        "system_tts_backup",false);
    SettingsUi.add(root,SettingsUi.text(this,t(
        "Выберите «Системный по умолчанию», чтобы использовать голосовой движок Android. Если выбран другой синтезатор, запасной поможет при отсутствии голоса языка раскладки. Нужен установленный офлайн-голос.",
        "Барои истифодаи синтезатори Android «Системавии пешфарз»-ро интихоб кунед. Агар синтезатори дигар овози забони клавиатураро надошта бошад, синтезатори эҳтиётӣ кумак мекунад. Овози офлайни насбшуда лозим аст."),15,true));
    speechStatus = SettingsUi.text(this, "", 15, true);
    SettingsUi.add(root, speechStatus);
    selector(
        root,
        t("Скорость озвучивания букв", "Суръати хондани ҳарфҳо"),
        "key_speech_rate",
        new String[] {"80", "100", "125"},
        new String[] {
          t("Медленнее · 80%", "Оҳистатар · 80%"),
          t("Обычная · 100%", "Одатӣ · 100%"),
          t("Быстрее · 125%", "Тезтар · 125%")
        },
        "100",
        false);
    button(
        root,
        t("Проверить озвучивание буквы", "Санҷиши хондани ҳарф"),
        () -> {
          if (!ModelStore.option(this, "key_speech", true)) {
            Toast.makeText(
                    this,
                    t("Сначала включите озвучивание букв", "Аввал хондани ҳарфҳоро фаъол кунед"),
                    Toast.LENGTH_SHORT)
                .show();
            return;
          }
          if (SelfSpeech.suppressForReader(this)) {
            Toast.makeText(
                    this,
                    t(
                        "Сейчас озвучивает скринридер. Проверка собственной озвучки доступна без"
                            + " него.",
                        "Ҳоло экранхон фаъол аст. Овозхонии худӣ бе экранхон санҷида мешавад."),
                    Toast.LENGTH_LONG)
                .show();
            return;
          }
          if (previewSpeech == null) previewSpeech = new SelfSpeech(this);
          previewSpeech.setActive(true);
          String language = ModelStore.saved(this, "layout", "tg");
          previewSpeech.speakLetter(
              "fa".equals(language) ? "پ" : "en".equals(language) ? "a" : "tg".equals(language) ? "ӣ" : "а", language);
        });
    root = page;
    root = card("Системный голос", "Овози системавӣ");
    SettingsUi.add(
        root,
        SettingsUi.text(
            this,
            t(
                "Используется установленный офлайн-голос языка клавиатуры. Для таджикского нужен"
                    + " таджикский синтезатор. Голоса не входят в клавиатуру.",
                "Овози офлайни насбшудаи забони клавиатура истифода мешавад. Барои тоҷикӣ"
                    + " синтезатори тоҷикӣ лозим аст. Овозҳо ба клавиатура дохил нестанд."),
            15,
            true));
    button(
        root,
        t("Открыть настройки синтезатора речи", "Кушодани танзимоти синтезатори нутқ"),
        () -> {
          try {
            startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
          } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
          }
        });
    SettingsUi.add(
        root,
        SettingsUi.text(
            this,
            t(
                "Во время диктовки озвучивание букв приостанавливается. Новый ввод прерывает"
                    + " предыдущую букву, чтобы речь не отставала от набора.",
                "Ҳангоми дикта хондани ҳарфҳо боздошта мешавад. Пахши нав ҳарфи пешинаро қатъ"
                    + " мекунад, то овоз аз навиштан қафо намонад."),
            15,
            true));
    refreshSpeechStatus();
    root = page;
  }

  private void refreshSpeechStatus() {
    if (speechStatus == null) return;
    String status = SpeechStatus.text(this);
    if (!status.contentEquals(speechStatus.getText())) speechStatus.setText(status);
  }

  private void engineSelector(LinearLayout card) {
    java.util.List<SpeechEngines.Entry> entries = SpeechEngines.list(this);
    String[] ids = new String[entries.size()], labels = new String[entries.size()];
    for (int i = 0; i < ids.length; i++) {
      ids[i] = entries.get(i).id;
      labels[i] = entries.get(i).label;
    }
    selector(
        card,
        t("Синтезатор для букв", "Синтезатор барои ҳарфҳо"),
        "key_speech_engine",
        ids,
        labels,
        "system",
        false);
  }

  private void aboutPage() {
    LinearLayout page = root;
    root = card("Интерфейс", "Интерфейс");
    selector(
        root,
        t("Язык интерфейса", "Забони барнома"),
        "ui",
        new String[] {"auto", "ru", "tg"},
        new String[] {t("Как в телефоне", "Мувофиқи телефон"), "Русский", "Тоҷикӣ"},
        "auto",
        true);

    root = page;
    root = card("О приложении", "Дар бораи барнома");
    Ui.add(
        root, Ui.text(this, "Amin Keyboard 0.21.0", 16));
    Ui.add(root, Ui.text(this, t("Разработчик — AMIN JON", "Таҳиягар — AMIN JON"), 16));
    Ui.add(
        root,
        Ui.text(
            this,
            t(
                "Диктовка обрабатывается на телефоне. Записи не сохраняются и не отправляются на"
                    + " сервер. Буфер обмена читается по нажатию. Для букв используется"
                    + " установленный офлайн-голос.",
                "Дикта дар телефон коркард мешавад. Сабтҳо нигоҳ дошта ва ба сервер фиристода"
                    + " намешаванд. Буфери мубодила бо пахш хонда мешавад. Барои ҳарфҳо овози"
                    + " офлайни насбшуда истифода мешавад."),
            15));
    button(root,t("Как пользоваться клавиатурой","Роҳнамои клавиатура"), () ->
        SettingsUi.dialog(this).setTitle(t("Краткая справка","Роҳнамо"))
        .setMessage(t("Включите Amin Keyboard в настройках Android и выберите её способом ввода. Нажмите на букву или включите ввод при отпускании пальца. При использовании скринридера действуют его жесты.\n\nУдерживайте ввод для эмодзи. Двойной пробел ставит точку. Ведите по пробелу, чтобы передвинуть курсор.\n\nМикрофон справа вверху запускает и останавливает диктовку. В ручном режиме пауза не останавливает запись. Для автозавершения выберите 2, 3 или 5 секунд тишины. В автоматическом режиме ожидание первой речи длится до 10 секунд.",
        "Amin Keyboard-ро дар танзимоти Android фаъол карда, ҳамчун усули воридкунӣ интихоб кунед. Ҳарфро пахш кунед ё воридкуниро ҳангоми бардоштани ангушт фаъол кунед. Бо экранхон ишораҳои он амал мекунанд.\n\nБарои шаклакҳо воридкуниро нигоҳ доред. Ду пахши фосила нуқта мегузорад. Барои ҳаракати курсор рӯи фосила лағжонед.\n\nМикрофон аз рост дар боло диктаро оғоз ва қатъ мекунад. Дар ҳолати дастӣ сабт ҳангоми таваққуф давом меёбад. Барои қатъи худкор 2, 3 ё 5 сония интихоб кунед. Интизории сухани аввал то 10 сония аст."))
        .setPositiveButton(t("Закрыть","Пӯшидан"),null).show());
    button(root, t("Компоненты и лицензии", "Ҷузъҳо ва иҷозатномаҳо"), () -> about());
    root = page;
  }

  private void editSecretPref(String key, String title, boolean mask) {
    android.app.AlertDialog.Builder builder = SettingsUi.dialog(this);
    EditText field = new EditText(builder.getContext());
    field.setSaveEnabled(false);
    field.setSingleLine(mask);
    if (mask) {
      field.setInputType(
          android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }
    field.setText(ModelStore.saved(this, key, ""));
    builder
        .setTitle(title)
        .setView(field)
        .setPositiveButton(
            t("Сохранить", "Сабт"),
            (d, w) -> {
              pref(key, field.getText().toString().trim());
              Toast.makeText(this, t("Сохранено", "Сабт шуд"), Toast.LENGTH_SHORT).show();
            })
        .setNegativeButton(t("Отмена", "Бекор"), null)
        .show();
  }

  private void preview(String cue) {
    if (previewSounds == null) previewSounds = new Sounds(this);
    handler.postDelayed(
        () -> {
          if (!isFinishing() && previewSounds != null) previewSounds.preview(cue);
        },
        350);
  }

  private void selector(
      LinearLayout card,
      String label,
      String key,
      String[] values,
      String[] labels,
      String fallback,
      boolean reload) {
    TextView title = SettingsUi.text(this, label, 16, false);
    title.setTypeface(null, Typeface.BOLD);
    SettingsUi.add(card, title);
    Button choose = SettingsUi.button(this, "", false);
    choose.setId(View.generateViewId());
    choose.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    choose.setCompoundDrawablesRelative(
        null, null, SettingsUi.glyph(this, "down", Palette.of(this).accent, 20), null);
    title.setLabelFor(choose.getId());
    Runnable update =
        () -> {
          String value = ModelStore.saved(this, key, fallback);
          int index = 0;
          for (int i = 0; i < values.length; i++) if (values[i].equals(value)) index = i;
          choose.setText(labels[index]);
          choose.setContentDescription(
              label + ": " + labels[index] + ". " + t("Изменить", "Иваз кардан"));
        };
    update.run();
    choose.setOnClickListener(
        v -> {
          String current = ModelStore.saved(this, key, fallback);
          int index = 0;
          for (int i = 0; i < values.length; i++) if (values[i].equals(current)) index = i;
          SettingsUi.dialog(this)
              .setTitle(label)
              .setSingleChoiceItems(
                  labels,
                  index,
                  (dialog, which) -> {
                    pref(key, values[which]);
                    dialog.dismiss();
                    if (reload) {
                      scrollPositions[SettingsSections.index(section)] = scroll.getScrollY();
                      show();
                    } else {
                      update.run();
                      if (sample != null) sample.refresh();
                    }
                  })
              .setNegativeButton(t("Отмена", "Бекор"), null)
              .show();
        });
    SettingsUi.add(card, choose);
  }

  private void toggle(LinearLayout card, String label, String key, boolean fallback) {
    Switch control = new Switch(this);
    control.setText(label);
    control.setTextColor(Palette.of(this).text);
    control.setTextSize(16);
    control.setShowText(false);
    control.setMinHeight(Ui.dp(this, 56));
    control.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
    control.setThumbTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {Palette.of(this).accent, Palette.of(this).muted}));
    control.setTrackTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {Palette.of(this).tint, Palette.of(this).border}));
    control.setChecked(ModelStore.option(this, key, fallback));
    control.setOnCheckedChangeListener(
        (b, value) -> {
          getSharedPreferences("amin", 0).edit().putBoolean(key, value).apply();
          if (key.equals("key_speech") && previewSpeech != null && !value) previewSpeech.stop();
          if (key.equals("system_tts_backup") && previewSpeech != null) {
            previewSpeech.close();
            previewSpeech=null;
          }
          refreshSpeechStatus();
          if (sample != null) sample.refresh();
          refreshInputStatus();
        });
    SettingsUi.add(card, control);
  }

  private void button(LinearLayout l, String s, Runnable action) {
    Button b = SettingsUi.button(this, s, false);
    b.setOnClickListener(v -> action.run());
    Ui.add(l, b);
  }

  private void permission() {
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
      Toast.makeText(
              this,
              t(
                  "Микрофон разрешён. Вернитесь в поле ввода и нажмите «Голосовой ввод».",
                  "Микрофон иҷозат дорад. Ба майдони матн баргашта, воридкунии овозиро пахш"
                      + " кунед."),
              Toast.LENGTH_LONG)
          .show();
    else requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 10);
  }

  @Override
  public void onRequestPermissionsResult(int r, String[] p, int[] g) {
    super.onRequestPermissionsResult(r, p, g);
    if (r == 10)
      Toast.makeText(
              this,
              g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED
                  ? t("Микрофон разрешён", "Микрофон иҷозат дода шуд")
                  : t(
                      "Микрофон не разрешён. Клавиатурой можно пользоваться без голосового ввода.",
                      "Микрофон иҷозат надорад. Воридкунии матн бо тугмаҳо дастрас аст."),
              Toast.LENGTH_LONG)
          .show();
  }

  private String modelName(int i) {
    switch (i) {
      case 0:
        return t("Таджикский", "Тоҷикӣ");
      case 1:
        return t("Русский и английский", "Русӣ ва англисӣ");
      case 3:
        return t("Фарси", "Форсӣ");
      case 4:
        return t("Узбекский · два алфавита", "Ӯзбекӣ · ду алифбо");
      case 5:
        return t("Казахский и кыргызский", "Қазоқӣ ва қирғизӣ");
      case 6:
        return t("Арабский", "Арабӣ");
      default:
        return t("Турецкий и азербайджанский", "Туркӣ ва озарбойҷонӣ");
    }
  }

  private void modelButtons() {
    models.removeAllViews();
    int current =
        VoiceCatalog.model(
            VoiceCatalog.resolve(
                ModelStore.saved(this, "voice_language", "keyboard"),
                ModelStore.saved(this, "layout", "tg")));
    for (int i = 0; i < VoiceCatalog.MODEL_IDS.length; i++) {
      if (i == VoiceCatalog.VAD) continue;
      final int id = i;
      String name = modelName(i);
      LinearLayout card =
          SettingsUi.card(
              models,
              name,
              String.format(java.util.Locale.US, "%.1f", VoiceCatalog.SIZES[i] / 1000000.0)
                  + " "
                  + t("МБ для скачивания", "МБ барои боргирӣ"));
      if (i == current) {
        card.setBackground(
            SettingsUi.surface(this, Palette.of(this).card, Palette.of(this).accent));
        TextView selected =
            SettingsUi.text(
                this, t("Для текущего языка диктовки", "Барои забони кунунии дикта"), 14, false);
        selected.setTextColor(Palette.of(this).accent);
        SettingsUi.add(card, selected);
      }
      CheckBox selectedModel = new CheckBox(this);
      selectedModel.setText(t("Выбрать для загрузки", "Интихоб барои боргирӣ"));
      selectedModel.setContentDescription(
          t("Выбрать для загрузки. ", "Интихоб барои боргирӣ. ") + name);
      selectedModel.setTextColor(Palette.of(this).text);
      selectedModel.setTextSize(15);
      selectedModel.setMinHeight(Ui.dp(this, 48));
      selectedModel.setButtonTintList(ColorStateList.valueOf(Palette.of(this).accent));
      selectedModel.setChecked(batchChoice[i]);
      selectedModel.setOnCheckedChangeListener(
          (control, value) -> {
            batchChoice[id] = value;
            getSharedPreferences("amin", 0)
                .edit()
                .putString("setup_models", DownloadPlan.encode(chosenModels()))
                .apply();
            refreshModelRows();
          });
      SettingsUi.add(card, selectedModel);
      modelStatuses[i] = SettingsUi.text(this, "", 15, true);
      SettingsUi.add(card, modelStatuses[i]);
      Button download =
          SettingsUi.button(this, t("Скачать или продолжить", "Боргирӣ ё идома"), true);
      download.setOnClickListener(
          v -> {
            if (ModelStore.busy) return;
            ModelStore.download(this, id);
            refreshModelRows();
          });
      SettingsUi.add(card, download);
      modelDownloads[i] = download;
      Button delete = SettingsUi.button(this, t("Удалить модель", "Нест кардани модел"), false);
      delete.setContentDescription(t("Удалить модель. ", "Нест кардани модел. ") + name);
      delete.setOnClickListener(
          v -> {
            if (ModelStore.busy || AminIme.voiceRunning) {
              Toast.makeText(
                      this,
                      t(
                          "Сначала остановите загрузку или диктовку",
                          "Аввал боргирӣ ё диктаро боздоред"),
                      Toast.LENGTH_SHORT)
                  .show();
              return;
            }
            SettingsUi.dialog(this)
                .setTitle(name)
                .setMessage(t("Удалить скачанную модель?", "Модели боргиришуда нест карда шавад?"))
                .setPositiveButton(
                    t("Удалить", "Нест кардан"),
                    (d, w) -> {
                      ModelStore.delete(this, id);
                      refreshModelRows();
                    })
                .setNegativeButton(t("Отмена", "Бекор"), null)
                .show();
          });
      SettingsUi.add(card, delete);
      modelDeletes[i] = delete;
    }
  }

  private void refreshModelRows() {
    if (downloadState != null && !progressText().contentEquals(downloadState.getText()))
      downloadState.setText(progressText());
    if (modelProgress != null) {
      modelProgress.setProgress(ModelStore.percent);
      modelProgress.setVisibility(ModelStore.busy ? View.VISIBLE : View.GONE);
    }
    if (modelPause != null) {
      modelPause.setText(
          ModelStore.busy
              ? t("Приостановить загрузку", "Таваққуфи боргирӣ")
              : t("Продолжить очередь загрузки", "Идомаи навбати боргирӣ"));
      modelPause.setContentDescription(modelPause.getText());
      modelPause.setVisibility(
          ModelStore.busy || ModelStore.hasPending(this) ? View.VISIBLE : View.GONE);
      modelPause.setEnabled(ModelStore.busy ? !ModelStore.cancel : ModelStore.hasPending(this));
    }
    if (batchSummary != null)
      batchSummary.setText(
          t("Выбрано пакетов: ", "Бастаҳои интихобшуда: ")
              + chosenModels().length
              + t(" · осталось ", " · боқӣ ")
              + ModelStore.size(this, chosenModels()));
    if (batchSelected != null)
      batchSelected.setEnabled(!ModelStore.busy && chosenModels().length > 0);
    if (batchAll != null) batchAll.setEnabled(!ModelStore.busy);
    for (int i = 0; i < modelStatuses.length; i++)
      if (modelStatuses[i] != null) {
        boolean ready = ModelStore.ready(this, i);
        String status =
            ready
                ? t(
                    "Установлено · доступно без интернета",
                    "Насб шудааст · бе интернет дастрас аст")
                : ModelStore.damaged(this,i)
                    ? t("Файл повреждён. Скачайте заново", "Файл вайрон аст. Аз нав боргирӣ кунед")
                    : ModelStore.available(this,i) ? t("Проверка файлов…","Санҷиши файлҳо…")
                    : t("Не скачано", "Боргирӣ нашудааст");
        if (!status.contentEquals(modelStatuses[i].getText())) modelStatuses[i].setText(status);
        modelStatuses[i].setTextColor(ready ? Palette.of(this).accent : Palette.of(this).muted);
        String label =
            ready
                ? t("Модель установлена", "Модел насб шудааст")
                : t("Скачать или продолжить", "Боргирӣ ё идома");
        if (!label.contentEquals(modelDownloads[i].getText())) modelDownloads[i].setText(label);
        modelDownloads[i].setContentDescription(label + ". " + modelName(i));
        modelDownloads[i].setEnabled(!ModelStore.available(this,i) && !ModelStore.busy);
        modelDownloads[i].setVisibility(ready ? View.GONE : View.VISIBLE);
        modelDeletes[i].setVisibility(ready ? View.VISIBLE : View.GONE);
        modelDeletes[i].setEnabled(ready && !ModelStore.busy && !AminIme.voiceRunning);
      }
  }

  private void refreshInputStatus() {
    if (inputStatus == null) return;
    String value =
        InputSettings.selected(this)
            ? t(
                "Amin Keyboard выбрана текущим способом ввода",
                "Amin Keyboard ҳамчун усули ҷории воридкунӣ интихоб шудааст")
            : InputSettings.enabled(this)
                ? t(
                    "Клавиатура включена. Выберите её в настройках способа ввода.",
                    "Клавиатура фаъол аст. Онро дар танзимоти усули воридкунӣ интихоб кунед.")
                : t(
                    "Сначала включите Amin Keyboard в Android",
                    "Аввал Amin Keyboard-ро дар Android фаъол кунед");
    if (!value.contentEquals(inputStatus.getText())) inputStatus.setText(value);
  }

  private int[] chosenModels() {
    java.util.ArrayList<Integer> ids = new java.util.ArrayList<Integer>();
    for (int id : DownloadPlan.all()) if (batchChoice[id]) ids.add(id);
    int[] out = new int[ids.size()];
    for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
    return out;
  }

  private void confirmModels(int[] ids) {
    if (ModelStore.busy) return;
    SettingsUi.dialog(this)
        .setTitle(t("Скачать модели?", "Моделҳо боргирӣ шаванд?"))
        .setMessage(
            t("Осталось скачать примерно ", "Барои боргирӣ тақрибан ")
                + ModelStore.size(this, ids)
                + t(
                    ". Общие и уже установленные пакеты повторно не загружаются.",
                    ". Бастаҳои умумӣ ва насбшуда дубора боргирӣ намешаванд."))
        .setPositiveButton(
            t("Скачать", "Боргирӣ"),
            (d, w) -> {
              ModelStore.downloadMany(this, ids);
              refreshModelRows();
            })
        .setNegativeButton(t("Отмена", "Бекор"), null)
        .show();
  }

  private void diagnosticsPage() {
    LinearLayout page = root;
    root = card("Проверка работы", "Санҷиши кор");
    SettingsUi.add(root,SettingsUi.text(this, "Amin Keyboard 0.15.0 · Android " + Build.VERSION.RELEASE
        + " · " + Build.SUPPORTED_ABIS[0],14,true));
    Ui.add(
        root,
        SettingsUi.text(
            this,
            t(
                "Проверка покажет состояние разрешений, клавиатуры, голоса и файлов моделей."
                    + " Микрофон при этом не записывает звук.",
                "Санҷиш ҳолати иҷозатҳо, клавиатура, овоз ва файлҳои моделҳоро нишон медиҳад."
                    + " Микрофон дар ин вақт садо сабт намекунад."),
            15,
            true));
    diagnosticStatus =
        SettingsUi.text(
            this, t("Нажмите «Проверить работу»", "«Санҷиши кор»-ро пахш кунед"), 15, false);
    diagnosticStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    Ui.add(root, diagnosticStatus);
    button(
        root,
        t("Проверить работу", "Санҷиши кор"),
        () -> {
          if (previewSpeech == null) previewSpeech = new SelfSpeech(this);
          previewSpeech.setActive(true);
          String language = ModelStore.saved(this, "layout", "tg");
          previewSpeech.speakLetter(
              "fa".equals(language) ? "پ" : "en".equals(language) ? "a" : "tg".equals(language) ? "ӣ" : "а", language);
          diagnosticRunning = true;
          ModelStore.inspect(this);
          updateDiagnosticSummary();
        });
    button(
        root,
        t("Открыть настройки озвучивания", "Кушодани танзимоти овозхонӣ"),
        () -> select("speech"));
    root = page;
    root = card("Скорость ввода", "Суръати воридкунӣ");
    timingStatus=SettingsUi.text(this,KeyTiming.summary(Ui.tj(this)),16,false);
    timingStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    SettingsUi.add(root,timingStatus);
    SettingsUi.add(root,SettingsUi.text(this,t(
        "Замеры с запуска процесса. Отсчёт начинается с метки события отпускания в Android. Время до создания события и время показа буквы в приложении не учитываются. Интервал до команды может включать паузу пользователя. Текст и нажатия в полях пароля не записываются.",
        "Ченкунӣ аз оғози барнома. Вақти намоиши ҳарф дар барнома ҳисоб намешавад. Фосила то фармон метавонад таваққуфи корбарро дар бар гирад. Матн ва пахшҳо дар майдони рамз сабт намешаванд."),15,true));
    button(root,t("Обновить замеры","Нав кардани натиҷаҳо"),()->timingStatus.setText(KeyTiming.summary(Ui.tj(this))));
    button(root,t("Сбросить замеры","Пок кардани натиҷаҳо"),()->{
      KeyTiming.reset();
      timingStatus.setText(KeyTiming.summary(Ui.tj(this)));
    });
    root = page;
    root = card("Отчёт об ошибках", "Ҳисоботи хатоҳо");
    Ui.add(
        root,
        SettingsUi.text(
            this,
            t(
                "ZIP содержит технические настройки, состояние моделей и журнал ошибок. Набранный"
                    + " текст, диктовка, аудио и пароли не включаются. Отправка выполняется только"
                    + " по вашему выбору.",
                "ZIP танзимоти техникӣ, ҳолати моделҳо ва журнали хатоҳоро дорад. Матни"
                    + " навишташуда, дикта, садо ва рамзҳо дохил намешаванд. Фиристодан танҳо бо"
                    + " интихоби шумо иҷро мешавад."),
            15,
            true));
    reportStatus = SettingsUi.text(this,"",15,false);
    reportStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    reportStatus.setVisibility(View.GONE);
    Ui.add(root,reportStatus);
    if (reportBusy) reportState("Собираю отчёт…","Омодасозии ҳисобот…");
    button(root, t("Сохранить отчёт", "Нигоҳ доштани ҳисобот"), () -> exportReport(false));
    button(root, t("Поделиться отчётом", "Мубодилаи ҳисобот"), () -> exportReport(true));
    root = page;
  }

  private void updateDiagnosticSummary() {
    if (diagnosticStatus == null || !diagnosticRunning) return;
    int count=0;
    StringBuilder errors = new StringBuilder();
    for (int id: DownloadPlan.all()) {
      if (ModelStore.ready(this,id)) count++;
      if (ModelStore.damaged(this,id)) errors.append("\n").append(t("Повреждено: ","Вайрон шудааст: ")).append(modelName(id));
    }
    String value =
        (InputSettings.selected(this)
                ? t("Клавиатура выбрана", "Клавиатура интихоб шудааст")
                : t("Клавиатура не выбрана", "Клавиатура интихоб нашудааст"))
            + "\n"
            + (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED
                ? t("Микрофон разрешён", "Микрофон иҷозат дорад")
                : t("Микрофон не разрешён", "Микрофон иҷозат надорад"))
            + "\n"
            + SpeechStatus.text(this)
            + "\n" + t("Готовых моделей: ","Моделҳои омода: ") + count + " / " + DownloadPlan.all().length
            + errors;
    if (!value.contentEquals(diagnosticStatus.getText())) diagnosticStatus.setText(value);
  }

  private void exportReport(boolean share) {
    if (reportBusy) return;
    reportBusy = true;
    reportState("Собираю отчёт…","Омодасозии ҳисобот…");
    new Thread(
            () -> {
              try {
                final File report = Diagnostics.createReport(this);
                handler.post(
                    () -> {
                      reportBusy = false;
                      if (isFinishing() || isDestroyed()) return;
                      pendingReport = report;
                      if (share) reportState("Отчёт готов к отправке","Ҳисобот барои фиристодан омода аст");
                      else reportState("Выберите место сохранения","Ҷойи нигоҳдориро интихоб кунед");
                      try {
                        if (share) {
                          Uri uri = DiagnosticsProvider.uri(this, report);
                          Intent send =
                              new Intent(Intent.ACTION_SEND)
                                  .setType("application/zip")
                                  .putExtra(Intent.EXTRA_STREAM, uri)
                                  .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                          send.setClipData(ClipData.newRawUri("Amin Keyboard diagnostics", uri));
                          startActivity(
                              Intent.createChooser(
                                  send, t("Отправить отчёт", "Фиристодани ҳисобот")));
                        } else {
                          Intent save =
                              new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                  .addCategory(Intent.CATEGORY_OPENABLE)
                                  .setType("application/zip")
                                  .putExtra(Intent.EXTRA_TITLE, report.getName());
                          startActivityForResult(save, 701);
                        }
                      } catch (ActivityNotFoundException | SecurityException e) {
                        reportState("Не удалось открыть сохранение или отправку отчёта","Интихоби ҷойи нигоҳдорӣ ё фиристодан кушода нашуд");
                        Diagnostics.error(this, "report_destination_failed", e);
                        Toast.makeText(
                                this,
                                t(
                                    "Не удалось открыть сохранение или отправку отчёта",
                                    "Нигоҳдорӣ ё фиристодани ҳисобот кушода нашуд"),
                                Toast.LENGTH_LONG)
                            .show();
                      }
                    });
              } catch (Exception error) {
                Diagnostics.error(this, "report_creation_failed", error);
                handler.post(
                    () -> {
                      reportBusy = false;
                      reportState("Не удалось собрать отчёт","Ҳисобот омода нашуд");
                      if (!isDestroyed())
                        Toast.makeText(
                                this,
                                t("Не удалось собрать отчёт", "Ҳисобот омода нашуд"),
                                Toast.LENGTH_LONG)
                            .show();
                    });
              }
            },
            "AminReport")
        .start();
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 700 && result == RESULT_OK && data != null) {
      java.util.Arrays.fill(batchChoice, false);
      for (int id : DownloadPlan.decode(ModelStore.saved(this, "setup_models", "0,1")))
        batchChoice[id] = true;
      String destination = SettingsSections.valid(data.getStringExtra("section"));
      if (destination.equals(section)) render();
      else select(destination);
    }
    if (request == 701 && (result != RESULT_OK || data == null || data.getData() == null || pendingReport == null)) {
      pendingReport = null;
      if (result == RESULT_CANCELED) reportState("Сохранение отменено","Нигоҳдорӣ бекор шуд");
      else reportState("Не удалось сохранить отчёт","Ҳисобот нигоҳ дошта нашуд");
      return;
    }
    if (request == 701
        && result == RESULT_OK
        && data != null
        && data.getData() != null
        && pendingReport != null) {
      final File source = pendingReport;
      pendingReport=null;
      reportBusy=true;
      reportState("Сохраняю отчёт…","Нигоҳдории ҳисобот…");
      final Uri target = data.getData();
      new Thread(
              () -> {
                try (InputStream in = new FileInputStream(source);
                    OutputStream out = getContentResolver().openOutputStream(target)) {
                  if (out == null) throw new IOException("No output stream");
                  byte[] bytes = new byte[8192];
                  int count;
                  while ((count = in.read(bytes)) != -1) out.write(bytes, 0, count);
                } catch (Exception error) {
                  Diagnostics.error(this, "report_save_failed", error);
                  handler.post(() -> {
                    reportBusy = false;
                    reportState("Не удалось сохранить отчёт","Ҳисобот нигоҳ дошта нашуд");
                  });
                  return;
                }
                handler.post(() -> {
                  reportBusy = false;
                  reportState("Отчёт сохранён","Ҳисобот нигоҳ дошта шуд");
                });
              },
              "AminReportSave")
          .start();
    }
  }

  private String progressText() {
    return ModelStore.busy
        ? (ModelStore.queuePosition > 0
                ? ModelStore.queuePosition + " / " + ModelStore.queueCount + " · "
                : "")
            + ModelStore.status
            + " — "
            + ModelStore.percent
            + "%"
        : ModelStore.status.isEmpty()
            ? t("Загрузка не выполняется", "Боргирӣ оғоз нашудааст")
            : ModelStore.status;
  }

  private final Runnable tick =
      new Runnable() {


        public void run() {
          refreshModelRows();
          refreshSpeechStatus();
          updateDiagnosticSummary();


          handler.postDelayed(this, 800);
        }
      };

  @Override
  public void onResume() {
    super.onResume();
    if (timingStatus!=null) timingStatus.setText(KeyTiming.summary(Ui.tj(this)));
    refreshInputStatus();
    handler.removeCallbacks(tick);
    handler.post(tick);
  }

  @Override
  public void onPause() {
    handler.removeCallbacks(tick);
    if (diagnosticRunning && diagnosticStatus != null) {
      updateDiagnosticSummary();
      diagnosticRunning = false;
      if (diagnosticStatus.getText().toString().contains(t("Подключаю синтезатор речи…","Пайвастшавӣ ба синтезатори нутқ…")))
        diagnosticStatus.setText(t("Проверка прервана. Нажмите «Проверить работу»","Санҷиш қатъ шуд. «Санҷиши кор»-ро пахш кунед"));
    }
    if (previewSpeech != null) {
      previewSpeech.close();
      previewSpeech = null;
    }
    super.onPause();
  }

  @Override
  public void onDestroy() {
    handler.removeCallbacksAndMessages(null);
    if (previewSounds != null) {
      previewSounds.release();
      previewSounds = null;
    }
    if (previewSpeech != null) previewSpeech.close();
    super.onDestroy();
  }

  private void about() {
    String info =
        t(
            "Доступная клавиатура с таджикской, русской, английской и персидской раскладками и голосовым вводом"
                + " на телефоне.\n\n"
                + "Разработчик Amin Keyboard — AMIN JON.\n\n"
                + "TinyASR — dkaraush / TelegramMessenger, GPL-3.0-or-later. Исходный код"
                + " прилагается к выпуску.\n\n"
                + "Звуки Apple взяты из предоставленного пользователем архива. Разрешение на их"
                + " использование этим архивом не предоставляется.\n\n"
                + "Микрофон работает только после нажатия. Записи не сохраняются и не отправляются"
                + " на сервер. Для скачивания моделей требуется интернет.",
            "Клавиатураи дастрас бо забонҳои тоҷикӣ, русӣ, англисӣ ва форсӣ ва воридкунии овозӣ дар"
                + " телефон.\n\n"
                + "Таҳиягар — AMIN JON.\n\n"
                + "TinyASR — dkaraush / TelegramMessenger, GPL-3.0-or-later. Рамзи манбаъ ҳамроҳи"
                + " нусха дода мешавад.\n\n"
                + "Садоҳои Apple аз бойгонии пешниҳодкардаи корбар гирифта шудаанд. Бойгонӣ барои"
                + " истифодаи онҳо иҷозатнома намедиҳад.\n\n"
                + "Микрофон танҳо пас аз пахш фаъол мешавад. Сабтҳо нигоҳ дошта ва ба сервер"
                + " фиристода намешаванд. Интернет барои боргирии моделҳо лозим аст.");
    SettingsUi.dialog(this)
        .setTitle("Amin Keyboard")
        .setMessage(info)
        .setPositiveButton(t("Закрыть", "Пӯшидан"), null)
        .show();
  }
}
