// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public final class SetupActivity extends Activity {
  private int step;
  private final boolean[] selected = new boolean[VoiceCatalog.MODEL_IDS.length];
  private final Handler handler = new Handler(Looper.getMainLooper());
  private TextView status;
  private SelfSpeech speech;
  private boolean closed;

  private String t(String ru, String tg) {
    return Ui.t(this, ru, tg);
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    setVolumeControlStream(AudioManager.STREAM_MUSIC);
    step = state == null ? ModelStore.number(this, "setup_step", 0) : state.getInt("step", 0);
    if (getIntent().getBooleanExtra("restart", false) && state == null) step = 0;
    step = Math.max(0, Math.min(4, step));
    String saved = ModelStore.saved(this, "setup_models", "0,1");
    for (int id : DownloadPlan.decode(saved)) selected[id] = true;
    if (state != null) {
      boolean[] values = state.getBooleanArray("selected");
      if (values != null && values.length == selected.length)
        System.arraycopy(values, 0, selected, 0, values.length);
    }
    render();
    if (step == 0
        && !ModelStore.option(this, "setup_mic_asked", false)
        && getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE))
      handler.post(() -> requestMicrophone(false));
  }

  @Override
  public void onSaveInstanceState(Bundle out) {
    out.putInt("step", step);
    out.putBooleanArray("selected", selected);
    super.onSaveInstanceState(out);
  }

  private void save() {
    getSharedPreferences("amin", 0)
        .edit()
        .putInt("setup_step", step)
        .putString("setup_models", DownloadPlan.encode(chosen()))
        .apply();
  }

  private int[] chosen() {
    ArrayList<Integer> ids = new ArrayList<Integer>();
    for (int i : DownloadPlan.all()) if (selected[i]) ids.add(i);
    int[] a = new int[ids.size()];
    for (int i = 0; i < a.length; i++) a[i] = ids.get(i);
    return a;
  }

  private Button button(LinearLayout card, String label, boolean primary, Runnable action) {
    Button b = SettingsUi.button(this, label, primary);
    b.setOnClickListener(v -> action.run());
    SettingsUi.add(card, b);
    return b;
  }

  private void info(LinearLayout card, String text) {
    SettingsUi.add(card, SettingsUi.text(this, text, 16, true));
  }

  private void render() {
    save();
    status = null;
    LinearLayout shell = Ui.column(this);
    shell.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 12));
    shell.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          int top = insets.getSystemWindowInsetTop(), bottom = insets.getSystemWindowInsetBottom();
          v.setPadding(
              Ui.dp(this, 16), top + Ui.dp(this, 12), Ui.dp(this, 16), bottom + Ui.dp(this, 8));
          return insets;
        });
    setContentView(shell);
    Palette.bars(this);
    boolean compact =
        getResources().getConfiguration().screenHeightDp < 600
            || getResources().getConfiguration().fontScale > 1.3f;
    if (!compact) SettingsUi.add(shell, SettingsUi.brand(this));
    LinearLayout steps = new LinearLayout(this);
    steps.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    for (int k = 0; k < 5; k++) {
      View part = new View(this);
      part.setBackground(
          SettingsUi.surface(
              this, k <= step ? Palette.of(this).accent : Palette.of(this).border, 0));
      LinearLayout.LayoutParams bar = new LinearLayout.LayoutParams(0, Ui.dp(this, 5), 1);
      bar.setMargins(0, Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 3));
      steps.addView(part, bar);
    }
    shell.addView(steps);
    SettingsUi.add(
        shell,
        SettingsUi.text(
            this,
            t("Первый запуск · шаг ", "Оғози аввал · қадами ") + (step + 1) + t(" из 5", " аз 5"),
            15,
            true));
    ScrollView scroll = new ScrollView(this);
    LinearLayout page = new LinearLayout(this);
    page.setOrientation(1);
    scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    String[] titles = {
      t("Микрофон и разрешения", "Микрофон ва иҷозатҳо"),
      t("Включите клавиатуру", "Клавиатураро фаъол кунед"),
      t("Выберите способ ввода", "Усули воридкуниро интихоб кунед"),
      t("Голос для букв", "Овоз барои ҳарфҳо"),
      t("Модели диктовки", "Моделҳои дикта")
    };
    LinearLayout card = SettingsUi.card(page, titles[step], null);
    status = SettingsUi.text(this, "", 15, false);
    status.setTextColor(Palette.of(this).accent);
    SettingsUi.add(card, status);
    switch (step) {
      case 0:
        info(
            card,
            t(
                "Для диктовки разрешите запись звука. Клавиатурой можно пользоваться и без"
                    + " микрофона. Интернет и вибрация не требуют отдельных запросов. Для"
                    + " сохранения отчёта вы сами выберете файл.",
                "Барои дикта сабти садоро иҷозат диҳед. Клавиатура бе микрофон ҳам кор мекунад."
                    + " Интернет ва ларзиш дархости ҷудогона надоранд. Барои нигоҳ доштани ҳисобот"
                    + " файлро худатон интихоб мекунед."));
        button(
            card,
            t("Разрешить микрофон", "Иҷозат ба микрофон"),
            true,
            () -> requestMicrophone(true));
        break;
      case 1:
        info(
            card,
            t(
                "В системном списке включите Amin Keyboard и подтвердите предупреждение Android.",
                "Дар рӯйхати система Amin Keyboard-ро фаъол карда огоҳии Android-ро тасдиқ"
                    + " кунед."));
        button(
            card,
            t("1. Включить клавиатуру", "1. Фаъол кардани клавиатура"),
            true,
            () -> InputSettings.open(this));
        break;
      case 2:
        info(
            card,
            t(
                "Откроются настройки способов ввода. Выберите Amin Keyboard текущей клавиатурой."
                    + " Этот выбор подтверждается вручную в Android.",
                "Танзимоти усулҳои воридкунӣ кушода мешавад. Amin Keyboard-ро ҳамчун клавиатураи"
                    + " ҷорӣ интихоб кунед. Ин интихоб дар Android дастӣ тасдиқ мешавад."));
        button(
            card,
            t("2. Выбрать Amin Keyboard", "2. Интихоби Amin Keyboard"),
            true,
            () -> InputSettings.open(this));
        break;
      case 3:
        info(
            card,
            t(
                "Для озвучивания букв выберите установленный синтезатор. Для таджикского нужен"
                    + " таджикский офлайн-голос. Голоса не входят в клавиатуру. Если скринридер"
                    + " включён, автоматическая озвучка приостановлена.",
                "Барои хондани ҳарфҳо синтезатори насбшударо интихоб кунед. Барои тоҷикӣ овози"
                    + " офлайни тоҷикӣ лозим аст. Овозҳо ба клавиатура дохил нестанд. Ҳангоми фаъол"
                    + " будани экранхон овозхонии худкор боздошта мешавад."));
        engineButton(card);
        button(
            card,
            t("Проверить озвучивание", "Санҷиши овозхонӣ"),
            true,
            () -> {
              if (speech == null) speech = new SelfSpeech(this);
              speech.setActive(true);
              String language = ModelStore.saved(this, "layout", "tg");
              speech.speakLetter(
                  "fa".equals(language) ? "پ" : "en".equals(language) ? "a" : "tg".equals(language) ? "ӣ" : "а", language);
              updateStatus();
            });
        button(
            card,
            t("Системные настройки речи", "Танзимоти системавии нутқ"),
            false,
            () -> {
              try {
                startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
              } catch (ActivityNotFoundException e) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
              }
            });
        break;
      case 4:
        info(
            card,
            t(
                "Таджикский и русский с английским отмечены в начале списка. Выберите остальные"
                    + " нужные языки. Общие пакеты не скачиваются дважды.",
                "Тоҷикӣ ва русӣ бо англисӣ дар аввали рӯйхат қайд шудаанд. Забонҳои дигари лозимиро"
                    + " интихоб кунед. Бастаҳои умумӣ ду бор боргирӣ намешаванд."));
        for (int id : DownloadPlan.all()) {
          CheckBox box = new CheckBox(this);
          box.setText(
              modelName(id)
                  + " · "
                  + String.format(Locale.US, "%.1f", VoiceCatalog.SIZES[id] / 1000000.0)
                  + " МБ"
                  + (ModelStore.ready(this, id) ? t(" · установлено", " · насб шудааст") : ""));
          box.setTextColor(Palette.of(this).text);
          box.setTextSize(16);
          box.setMinHeight(Ui.dp(this, 56));
          box.setButtonTintList(
              android.content.res.ColorStateList.valueOf(Palette.of(this).accent));
          box.setChecked(selected[id]);
          box.setOnCheckedChangeListener(
              (b, value) -> {
                selected[id] = value;
                save();
                updateStatus();
              });
          SettingsUi.add(card, box);
        }
        button(
            card,
            t("Скачать выбранные", "Боргирии интихобшудаҳо"),
            true,
            () -> confirmModels(chosen()));
        button(
            card,
            t("Скачать все модели", "Боргирии ҳамаи моделҳо"),
            false,
            () -> confirmModels(DownloadPlan.all()));
        break;
    }
    LinearLayout navigation = new LinearLayout(this);
    if (step > 0) {
      Button back = SettingsUi.button(this, t("Назад", "Бозгашт"), false);
      back.setOnClickListener(
          v -> {
            step--;
            render();
          });
      navigation.addView(back, new LinearLayout.LayoutParams(0, -2, 1));
    }
    Button next =
        SettingsUi.button(this, step == 4 ? t("Готово", "Омода") : t("Далее", "Баъдӣ"), true);
    next.setOnClickListener(
        v -> {
          if (step == 4) finishSetup("keyboard");
          else {
            step++;
            render();
          }
        });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
    lp.leftMargin = Ui.dp(this, 6);
    navigation.addView(next, lp);
    SettingsUi.add(compact ? page : shell, navigation);
    button(
        compact ? page : shell,
        t("Настроить позже", "Баъдтар танзим кардан"),
        false,
        () -> finishSetup("keyboard"));
    updateStatus();
    shell.requestApplyInsets();
  }

  private String modelName(int id) {
    switch (id) {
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

  private void engineButton(LinearLayout card) {
    Button engine =
        button(
            card,
            t("Выбрать синтезатор речи", "Интихоби синтезатори нутқ"),
            false,
            () -> {
              List<SpeechEngines.Entry> entries = SpeechEngines.list(this);
              String[] labels = new String[entries.size()];
              int current = 0;
              String saved = ModelStore.saved(this, "key_speech_engine", "system");
              for (int i = 0; i < labels.length; i++) {
                labels[i] = entries.get(i).label;
                if (entries.get(i).id.equals(saved)) current = i;
              }
              SettingsUi.dialog(this)
                  .setTitle(t("Синтезатор речи", "Синтезатори нутқ"))
                  .setSingleChoiceItems(
                      labels,
                      current,
                      (d, which) -> {
                        getSharedPreferences("amin", 0)
                            .edit()
                            .putString("key_speech_engine", entries.get(which).id)
                            .apply();
                        if (speech != null) {
                          speech.close();
                          speech = null;
                        }
                        d.dismiss();
                        updateStatus();
                      })
                  .setNegativeButton(t("Отмена", "Бекор"), null)
                  .show();
            });
  }

  private void requestMicrophone(boolean fromButton) {
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED) {
      updateStatus();
      return;
    }
    if (fromButton
        && ModelStore.option(this, "setup_mic_asked", false)
        && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
      startActivity(
          new Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.fromParts("package", getPackageName(), null)));
      return;
    }
    getSharedPreferences("amin", 0).edit().putBoolean("setup_mic_asked", true).apply();
    requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 10);
  }

  private void confirmModels(int[] ids) {
    if (ModelStore.busy) {
      Toast.makeText(
              this,
              t(
                  "Уже идёт загрузка. Сначала остановите её или дождитесь завершения.",
                  "Боргирӣ идома дорад. Аввал онро боздоред ё анҷомашро интизор шавед."),
              Toast.LENGTH_LONG)
          .show();
      return;
    }
    if (ids.length == 0) {
      Toast.makeText(
              this,
              t("Выберите хотя бы один язык", "Ҳадди ақал як забонро интихоб кунед"),
              Toast.LENGTH_SHORT)
          .show();
      return;
    }
    SettingsUi.dialog(this)
        .setTitle(t("Скачать модели?", "Моделҳо боргирӣ шаванд?"))
        .setMessage(
            t("Осталось скачать примерно ", "Барои боргирӣ тақрибан ")
                + ModelStore.size(this, ids)
                + t(
                    ". Уже установленные пакеты повторно не загружаются.",
                    ". Бастаҳои насбшуда дубора боргирӣ намешаванд."))
        .setPositiveButton(
            t("Скачать", "Боргирӣ"),
            (d, w) -> {
              getSharedPreferences("amin", 0)
                  .edit()
                  .putString("setup_models", DownloadPlan.encode(ids))
                  .apply();
              ModelStore.downloadMany(this, ids);
              finishSetup("models");
            })
        .setNegativeButton(t("Позже", "Баъдтар"), null)
        .show();
  }

  private void finishSetup(String section) {
    getSharedPreferences("amin", 0)
        .edit()
        .putBoolean("setup_complete", true)
        .putInt("setup_step", 0)
        .apply();
    setResult(RESULT_OK, new Intent().putExtra("section", section));
    finish();
  }

  private void updateStatus() {
    if (status == null) return;
    String text = "";
    if (step == 0)
      text =
          checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
              ? t("Микрофон разрешён", "Микрофон иҷозат дорад")
              : t(
                  "Для диктовки нужен доступ к микрофону",
                  "Барои дикта иҷозати микрофон лозим аст");
    if (step == 1)
      text =
          InputSettings.enabled(this)
              ? t("Клавиатура включена", "Клавиатура фаъол аст")
              : t("Клавиатура пока не включена", "Клавиатура ҳоло фаъол нест");
    if (step == 2)
      text =
          InputSettings.selected(this)
              ? t("Amin Keyboard выбрана", "Amin Keyboard интихоб шудааст")
              : t("Выберите Amin Keyboard в Android", "Amin Keyboard-ро дар Android интихоб кунед");
    if (step == 3) text = SpeechStatus.text(this);
    if (step == 4)
      text =
          t("Выбрано пакетов: ", "Бастаҳои интихобшуда: ")
              + chosen().length
              + t(" · осталось ", " · боқӣ ")
              + ModelStore.size(this, chosen());
    if (!text.contentEquals(status.getText())) status.setText(text);
  }

  private final Runnable tick =
      new Runnable() {
        public void run() {
          if (closed) return;
          updateStatus();
          handler.postDelayed(this, 800);
        }
      };

  @Override
  public void onResume() {
    super.onResume();
    handler.removeCallbacks(tick);
    handler.post(tick);
  }

  @Override
  public void onPause() {
    save();
    handler.removeCallbacks(tick);
    if (speech != null) {
      speech.close();
      speech = null;
    }
    super.onPause();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] result) {
    super.onRequestPermissionsResult(code, permissions, result);
    updateStatus();
  }

  @Override
  public void onDestroy() {
    closed = true;
    handler.removeCallbacksAndMessages(null);
    if (speech != null) speech.close();
    super.onDestroy();
  }
}
