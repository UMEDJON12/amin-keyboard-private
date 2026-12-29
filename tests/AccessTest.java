package com.amin.keyboard;

import static com.amin.keyboard.SettingsAndSpeechTest.*;
import static org.junit.Assert.*;

import android.content.*;
import android.graphics.Rect;
import android.os.*;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class AccessTest {
  SharedPreferences prefs;
  ServiceController<AminIme> ctl;
  AminIme ime;
  TouchBoard board;
  ShadowTextToSpeech speech;
  ShadowVibrator vib;
  AccessibilityManager reader;
  StringBuilder field = new StringBuilder();
  int reads = 0, finishes=0;
  String selection = "";
  boolean reject;
  int caret=-1,extractions, editorActions;
  List<Integer> commands = new ArrayList<>();

  @Before
  public void init() {
    Context app = RuntimeEnvironment.getApplication();
    prefs = app.getSharedPreferences("amin", 0);
    prefs
        .edit()
        .clear()
        .putBoolean("setup_complete", true)
        .putString("ui", "ru")
        .putString("layout", "ru")
        .putBoolean("vibration", true)
        .putBoolean("slide_input", true)
        .putBoolean("read_word", true)
        .putBoolean("read_delete", true)
        .apply();
    AminIme.voiceRunning = false;
    reader = (AccessibilityManager) app.getSystemService(Context.ACCESSIBILITY_SERVICE);
    Shadows.shadowOf(reader).setEnabled(false);
    Shadows.shadowOf(reader).setTouchExplorationEnabled(false);
    Shadows.shadowOf(reader).setEnabledAccessibilityServiceList(Collections.emptyList());
    vib = Shadows.shadowOf((Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE));
    vib.setHasVibrator(true);
  }

  void keyboard(String language) {
    prefs.edit().putString("layout", language).apply();
    ShadowTextToSpeech.addLanguageAvailability(
        Locale.forLanguageTag(SelfSpeechRules.locale(language)));
    ctl = Robolectric.buildService(AminIme.class).create();
    ime = ctl.get();
    Class<?> ic = InputConnection.class;
    Object connection =
        java.lang.reflect.Proxy.newProxyInstance(
            ic.getClassLoader(),
            new Class<?>[] {ic},
            (p, m, a) -> {
              switch (m.getName()) {
                case "performEditorAction":
                  editorActions++;return true;
                case "getExtractedText":
                  extractions++;
                  if(caret<0) return null;
                  ExtractedText snapshot=new ExtractedText();
                  snapshot.text=field.toString();
                  snapshot.partialStartOffset=-1;
                  snapshot.selectionStart=snapshot.selectionEnd=caret;
                  return snapshot;
                case "setSelection":
                  if (caret<0 || reject) return false;
                  caret=(Integer)a[0];return true;
                case "deleteSurroundingText":
                  if (reject) return false;
                  field.setLength(field.length()-(Integer)a[0]);return true;
                case "performContextMenuAction":
                  commands.add((Integer) a[0]);
                  return true;
                case "sendKeyEvent":
                  commands.add(((KeyEvent) a[0]).getKeyCode());
                  return true;
                case "getSelectedText":
                  return selection;
                case "getTextBeforeCursor":
                  reads++;
                  return field.substring(Math.max(0, field.length() - (Integer) a[0]));
                case "finishComposingText": finishes++;return true;
                case "commitText":
                  if (reject) return false;
                  field.append(a[0]);
                  selection = "";
                  return true;
                case "deleteSurroundingTextInCodePoints":
                  if (reject) return false;
                  field.setLength(field.offsetByCodePoints(field.length(), -(Integer) a[0]));
                  return true;
              }
              if (m.getReturnType() == boolean.class) return !reject;
              if (m.getReturnType() == int.class) return 0;
              return null;
            });
    ReflectionHelpers.setField(ime, "mStartedInputConnection", connection);
    board = (TouchBoard) ime.onCreateInputView();
    measure();
    ime.onWindowShown();
    TextToSpeech t = ShadowTextToSpeech.getLastTextToSpeechInstance();
    if (!prefs.getBoolean("key_speech",true) && t==null) return;
    speech = Shadows.shadowOf(t);
    speech.getOnInitListener().onInit(TextToSpeech.SUCCESS);
    idle();
  }

  void measure() {
    int h = board.getLayoutParams().height;
    board.measure(
        View.MeasureSpec.makeMeasureSpec(393, 1073741824),
        View.MeasureSpec.makeMeasureSpec(h, 1073741824));
    board.layout(0, 0, 393, h);
  }

  @After
  public void cleanup() {
    if (ctl != null) ctl.destroy();
    AminIme.voiceRunning = false;
  }

  View key(String s) {
    for (View v : all(board))
      if (v instanceof Button && s.contentEquals(((Button) v).getText())
          || v.getContentDescription() != null
              && v.getContentDescription().toString().startsWith(s)) return v;
    throw new AssertionError(s);
  }

  void event(int action, String label) {
    Rect r = new Rect(-2, -2, -2, -2);
    if (label != null) {
      View v = key(label);
      v.getDrawingRect(r);
      board.offsetDescendantRectToMyCoords(v, r);
    }
    MotionEvent e =
        MotionEvent.obtain(
            0,
            SystemClock.uptimeMillis(),
            action,
            r.centerX(),
            r.centerY() - board.getScrollY(),
            0);
    board.dispatchTouchEvent(e);
    e.recycle();
  }

  void tap(String s) {
    event(0, s);
    event(1, s);
  }

  @Test
  public void slideTajikSpeaksBeforeReleaseThenCommitsOnlyOnce() {
    keyboard("tg");
    event(0, "ғ");
    assertEquals("ғ", speech.getLastSpokenText());
    assertEquals(12, vib.getMilliseconds());
    event(2, "ё");
    event(2, "ё");
    event(2, "ӯ");
    assertEquals("", field.toString());
    assertEquals("ӯ", speech.getLastSpokenText());
    event(1, "ӯ");
    assertEquals("ӯ", field.toString());
    assertEquals(Arrays.asList("ғ", "ё", "ӯ"), speech.getSpokenTextList());
  }

  @Test
  public void cancelOutsideHideSecondPointerAndServiceCrossingsNeverCommit() {
    keyboard("ru");
    event(0, "а");
    event(1, null);
    event(0, "в");
    event(3, "в");
    event(0, "з");
    event(2, "Новая строка");
    event(1, "Новая строка");
    event(0, "н");
    event(MotionEvent.ACTION_POINTER_DOWN, "н");
    event(1, "н");
    event(0, "х");
    ime.onWindowHidden();
    event(1, "х");
    assertEquals("", field.toString());
  }

  @Test
  public void readerTakesOverAndCancelsPendingGesture() {
    keyboard("ru");
    event(0, "о");
    Shadows.shadowOf(reader).setEnabled(true);
    Shadows.shadowOf(reader).setTouchExplorationEnabled(true);
    idle();
    event(1, "о");
    assertEquals("", field.toString());
    assertFalse(ime.canExplore());
    key("у").performClick();
    assertEquals("у", field.toString());
    assertEquals(1, speech.getSpokenTextList().size());
  }

  @Test
  public void englishUppercaseAndWordOnSpace() {
    keyboard("en");
    tap("Заглавные");
    tap("H");
    tap("i");
    tap("Пробел");
    assertEquals("Hi ", field.toString());
    assertEquals("Hi", speech.getLastSpokenText());
    assertArrayEquals(new long[] {0, 12, 32, 12}, vib.getPattern());
  }

  @Test
  public void deletionIsAnnouncedOnSuccessOnly() {
    keyboard("ru");
    field.append("И,");
    key("Удалить").performClick();
    assertEquals("Удалено. Запятая", speech.getLastSpokenText());
    key("Удалить").performClick();
    assertEquals("Удалено. И", speech.getLastSpokenText());
    field.append("😀");
    key("Удалить").performClick();
    assertEquals("", field.toString());
    assertEquals("Удалено. Улыбка", speech.getLastSpokenText());
    field.append("А");
    reject = true;
    speech.clearLastSpokenText();
    key("Удалить").performClick();
    assertNull(speech.getLastSpokenText());
    reject = false;
    selection = "PRIVATE_FIXTURE";
    key("Удалить").performClick();
    assertEquals("Выделение удалено", speech.getLastSpokenText());
  }

  @Test
  public void noSpeechFromSensitiveFieldsOrWhenRecording() {
    keyboard("ru");
    EditorInfo e = new EditorInfo();
    e.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    ReflectionHelpers.setField(ime, "mInputEditorInfo", e);
    tap("а");
    tap("Пробел");
    assertEquals(0, reads);
    tap("Удалить");
    assertEquals("а", field.toString());
    assertNull(speech.getLastSpokenText());
    AminIme.voiceRunning = true;
    assertFalse(ime.canExplore());
    key("в").performClick();
    assertEquals("а", field.toString());
    assertNull(speech.getLastSpokenText());
  }

  @Test
  public void optionalSpeechDisabledDoesNotReadSurroundingWord() {
    keyboard("ru");
    prefs
        .edit()
        .putBoolean("slide_input", false)
        .putBoolean("read_word", false)
        .putBoolean("read_delete", false)
        .apply();
    assertFalse(ime.canExplore());
    key("а").performClick();
    speech.clearLastSpokenText();
    key("Пробел").performClick();
    assertEquals(0, reads);
    key("Удалить").performClick();
    assertNull(speech.getLastSpokenText());
  }

  @Test
  public void modelIntegrityAndUnpacking() throws Exception {
    Path source = Paths.get("build/models070");
    Assume.assumeTrue(Files.isRegularFile(source.resolve("tg.tzf.gz")));
    Context c = RuntimeEnvironment.getApplication();
    ModelStore.cancel = false;
    for (int id = 0; id < VoiceCatalog.FILES.length; id++) {
      File destination = ModelStore.file(c, id);
      destination.delete();
      String f = VoiceCatalog.FILES[id];
      Path part = destination.toPath().getParent().resolve(f + ".part");
      Files.copy(source.resolve(f), part, StandardCopyOption.REPLACE_EXISTING);
      ModelStore.fetch(c, id);
      assertEquals(
          -1L,
          Files.mismatch(source.resolve(f.substring(0, f.length() - 3)), destination.toPath()));
      destination.delete();
    }
  }

  @Test
  public void wordBoundariesAndPrivacy() {
    assertEquals("тоҷикӣ", SpokenKeys.word("Забони тоҷикӣ!"));
    assertEquals("из-за", SpokenKeys.word("из-за"));
    assertEquals("don't", SpokenKeys.word("don't"));
    assertNull(SpokenKeys.word(" "));
    assertNull(SpokenKeys.word("42"));
    assertNull(SpokenKeys.word("name@server.org"));
    assertNull(SpokenKeys.word("два  "));
  }

  @Test
  public void settingsBundleAndIndividualSwitches() throws Exception {
    prefs.edit().clear().putString("ui", "ru").putBoolean("setup_complete", true).apply();
    ActivityController<SettingsActivity> activity =
        open(new Intent().putExtra("settings_tab", "speech"), null);
    SettingsActivity a = activity.get();
    text(a, "Включить весь набор").performClick();
    layout(a);
    snapshot(a, "access");
    for (String k :
        new String[] {
          "slide_input", "read_delete", "read_word", "vibration", "key_patterns", "key_speech"
        }) assertTrue(k, prefs.getBoolean(k, false));
    text(a, "Читать слово после пробела").performClick();
    assertFalse(prefs.getBoolean("read_word", true));
    assertTrue(prefs.getBoolean("read_delete", false));
    activity.pause().stop().destroy();
  }

  @Test
  public void slideBetweenPagesAndEditText() {
    ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
    ShadowChoreographer.setPaused(true);
    keyboard("ru");
    tap("?123");
    measure();
    tap("7");
    tap("!?#");measure();
    tap("#+=");
    measure();
    tap("€");
    tap("АБВ");
    measure();
    assertTrue(key("Новая строка").performLongClick());
    measure();
    tap("❤️");
    assertEquals("7€❤️", field.toString());
    tap("Удалить");
    assertEquals("7€", field.toString());
    tap("АБВ");
    measure();
    tap("Буфер обмена");
    measure();
    ((ClipboardManager) ime.getSystemService(Context.CLIPBOARD_SERVICE))
        .setPrimaryClip(ClipData.newPlainText("test", "тест"));
    tap("Вставить");
    tap("Выделить всё");
    tap("Копировать");
    tap("Вырезать");
    tap("←");
    tap("→");
    assertEquals(
        Arrays.asList(android.R.id.selectAll, android.R.id.copy, android.R.id.cut, 21, 21, 22, 22),
        commands);
    assertEquals("7€тест", field.toString());
    tap("Закрыть панель");
    measure();
    tap("Сменить язык");
    measure();
    tap("a");
    assertEquals("7€тестa", field.toString());
  }

  @Test
  @Config(sdk = 35)
  public void newerAndroidRejectsAccidentalDeletionAndStoppedGesture() {
    keyboard("tg");
    field.append("Салом");
    event(0, "қ");
    event(2, "Удалить");
    event(1, "Удалить");
    assertEquals("Салом", field.toString());
    event(0, "ғ");
    ime.onFinishInputView(false);
    event(1, "ғ");
    assertEquals("Салом", field.toString());
  }

  private void frames() {
    ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
    ShadowChoreographer.setPaused(true);
  }

  @Test public void speechAfterSwitch() {
    frames();
    for(String lang:new String[]{"tg","ru","en","fa"}){
      Locale locale=Locale.forLanguageTag(SelfSpeechRules.locale(lang));
      ShadowTextToSpeech.addLanguageAvailability(locale);
      ShadowTextToSpeech.addVoice(new android.speech.tts.Voice("local-"+lang,locale,300,100,false,new HashSet<String>()));
    }
    keyboard("tg");
    for(String label:new String[]{"Русский","English","فارسی","Тоҷикӣ"}) {
      tap("Сменить язык");measure();
      assertEquals(label,speech.getLastSpokenText());
    }
  }

  @Test public void onlyRussianVoiceConfirmsMissingEnglishAndTajikLayouts() {
    frames();keyboard("ru");tap("Сменить язык");measure();
    assertEquals("Английский",speech.getLastSpokenText());
    tap("Заглавные");assertEquals("Заглавные буквы включены",speech.getLastSpokenText());
    tap("Сменить язык");measure();assertEquals("Персидский",speech.getLastSpokenText());
    tap("Сменить язык");measure();assertEquals("Таджикский",speech.getLastSpokenText());
    int n=speech.getSpokenTextList().size();tap("ғ");
    assertEquals(n,speech.getSpokenTextList().size());
  }

  @Test public void shiftConfirmsState() {
    frames();keyboard("ru");tap("Заглавные");
    assertEquals("Заглавные буквы включены",speech.getLastSpokenText());
    tap("Заглавные");
    assertEquals("Заглавные буквы зафиксированы",speech.getLastSpokenText());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(610));
    tap("Заглавные");
    assertEquals("Заглавные буквы выключены",speech.getLastSpokenText());
  }

  @Test public void independentWordAndDelete() {
    frames();prefs.edit().putBoolean("key_speech",false).putBoolean("slide_input",false).apply();
    keyboard("ru");field.append("утр");key("о").performClick();
    assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance());
    key("Пробел").performClick();
    speech=Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance());
    speech.getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    key("Удалить").performClick();
    assertEquals(Arrays.asList("утро","Удалено. Пробел"),speech.getSpokenTextList());
    prefs.edit().putBoolean("read_word",false).apply();
    key("Пробел").performClick();assertEquals(2,speech.getSpokenTextList().size());
  }

  @Test public void passwordRestartCancels() {
    frames();keyboard("ru");
    EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
    int before=ReflectionHelpers.getField(ime,"generation");
    ReflectionHelpers.setField(ime,"mInputEditorInfo",e);AminIme.voiceRunning=true;
    ime.onStartInput(e,true);
    assertTrue(ReflectionHelpers.<Boolean>getField(ime,"cancelRequested"));
    assertTrue(ReflectionHelpers.<Boolean>getField(ime,"stopRequested"));
    assertTrue(before!=ReflectionHelpers.<Integer>getField(ime,"generation"));
    AminIme.voiceRunning=false;
    tap("и");tap("Пробел");assertNull(speech.getLastSpokenText());
  }

  @Test public void modelCorruptionAndPausedQueue() throws Exception {
    frames();
    Path source=Paths.get("build/models070");Assume.assumeTrue(Files.isRegularFile(source.resolve("tg.tzf")));
    Context c=RuntimeEnvironment.getApplication();
    for(int id:new int[]{0,2}){
      File f=ModelStore.file(c,id);
      Files.write(f.toPath(),new byte[1025]);assertFalse(ModelStore.ready(c,0));
      assertTrue(ModelStore.remainingBytes(c,new int[]{0})>0);
      String name=VoiceCatalog.FILES[id];Files.copy(source.resolve(name.substring(0,name.length()-3)),f.toPath(),StandardCopyOption.REPLACE_EXISTING);
      assertTrue(ModelStore.verifyFile(f,id));
    }
    assertTrue(ModelStore.ready(c,0));
    prefs.edit().putString("model_queue","1,3").putBoolean("model_queue_paused",true).apply();
    ModelStore.downloadMany(c,new int[]{0});
    assertArrayEquals(new int[]{1,3}, ModelStore.pending(c));assertFalse(ModelStore.busy);
    File f=ModelStore.file(c,0);
    try(RandomAccessFile r=new RandomAccessFile(f,"rw")){int first=r.read();r.seek(0);r.write(first^1);}
    assertFalse(ModelStore.verifyFile(f,0));assertTrue(ModelStore.damaged(c,0));assertFalse(ModelStore.ready(c,0));
    Files.copy(source.resolve("tg.tzf.gz"),new File(ModelStore.dir(c),"tg.tzf.gz.part").toPath(),StandardCopyOption.REPLACE_EXISTING);
    ModelStore.downloadMany(c,new int[]{0});
    ModelStore.EXEC.submit(()->{}).get(12,java.util.concurrent.TimeUnit.SECONDS);
    assertArrayEquals(new int[]{1,3},ModelStore.pending(c));assertTrue(ModelStore.ready(c,0));
    assertTrue(prefs.getBoolean("model_queue_paused",false));
  }

  @Test public void diagnosticsTimeoutAndCancel()throws Exception{
    ActivityController<SettingsActivity> activity=open(new Intent().putExtra("settings_tab","diagnostics"),null);
    SettingsActivity a=activity.get();text(a,"Проверить работу").performClick();
    TextView status=ReflectionHelpers.getField(a,"diagnosticStatus");
    for(int i=0;i<24;i++) Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));
    assertTrue(status.getText().toString()+" // "+SpeechStatus.text(a),status.getText().toString().contains("Голос не отвечает"));
    assertTrue(status.getText().toString().contains("Готовых моделей"));
    text(a,"Сохранить отчёт").performClick();
    for(int i=0;i<200 && (Boolean)ReflectionHelpers.getField(a,"reportBusy");i++){Thread.sleep(25);Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50));}
    assertFalse((Boolean)ReflectionHelpers.getField(a,"reportBusy"));
    a.onActivityResult(701,android.app.Activity.RESULT_CANCELED,null);activity.pause().resume();idle();
    TextView report=ReflectionHelpers.getField(a,"reportStatus");assertEquals("Сохранение отменено",report.getText().toString());
    activity.pause().stop().destroy();
  }

  @Test public void missingModelFeedback() {
    keyboard("ru");tap("Начать голосовой ввод");idle();
    Intent settings=Shadows.shadowOf((android.app.Application)RuntimeEnvironment.getApplication()).getNextStartedActivity();
    assertEquals("models",settings.getStringExtra("settings_tab"));ime.onWindowHidden();
    ActivityController<SettingsActivity> a=open(settings,null);
    ShadowTextToSpeech notice=Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance());
    assertNotNull(ReflectionHelpers.getField(a.get(),"previewSpeech"));
    notice.getOnInitListener().onInit(TextToSpeech.SUCCESS);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
    assertEquals(SpeechStatus.text(a.get()),"Для диктовки скачайте модель. Русский",notice.getLastSpokenText());
    a.pause().stop().destroy();
  }

  @Test public void dictationErrorSpoken() {
    frames();keyboard("ru");
    ReflectionHelpers.callInstanceMethod(ime,"message",ReflectionHelpers.ClassParameter.from(String.class,"Речь не распознана"));
    assertEquals("Речь не распознана",speech.getLastSpokenText());
    ReflectionHelpers.callInstanceMethod(ime,"message",ReflectionHelpers.ClassParameter.from(String.class,"Ошибка голосового ввода. технические данные"));
    assertEquals("Ошибка голосового ввода. Проверьте микрофон и модель в настройках.",speech.getLastSpokenText());
  }

  private void waitMs(long ms) {
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
  }

  private void gesture(float dx,float dy,int action) {
    View key=key("Пробел");Rect r=new Rect();
    key.getDrawingRect(r);board.offsetDescendantRectToMyCoords(key,r);
    MotionEvent e=MotionEvent.obtain(0,SystemClock.uptimeMillis(),action,
        r.centerX()+dx,r.centerY()-board.getScrollY()+dy,0);
    board.dispatchTouchEvent(e);e.recycle();
  }

  @Test public void cursorSwipeTajikGraphemesAndReversal() {
    frames();keyboard("tg");field.append("ғ😀ӯ");caret=4;
    event(0,"Пробел");gesture(-19,0,2);
    assertEquals(3,caret);assertEquals("ӯ",speech.getLastSpokenText());
    gesture(-37,0,2);assertEquals(1,caret);assertEquals("Табассум",speech.getLastSpokenText());
    gesture(-55,0,2);assertEquals(0,caret);assertEquals("ғ",speech.getLastSpokenText());
    gesture(-35,0,2);assertEquals(1,caret);
    gesture(-35,0,1);assertEquals("ғ😀ӯ",field.toString());
    assertEquals(12,vib.getMilliseconds());
  }

  @Test public void ordinaryInputCursorAndDoubleSpace() {
    frames();prefs.edit().putBoolean("slide_input",false).apply();
    keyboard("ru");field.append("тест");caret=4;
    event(0,"Пробел");gesture(-40,0,1);
    assertEquals(2,caret);assertEquals("с",speech.getLastSpokenText());
    event(0,"Пробел");gesture(37,0,1);assertEquals(4,caret);
    tap("Пробел");waitMs(110);tap("Пробел");
    assertEquals("тест. ",field.toString());assertEquals("Точка",speech.getLastSpokenText());
  }

  @Test public void cursorDoesNotReadPasswordsOrOperateWithReader() {
    frames();keyboard("ru");field.append("а");caret=1;
    EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
    ReflectionHelpers.setField(ime,"mInputEditorInfo",e);
    event(0,"Пробел");gesture(-19,0,1);
    assertEquals(Arrays.asList(21,21),commands);assertEquals(0,extractions);
    tap("Пробел");tap("Пробел");assertEquals("а  ",field.toString());
    assertNull(speech.getLastSpokenText());assertEquals(0,reads);
    Shadows.shadowOf(reader).setEnabled(true);Shadows.shadowOf(reader).setTouchExplorationEnabled(true);
    assertFalse(ime.cursorGestureEnabled());assertNull(ime.enterShortcut());
  }

  @Test public void swipeCancelAndDisable() {
    frames();keyboard("ru");field.append("мир");caret=3;
    event(0,"Пробел");gesture(0,-37,2);gesture(-38,0,1);
    assertEquals(3,caret);assertEquals("мир",field.toString());
    event(0,"Пробел");event(3,"Пробел");gesture(-38,0,1);
    assertEquals(3,caret);
    prefs.edit().putBoolean("space_cursor",false).apply();
    assertFalse(ime.cursorGestureEnabled());
    tap("Пробел");assertEquals("мир ",field.toString());
  }

  @Test public void holdEnterViaSlidingInputNeverSends() {
    frames();keyboard("tg");
    EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT;e.imeOptions=EditorInfo.IME_ACTION_SEND;
    ReflectionHelpers.setField(ime,"mInputEditorInfo",e);
    ime.onStartInputView(e,false);measure();
    event(0,"Отправить");waitMs(ViewConfiguration.getLongPressTimeout()+50);
    measure();assertNotNull(key("😀"));event(1,"Отправить");
    assertEquals(0,editorActions);assertEquals("",field.toString());
    tap("😀");assertEquals("😀",field.toString());
    tap("Отправить");assertEquals(1,editorActions);
  }

  @Test public void holdEnterNormalAndCancel() {
    frames();prefs.edit().putBoolean("slide_input",false).apply();
    keyboard("ru");event(0,"Новая строка");event(3,"Новая строка");
    waitMs(ViewConfiguration.getLongPressTimeout()+50);
    assertEquals(0,(int)ReflectionHelpers.getField(ime,"page"));
    tap("Новая строка");assertEquals("\n",field.toString());
    event(0,"Новая строка");waitMs(ViewConfiguration.getLongPressTimeout()+50);
    measure();event(1,"Новая строка");assertNotNull(key("😀"));
    assertEquals("\n",field.toString());
  }

  @Test public void quickDoublePeriodAndTimeout() {
    frames();keyboard("tg");field.append("Салом");tap("Пробел");waitMs(190);tap("Пробел");
    assertEquals("Салом. ",field.toString());assertEquals("Нуқта",speech.getLastSpokenText());
    tap("ғ");tap("Пробел");waitMs(510);tap("Пробел");assertEquals("Салом. ғ  ",field.toString());
    prefs.edit().putBoolean("double_space_dot",false).apply();
    tap("Пробел");tap("Пробел");assertEquals("Салом. ғ    ",field.toString());
  }

  @Test public void interruptedDoubleSpaceAndFieldChange() {
    frames();keyboard("ru");field.append("дом");
    tap("Пробел");ime.onStartInput(new EditorInfo(),true);tap("Пробел");
    assertEquals("дом  ",field.toString());
    tap("и");tap("Пробел");event(0,"Пробел");gesture(-19,0,1);tap("Пробел");
    assertEquals("дом  и  ",field.toString());
    assertEquals(Arrays.asList(21,21),commands);
  }

  @Test public void shortcutSettingsPersist() {
    ActivityController<SettingsActivity> activity=open(new Intent().putExtra("settings_tab","keyboard"),null);
    SettingsActivity a=activity.get();
    text(a,"Эмодзи при удержании ввода").performClick();
    text(a,"Точка и пробел двойным нажатием пробела").performClick();
    assertFalse(prefs.getBoolean("hold_enter_emoji",true));assertFalse(prefs.getBoolean("double_space_dot",true));
    a.findViewById(2004).performClick();
    text(a,"Двигать курсор по пробелу").performClick();
    text(a,"Читать символы при движении курсора").performClick();
    assertFalse(prefs.getBoolean("space_cursor",true));assertFalse(prefs.getBoolean("cursor_echo",true));
    activity.pause().stop().destroy();
  }

  private boolean onBoard(String desc) {
    for(View v:all(board))
      if(v.getContentDescription()!=null && v.getContentDescription().toString().startsWith(desc)) return true;
    return false;
  }

  @Test public void toolbarAllCombinationsAndEmoji() throws Exception {
    frames();keyboard("tg");int normal=key("Начать голосовой ввод").getWidth();
    for(int bits: new int[]{0,1,2,3}){
      boolean settings=(bits&1)!=0,clipboard=(bits&2)!=0;
      prefs.edit().putBoolean("toolbar_settings",settings).putBoolean("toolbar_clipboard",clipboard).apply();
      ime.onStartInputView(new EditorInfo(),false);measure();
      assertNewPositions();assertEquals(settings,onBoard("Настройки"));assertEquals(clipboard,onBoard("Буфер обмена"));
      if(bits!=3) assertTrue(key("Начать голосовой ввод").getWidth()>normal);
      if(bits==0) DesignTest.draw(board,393,board.getHeight(),"ime-compact-bar");
      assertTrue(key("Новая строка").performLongClick());measure();
      assertNewPositions();assertEquals(settings,onBoard("Настройки"));assertEquals(clipboard,onBoard("Буфер обмена"));
      assertFalse(onBoard("Эмодзи"));assertNotNull(key("😀"));
      tap("АБВ");measure();
    }
    tap("Буфер обмена");measure();assertTrue(onBoard("Курсор влево"));
  }

  @Test public void toolbarPreferencesSurviveRelaunch() {
    Intent intent=new Intent().putExtra("settings_tab","keyboard");
    String first="Показывать кнопку «Настройки»", second="Показывать кнопку «Буфер обмена»";
    ActivityController<SettingsActivity> a=open(intent,null);
    assertTrue(((Switch)text(a.get(),first)).isChecked());assertTrue(((Switch)text(a.get(),second)).isChecked());
    text(a.get(),first).performClick();text(a.get(),second).performClick();a.pause().stop().destroy();
    ActivityController<SettingsActivity> b=open(intent,null);
    assertFalse(((Switch)text(b.get(),first)).isChecked());assertFalse(((Switch)text(b.get(),second)).isChecked());
    text(b.get(),first).performClick();
    assertTrue(prefs.getBoolean("toolbar_settings",false));assertFalse(prefs.getBoolean("toolbar_clipboard",true));
    b.pause().stop().destroy();
  }

  private void assertNewPositions() {
    LinearLayout layout=(LinearLayout)board.getChildAt(0);
    LinearLayout bar=(LinearLayout)layout.getChildAt(0);
    LinearLayout bottom=(LinearLayout)layout.getChildAt(layout.getChildCount()-1);
    assertSame(key("Начать голосовой ввод"),bar.getChildAt(bar.getChildCount()-1));
    assertTrue(Arrays.asList("?123","#+=").contains(((Button)bottom.getChildAt(0)).getText().toString()));
    boolean faLetters="fa".equals(prefs.getString("layout","")) && onBoard("Полупробел");
    assertEquals(faLetters?"،":",", ((Button)bottom.getChildAt(1)).getText().toString());
    assertSame(key("Сменить язык"),bottom.getChildAt(2));
    assertSame(key("Пробел"),bottom.getChildAt(3));
    assertEquals(".", ((Button)bottom.getChildAt(4)).getText().toString());
    assertTrue(bottom.getChildAt(3).getWidth() > 3 * bottom.getChildAt(1).getWidth());
    assertFalse(onBoard("Эмодзи"));
    assertTrue(bar.getChildCount()<=5);
    assertTrue(bottom.getChildAt(1).getWidth()>0);
  }

  @Test public void toolbarAndLanguagePositionsOnAllPages() throws Exception {
    frames();keyboard("tg");
    for(String lang:new String[]{"tg","ru","en","fa"}) {
      assertEquals(lang,prefs.getString("layout",""));
      assertNewPositions();
      DesignTest.draw(board,393,board.getHeight(),"layout-"+lang);
      tap("?123");measure();assertNotNull(key("!?#"));
      tap("!?#");measure();assertNewPositions();
      tap("#+=");measure();assertNewPositions();
      assertTrue(key("Новая строка").performLongClick());measure();assertNewPositions();
      tap("Сменить язык");measure();
    }
    assertEquals("tg",prefs.getString("layout",""));
  }

  @Test public void topMicrophoneCanStopDictation() {
    frames();keyboard("ru");View mic=key("Начать голосовой ввод");
    AminIme.voiceRunning=true;
    ReflectionHelpers.callInstanceMethod(ime,"panel",ReflectionHelpers.ClassParameter.from(String.class,"Тест"));
    measure();
    assertSame(mic,key("Остановить голосовой ввод"));assertTrue(mic.isEnabled());
    assertFalse(key("Сменить язык").isEnabled());assertFalse(key("Пробел").isEnabled());
    assertTrue(mic.performClick());
    assertTrue(ReflectionHelpers.<Boolean>getField(ime,"stopRequested"));
    assertFalse(mic.isEnabled());
    assertEquals("",field.toString());
    AminIme.voiceRunning=false;
  }

  private void stroke(int a,float x,float y) {
    long now=SystemClock.uptimeMillis();
    MotionEvent e=MotionEvent.obtain(now,now,a,x,y,0);
    board.dispatchTouchEvent(e);e.recycle();
  }

  private void swipe(int dir) {
    float x=board.getWidth()/2f,y=(board.getHeight()-board.getPaddingBottom())/2f;
    float tx=dir==2?board.getWidth()-1:dir==3?-8:x;
    float ty=dir==0?-12:dir==1?board.getHeight()-board.getPaddingBottom()-1:y;
    stroke(0,x,y);stroke(2,(tx+x)/2,(ty+y)/2);stroke(2,tx,ty);stroke(1,tx,ty);
    measure();
  }

  @Test public void edgeChangeAndClipboard() {
    frames();
    for(String lang:new String[]{"tg","ru"}){
      Locale locale=Locale.forLanguageTag(SelfSpeechRules.locale(lang));
      ShadowTextToSpeech.addLanguageAvailability(locale);
      ShadowTextToSpeech.addVoice(new android.speech.tts.Voice("local-"+lang,locale,300,100,false,new HashSet<String>()));
    }
    keyboard("tg");swipe(2);
    assertEquals("ru",prefs.getString("layout",""));
    assertArrayEquals(new long[]{0,22,32,12},vib.getPattern());
    assertEquals("",field.toString());
    swipe(1);assertTrue(onBoard("Курсор влево"));
    assertEquals("Буфер обмена",speech.getLastSpokenText());
    swipe(1);assertFalse(onBoard("Курсор влево"));
    assertEquals("",field.toString());
  }

  @Test public void edgeNormalTypingAndRemap() {
    frames();prefs.edit().putBoolean("slide_input",false).putString("edge_down","language").apply();
    keyboard("ru");swipe(1);assertEquals("en",prefs.getString("layout",""));
    assertEquals("",field.toString());
    prefs.edit().putString("edge_up","none").apply();swipe(0);
    assertNull(Shadows.shadowOf((android.app.Application)RuntimeEnvironment.getApplication()).getNextStartedActivity());
    prefs.edit().putBoolean("edge_gestures",false).apply();
    swipe(2);assertEquals("en",prefs.getString("layout",""));
  }

  @Test public void upStartsVoiceSetupWhenNoModel() {
    frames();keyboard("ru");swipe(0);
    Intent intent=Shadows.shadowOf((android.app.Application)RuntimeEnvironment.getApplication()).getNextStartedActivity();
    assertNotNull(intent);assertEquals("models",intent.getStringExtra("settings_tab"));
    assertEquals("",field.toString());
  }

  @Test public void upStopsActiveRecording() {
    frames();keyboard("tg");AminIme.voiceRunning=true;
    ReflectionHelpers.callInstanceMethod(ime,"panel",ReflectionHelpers.ClassParameter.from(String.class,"Тест"));
    measure();
    swipe(2);assertEquals("tg",prefs.getString("layout",""));
    assertFalse(ReflectionHelpers.<Boolean>getField(ime,"stopRequested"));
    swipe(0);assertTrue(ReflectionHelpers.<Boolean>getField(ime,"stopRequested"));
    assertEquals("",field.toString());AminIme.voiceRunning=false;
  }

  @Test public void leftReadsOnlyOnDemandAndSupportsLongFields() {
    frames();keyboard("ru");field.append("Утро, день и вечер");
    caret=6;swipe(3);
    assertEquals(1,extractions);assertEquals(field.toString(),speech.getLastSpokenText());
    assertEquals(6,caret);
    ime.stopFieldReading();
    field.setLength(0);
    for(int i=0;i<280;i++)field.append("Длинная строка. ");
    swipe(3);
    StringBuilder joined=new StringBuilder();
    for(String line:speech.getSpokenTextList()) if (line.length()>100) joined.append(line);
    assertEquals(field.toString().trim(),joined.toString());
    assertEquals(2,extractions);
  }

  @Test public void passwordsAndReaderBlockGestures() {
    frames();keyboard("ru");field.append("секрет");caret=4;
    EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    ReflectionHelpers.setField(ime,"mInputEditorInfo",e);ime.onStartInput(e,true);
    swipe(3);swipe(2);assertEquals(0,extractions);assertEquals("ru",prefs.getString("layout",""));
    e.inputType=InputType.TYPE_CLASS_TEXT;
    Shadows.shadowOf(reader).setEnabled(true);Shadows.shadowOf(reader).setTouchExplorationEnabled(true);
    prefs.edit().putString("key_speech_mode","force").apply();
    assertFalse(ime.edgeStart(125));swipe(3);swipe(2);
    assertEquals(0,extractions);assertEquals("ru",prefs.getString("layout",""));
  }

  @Test public void edgeCancelTimeoutAndDiagonal() {
    frames();keyboard("tg");
    stroke(0,190,150);stroke(2,391,155);stroke(2,222,145);stroke(1,222,145);
    assertEquals("",field.toString());
    stroke(0,190,150);stroke(2,391,155);stroke(3,391,155);
    stroke(0,190,150);stroke(2,300,155);waitMs(800);stroke(2,405,155);stroke(1,405,155);
    stroke(0,190,150);stroke(2,405,-20);stroke(1,405,-20);
    assertEquals("tg",prefs.getString("layout",""));assertEquals("",field.toString());
    assertNull(Shadows.shadowOf((android.app.Application)RuntimeEnvironment.getApplication()).getNextStartedActivity());
  }

  @Test public void edgeSpeedAndReassignmentUI() {
    ActivityController<SettingsActivity> activity=open(new Intent().putExtra("settings_tab","speech"),null);
    SettingsActivity a=activity.get();
    choice(a,"Вправо:").performClick();
    android.app.AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
    dialog.getListView().performItemClick(null,1,1);idle();
    assertEquals("clipboard",prefs.getString("edge_right",""));
    choice(a,"Чувствительность жестов:").performClick();
    dialog=ShadowAlertDialog.getLatestAlertDialog();
    dialog.getListView().performItemClick(null,2,2);idle();
    assertEquals("high",prefs.getString("edge_sensitivity",""));
    text(a,"Включить жесты у края").performClick();
    assertFalse(prefs.getBoolean("edge_gestures",true));
    activity.pause().stop().destroy();
  }

  @Test public void edgeOnlyTajikVoiceTranslatesCommands() {
    frames();keyboard("tg");swipe(2);
    assertEquals("ru",prefs.getString("layout",""));
    assertEquals("Русӣ",speech.getLastSpokenText());
    swipe(1);assertTrue(onBoard("Курсор влево"));
    assertEquals("Буфери мубодила",speech.getLastSpokenText());
    assertEquals("",field.toString());
  }

  @Test public void readGestureWithLetterSpeechOffCanBeInterrupted() {
    frames();prefs.edit().putBoolean("key_speech",false).putBoolean("slide_input",false).apply();
    keyboard("ru");field.append("Готовый текст");caret=4;
    swipe(3);assertEquals(1,extractions);assertTrue(ime.stopFieldReading());
    assertFalse(ime.stopFieldReading());
    swipe(3);assertEquals(2,extractions);
    swipe(3);assertEquals(2,extractions);
    speech=Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance());
    speech.getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    assertEquals("Чтение остановлено",speech.getLastSpokenText());
    assertEquals("Готовый текст",field.toString());
  }

  @Test public void edgesCannotBeTriggeredAfterEditorSwitchOrTwoTouches() {
    frames();keyboard("tg");
    stroke(0,200,125);stroke(2,390,125);ime.onStartInput(new EditorInfo(),false);stroke(1,390,125);
    stroke(0,200,125);stroke(2,390,125);stroke(MotionEvent.ACTION_POINTER_DOWN,390,125);stroke(1,390,125);
    assertEquals("tg",prefs.getString("layout",""));
    assertEquals("",field.toString());
  }

  @Test public void digitRowToggleAndShift() throws Exception {
    frames();keyboard("tg");
    int h=board.getHeight();
    assertEquals("Тоҷикӣ",((Button)key("Пробел")).getText().toString());
    tap("Заглавные буквы");
    tap("1"); tap("0"); tap("Ғ");assertEquals("10Ғ",field.toString());
    prefs.edit().putBoolean("number_row",false).apply();
    ime.onStartInputView(new EditorInfo(),false);measure();
    assertFalse(onBoard("1"));assertTrue(board.getHeight()<h);
    DesignTest.draw(board,393,board.getHeight(),"no-digit-row");
    tap("?123");measure();tap("2");assertEquals("10Ғ2", field.toString());
  }

  @Test public void largePadTouchAndReturn() throws Exception {
    frames();keyboard("ru");tap("?123");measure();
    DesignTest.draw(board,393,board.getHeight(),"number-pad");
    assertTrue(key("5").getHeight()>=60);assertTrue(key("9").getWidth()>key("%").getWidth());
    for (String x:new String[]{"1","2","3","+","4","5","6","-","7","8","9","*","0","/","%",",","=",".","Пробел"}) tap(x);
    assertEquals("123+456-789*0/%,=. ",field.toString());
    tap("Удалить");tap("АБВ");measure();
    assertEquals("123+456-789*0/%,=.",field.toString());
    assertNotNull(key("ё"));assertNotNull(key("ъ"));
  }

  @Test public void securePinPadAutoOpensAndStaysQuiet() {
    frames();keyboard("en");
    EditorInfo info=new EditorInfo();
    info.inputType=android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    ReflectionHelpers.setField(ime,"mInputEditorInfo",info);
    ime.onStartInput(info,false);ime.onStartInputView(info,false);measure();
    assertNotNull(key("!?#"));tap("7");key("8").performClick();
    assertEquals("78",field.toString());assertNull(speech.getLastSpokenText());
    assertEquals(0,reads);
  }

  @Test public void digitSpeechTapAndSlide() {
    frames();keyboard("ru");key("4").performClick();idle();
    assertEquals("4",speech.getLastSpokenText());tap("6");idle();
    assertEquals(Arrays.asList("4","6"),speech.getSpokenTextList());
    assertEquals("46",field.toString());
  }

  @Test public void rowSwitchSurvivesReopen() {
    Intent i=new Intent().putExtra("settings_tab","keyboard");
    ActivityController<SettingsActivity> a=open(i,null);
    String label="Показывать ряд цифр";
    Switch toggle=(Switch)text(a.get(),label);
    assertTrue(toggle.isChecked());toggle.performClick();a.pause().stop().destroy();
    ActivityController<SettingsActivity> b=open(i,null);
    assertFalse(((Switch)text(b.get(),label)).isChecked());b.pause().stop().destroy();
  }

  private void readerOn() {
    Shadows.shadowOf(reader).setEnabled(true);
    Shadows.shadowOf(reader).setTouchExplorationEnabled(true);
    idle();
  }

  private void readerClick(View v) {
    assertTrue(v.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null));
  }

  @Test @Config(sdk=35) public void entryRolesWithReader() {
    frames();keyboard("tg");readerOn();
    for (String token:new String[]{"ғ","ё","ӯ","қ","ҷ","ӣ","ҳ","9","Пробел",",","."})
      assertTrue(token,key(token).createAccessibilityNodeInfo().isTextEntryKey());
    for (String token:new String[]{"?123","Сменить язык","Настройки","Начать голосовой ввод","Удалить","Заглавные"})
      assertFalse(token,key(token).createAccessibilityNodeInfo().isTextEntryKey());
    readerClick(key("?123"));measure();
    assertTrue(key("5").createAccessibilityNodeInfo().isTextEntryKey());
    assertTrue(key("Пробел").createAccessibilityNodeInfo().isTextEntryKey());
    assertFalse(key("!?#").createAccessibilityNodeInfo().isTextEntryKey());
  }

  @Test @Config(sdk=35) public void noCommitOnHoverAndOnePerAction() throws Exception {
    frames();keyboard("ru");readerOn();KeyTiming.reset();
    View letter=key("а");
    for(int type:new int[] {MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_EXIT}) {
      MotionEvent e=MotionEvent.obtain(0,SystemClock.uptimeMillis(),type,5f,5f,0);
      e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
      letter.dispatchGenericMotionEvent(e);
      e.recycle();
    }
    assertEquals("",field.toString());
    waitMs(60);
    readerClick(letter);readerClick(letter);readerClick(key("7"));
    assertEquals("аа7",field.toString());
    assertEquals(1,finishes);
    assertNull(speech.getLastSpokenText());
    assertEquals(3,KeyTiming.snapshot().getJSONObject("accessibility_click_to_commit").getInt("samples"));
    assertEquals(1,KeyTiming.snapshot().getJSONObject("hover_exit_to_accessibility_click").getInt("samples"));
    assertFalse(KeyTiming.snapshot().toString().contains("аа"));
  }

  @Test public void api28ReaderAndComposition() {
    frames();keyboard("en");readerOn();
    for(int i=0;i<50;i++)readerClick(key("a"));
    assertEquals(50,field.length());assertEquals(1,finishes);
    ime.onUpdateSelection(49,49,50,50,45,50);readerClick(key("b"));
    assertEquals(2,finishes);
    ime.onStartInput(new EditorInfo(),false);readerClick(key("c"));
    assertEquals(3,finishes);assertEquals(52,field.length());
  }

  @Test public void oldKeyCannotWriteAfterPageSwitch() {
    frames();keyboard("ru");readerOn();View old=key("а");readerClick(key("?123"));measure();
    assertFalse(old.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null));
    readerClick(key("9"));assertEquals("9",field.toString());
  }

  @Test public void noTimingForPasswordOrRejectedCommit() throws Exception {
    frames();keyboard("tg");readerOn();KeyTiming.reset();
    reject=true;readerClick(key("ғ"));reject=false;
    EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
    ReflectionHelpers.setField(ime,"mInputEditorInfo",e);ime.onStartInput(e,false);
    readerClick(key("ӣ"));assertEquals("ӣ",field.toString());
    assertEquals(0,KeyTiming.snapshot().getJSONObject("click_to_commit").getInt("samples"));
    assertNull(speech.getLastSpokenText());
  }

  @Test public void timingSummaryAndReset() throws Exception {
    KeyTiming.reset();KeyTiming.record(2000000L,true,30000000L);
    KeyTiming.record(4000000L,false,-1);
    org.json.JSONObject stats=KeyTiming.snapshot();
    assertEquals(3,stats.getJSONObject("click_to_commit").getDouble("mean_ms"),0.001);
    assertEquals(4,stats.getJSONObject("click_to_commit").getDouble("max_ms"),0.001);
    assertEquals(30,stats.getJSONObject("hover_exit_to_accessibility_click").getDouble("mean_ms"),0.001);
    ActivityController<SettingsActivity> a=open(new Intent().putExtra("settings_tab","diagnostics"),null);
    text(a.get(),"Обновить замеры").performClick();
    text(a.get(),"Сбросить замеры").performClick();
    assertEquals(0,KeyTiming.snapshot().getJSONObject("click_to_commit").getInt("samples"));
    a.pause().stop().destroy();
  }

  private void readerPaused() {
    android.accessibilityservice.AccessibilityServiceInfo info=new android.accessibilityservice.AccessibilityServiceInfo();
    info.feedbackType=android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_SPOKEN;
    Shadows.shadowOf(reader).setEnabled(true);
    Shadows.shadowOf(reader).setEnabledAccessibilityServiceList(Collections.singletonList(info));
    Shadows.shadowOf(reader).setTouchExplorationEnabled(false);
    idle();
  }

  @Test @Config(sdk=35) public void pausedReaderDirectTapsDoNotWaitForMainQueue() throws Exception {
    frames();keyboard("tg");readerPaused();KeyTiming.reset();
    StringBuilder want=new StringBuilder();
    for(int i=0;i<100;i++){
      String ch=new String[]{"ғ","ё","ӯ","ӣ","ҷ","қ","ҳ","9","а","а"}[i%10];
      event(0,ch);assertEquals(want.toString(),field.toString());
      event(1,ch);want.append(ch);assertEquals(want.toString(),field.toString());
    }
    assertEquals(1,finishes);assertEquals(0,reads);
    assertEquals(100,KeyTiming.snapshot().getJSONObject("direct_up_to_commit").getInt("samples"));
    assertEquals(100,KeyTiming.snapshot().getJSONObject("up_event_to_panel").getInt("samples"));
    assertEquals(100,KeyTiming.snapshot().getJSONObject("panel_to_commit").getInt("samples"));
    assertEquals(0,KeyTiming.snapshot().getJSONObject("accessibility_click_to_commit").getInt("samples"));
    idle();assertEquals(want.toString(),field.toString());
    assertNull(speech.getLastSpokenText());
  }

  private void contacts(int action,int[] ids,String... keys) {
    MotionEvent.PointerProperties[] props=new MotionEvent.PointerProperties[ids.length];
    MotionEvent.PointerCoords[] xy=new MotionEvent.PointerCoords[ids.length];
    for(int i=0;i<ids.length;i++) {
      View v=key(keys[i]);Rect r=new Rect();
      v.getDrawingRect(r);board.offsetDescendantRectToMyCoords(v,r);
      props[i]=new MotionEvent.PointerProperties();props[i].id=ids[i];
      props[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
      xy[i]=new MotionEvent.PointerCoords();xy[i].x=r.centerX();xy[i].y=r.centerY();
    }
    MotionEvent e=MotionEvent.obtain(0,SystemClock.uptimeMillis(),action,ids.length,props,xy,
        0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
    board.dispatchTouchEvent(e);e.recycle();
  }

  @Test public void overlappingKeysCommitOnceOnTheirOwnRelease() {
    frames();keyboard("ru");readerPaused();
    contacts(0,new int[]{3},"я");
    contacts(MotionEvent.ACTION_POINTER_DOWN | (1<<8),new int[]{3,7},"я","б");
    assertEquals("",field.toString());
    // A layout pass between DOWN and UP refreshes hit boxes, not the physical keys.
    ime.layoutPanel(board.panelInput);
    contacts(MotionEvent.ACTION_MOVE,new int[]{3,7},"я","б");
    contacts(MotionEvent.ACTION_POINTER_UP,new int[]{3,7},"я","б");
    assertEquals("я",field.toString());
    contacts(1,new int[]{7},"б");
    assertEquals("яб",field.toString());
    contacts(0,new int[]{4},"л");
    contacts(MotionEvent.ACTION_POINTER_DOWN | (1<<8),new int[]{4,9},"л","о");
    contacts(MotionEvent.ACTION_CANCEL,new int[]{4,9},"л","о");
    assertEquals("яб",field.toString());
  }

  @Test public void readerCanTakeOverTouchWithoutDuplicateOrStaleInput() {
    frames();keyboard("ru");readerOn();
    event(0,"б");readerClick(key("б"));event(1,"б");
    assertEquals("б",field.toString());
    event(0,"ю");ime.onStartInput(new EditorInfo(),false);event(1,"ю");
    event(0,"а");event(2,"р");event(1,"р");
    event(0,"и");event(3,"и");
    assertEquals("б",field.toString());
    tap("б");assertEquals("бб",field.toString());
  }

  @Test public void pausedReaderGestureOptionDoesNotEnableSpeech() {
    frames();keyboard("tg");readerPaused();
    assertFalse(ime.canExplore());assertFalse(ime.edgeStart(125));
    prefs.edit().putBoolean("reader_direct_gestures",true).apply();
    assertTrue(ime.canExplore());assertTrue(ime.edgeStart(125));
    event(0,"ғ");event(2,"ё");event(1,"ё");assertEquals("ё",field.toString());
    assertNull(speech.getLastSpokenText());
    swipe(2);measure();assertEquals("ru",prefs.getString("layout",""));
    prefs.edit().putBoolean("reader_direct_gestures",false).apply();
    assertFalse(ime.canExplore());assertFalse(ime.edgeStart(125));
  }

  @Test public void restartReusesOnlyUnchangedKeyboard() {
    frames();keyboard("tg");
    EditorInfo e=new EditorInfo();View initial=key("ғ");
    ime.onStartInput(e,true);ime.onStartInputView(e,true);measure();
    assertSame(initial,key("ғ"));
    prefs.edit().putBoolean("number_row",false).apply();
    ime.onStartInputView(e,true);measure();
    assertNotSame(initial,key("ғ"));assertFalse(onBoard("1"));
  }

  @Test public void protectedInputExcludedFromTouchTiming() throws Exception {
    frames();keyboard("ru");readerPaused();KeyTiming.reset();
    EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    ReflectionHelpers.setField(ime,"mInputEditorInfo",e);ime.onStartInput(e,false);ime.onStartInputView(e,false);measure();
    tap("7");readerClick(key("1"));assertEquals("71",field.toString());
    for (String id:new String[]{"up_event_to_panel","direct_up_to_commit","panel_to_commit","accessibility_click_to_commit","click_to_commit"})
      assertEquals(0,KeyTiming.snapshot().getJSONObject(id).getInt("samples"));
    assertNull(speech.getLastSpokenText());
  }

  @Test public void restoredShortcutsAndSeparateButtons() {
    frames();keyboard("ru");tap("?123");measure();
    assertNotNull(key("Выбрать клавиатуру Android"));tap("Зафиксировать");measure();
    tap("Я");tap("Я");tap("Заглавные");tap("я");tap("Пробел");tap("Пробел");
    assertEquals("ЯЯя. ",field.toString());
    tap("?123");measure();tap("Эмодзи");measure();tap("😊");
    assertEquals("ЯЯя. 😊",field.toString());
    assertTrue(key("Новая строка").isLongClickable());
  }

  @Test public void pausedReaderPreferenceSaved() throws Exception {
    Intent intent=new Intent().putExtra("settings_tab","speech");
    ActivityController<SettingsActivity> a=open(intent,null);
    String label="Жесты Amin при паузе жестов Jieshuo";
    Switch control=(Switch)text(a.get(),label);
    assertFalse(control.isChecked());control.performClick();
    assertTrue(prefs.getBoolean("reader_direct_gestures",false));
    a.pause().stop().destroy();
    ActivityController<SettingsActivity> b=open(intent,null);
    assertTrue(((Switch)text(b.get(),label)).isChecked());b.pause().stop().destroy();
  }

  @Test @Config(sdk=35) public void persianDirectLettersNumbersAndHalfSpace() {
    frames();keyboard("fa");readerPaused();
    assertEquals("فارسی",((Button)key("Пробел")).getText().toString());
    for (String token:new String[]{"م","ی","Полупробел","ر","و","م","،","پ","چ","ژ","گ","ک","ی","آ","۱","۰"}) {
      assertTrue(token,key(token).createAccessibilityNodeInfo().isTextEntryKey());
      tap(token);
    }
    assertEquals("می‌روم،پچژگکیآ۱۰",field.toString());
    tap("Полупробел");tap("Удалить");
    assertEquals("می‌روم،پچژگکیآ۱۰",field.toString());
    assertEquals("می‌روم",SpokenKeys.word("می‌روم،"));
    assertEquals("fa",VoiceCatalog.resolve("keyboard","fa"));
    assertEquals("fa-IR",SelfSpeechRules.locale("fa"));
    assertEquals("fa",SelfSpeechRules.family("fas"));
    tap("?123");measure();tap("!?#");measure();tap("؟");tap("؛");
    assertTrue(field.toString().endsWith("؟؛"));
  }

  @Test public void largePersianWithReaderAndEnglishPad() {
    frames();prefs.edit().putString("key_layout","large").putBoolean("number_row",false).apply();
    keyboard("fa");readerOn();
    for(String k:new String[]{"ژ","پ","Полупробел","گ","چ"}) readerClick(key(k));
    assertEquals("ژپ‌گچ",field.toString());assertFalse(onBoard("Заглавные"));
    readerClick(key("?123"));measure();readerClick(key("5"));readerClick(key("ابپ"));measure();
    assertEquals("ژپ‌گچ5",field.toString());assertNotNull(key("پ"));
  }

  private int holdDelay() {return android.view.ViewConfiguration.getLongPressTimeout();}
  @Test @Config(sdk=35) public void touchExplorationDoesNotBlockRealDeleteHold() {
    frames();keyboard("ru");readerOn();
    field.append("1234567");
    event(0,"Удалить");waitMs(holdDelay()-1);assertEquals("1234567",field.toString());
    waitMs(172);assertEquals("1234",field.toString());
    event(1,"Удалить");waitMs(600);assertEquals("1234",field.toString());
    tap("Удалить");assertEquals("123",field.toString());
  }

  @Test public void pausedReaderRepeatStopsWhenEmpty() {
    frames();keyboard("fa");readerPaused();field.append("فارسی");
    event(0,"Удалить");waitMs(holdDelay()+650);assertEquals("",field.toString());
    field.append("گ");waitMs(300);event(1,"Удалить");assertEquals("گ",field.toString());
  }

  @Test public void gestureModeStopsRepeatOnMoveCancelAndEditorSwitch() {
    frames();keyboard("tg");readerPaused();
    prefs.edit().putBoolean("reader_direct_gestures",true).apply();
    field.append("Салом");event(0,"Удалить");waitMs(holdDelay()+2);
    event(2,"а");event(1,"а");waitMs(250);assertEquals("Сало",field.toString());
    event(0,"Удалить");event(3,"Удалить");waitMs(holdDelay()+100);assertEquals("Сало",field.toString());
    event(0,"Удалить");ime.onStartInput(new EditorInfo(),false);waitMs(holdDelay()+100);
    event(1,"Удалить");assertEquals("Сало",field.toString());
  }

  @Test public void standaloneLongActionAsksBeforeDeleting() {
    frames();keyboard("ru");readerOn();field.append("пример");
    assertTrue(key("Удалить").performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,null));
    measure();waitMs(1500);assertEquals("пример",field.toString());
    readerClick(key("Отмена"));measure();assertEquals("пример",field.toString());
    assertTrue(key("Удалить").performLongClick());measure();View yes=key("Удалить до курсора");
    readerClick(yes);measure();assertEquals("",field.toString());
    field.append("другое");yes.performClick();assertEquals("другое",field.toString());
  }

  @Test public void noBulkRemovalForPasswords() {
    frames();keyboard("ru");readerOn();field.append("тест");
    EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
    ReflectionHelpers.setField(ime,"mInputEditorInfo",e);
    assertTrue(key("Удалить").performLongClick());waitMs(1400);
    assertEquals("тес",field.toString());assertFalse(onBoard("Удалить до курсора"));
  }
}
