package com.amin.keyboard;

import static org.junit.Assert.*;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.speech.tts.*;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, manifest=Config.NONE, qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class SettingsAndSpeechTest {
  @Before public void setup() {
    RuntimeEnvironment.getApplication().getSharedPreferences("amin",0).edit().clear().putString("ui","ru").putBoolean("setup_complete",true).apply();
    AminIme.voiceRunning=false;
    AccessibilityManager a=(AccessibilityManager)RuntimeEnvironment.getApplication().getSystemService(Context.ACCESSIBILITY_SERVICE);
    Shadows.shadowOf(a).setTouchExplorationEnabled(false);
    Shadows.shadowOf(a).setEnabled(false);
    Shadows.shadowOf(a).setEnabledAccessibilityServiceList(Collections.emptyList());
  }
  static List<View> all(View v) {
    List<View> list=new ArrayList<>();list.add(v);
    if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)list.addAll(all(g.getChildAt(i)));}return list;
  }
  static View text(Activity a,String label) {
    for(View v:all(a.getWindow().getDecorView()))if(v instanceof TextView&&label.contentEquals(((TextView)v).getText()))return v;return null;
  }
  static Button choice(Activity a,String prefix) {
    for(View v:all(a.getWindow().getDecorView()))if(v instanceof Button&&v.getContentDescription()!=null&&v.getContentDescription().toString().startsWith(prefix))return (Button)v;
    throw new AssertionError("Missing choice: "+prefix);
  }
  static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  static void layout(Activity a) {
    View v=a.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));v.layout(0,0,393,852);idle();
  }
  static ActivityController<SettingsActivity> open(Intent intent,Bundle state) {
    ActivityController<SettingsActivity> c=Robolectric.buildActivity(SettingsActivity.class,intent);
    c.get().setTheme(android.R.style.Theme_Material_NoActionBar);c.create(state).start().resume().visible();idle();layout(c.get());return c;
  }
  static void snapshot(Activity a,String name)throws Exception {
    layout(a);View v=a.getWindow().getDecorView();Bitmap b=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);v.draw(new Canvas(b));
    File f=new File("build/robo150/"+name+".png");f.getParentFile().mkdirs();try(FileOutputStream s=new FileOutputStream(f)){b.compress(Bitmap.CompressFormat.PNG,100,s);}
  }
  @Test public void allEightTabsAndSettingsWork()throws Exception {
    ActivityController<SettingsActivity> c=open(new Intent(),null);SettingsActivity a=c.get();
    for(int i=0;i<8;i++) {
      a.findViewById(1400).performClick();layout(a);assertTrue(a.findViewById(2000+i).isShown());
      a.findViewById(2000+i).performClick();layout(a);assertFalse(a.findViewById(2000+i).isShown());int selected=0;
      for(int j=0;j<8;j++){RadioButton tab=a.findViewById(2000+j);if(tab.isChecked())selected++;assertTrue(tab.getWidth()>=100);assertTrue(tab.getHeight()>=56);assertTrue(tab.getBottom()<=852);assertNotNull(tab.getContentDescription());}
      assertEquals(1,selected);assertEquals(SettingsSections.IDS[i],a.getSharedPreferences("amin",0).getString("settings_section","keyboard"));
      assertEquals(SettingsSections.RU[i],((TextView)a.findViewById(1300)).getText().toString());
    }
    a.findViewById(2000).performClick();layout(a);snapshot(a,"keyboard");
    choice(a,"Язык клавиатуры:").performClick();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);
    d.getListView().performItemClick(null,2,2);idle();assertEquals("en",a.getSharedPreferences("amin",0).getString("layout","tg"));
    a.findViewById(2001).performClick();assertNotNull(choice(a,"Язык диктовки:"));assertNull(text(a,"Озвучивать буквы и цифры"));
    a.findViewById(2002).performClick();layout(a);assertEquals(7,all(a.getWindow().getDecorView()).stream().filter(v->v instanceof Button&&((Button)v).getText().toString().equals("Скачать или продолжить")).count());snapshot(a,"models");
    ModelStore.busy=true;ModelStore.percent=42;ModelStore.status="Проверка загрузки";
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));assertNotNull(text(a,"Проверка загрузки — 42%"));
    ModelStore.busy=false;ModelStore.status="";
    a.findViewById(2003).performClick();assertNotNull(text(a,"Сигналы начала и остановки записи"));assertNotNull(text(a,"Звуки нажатий"));snapshot(a,"sounds");
    a.findViewById(2004).performClick();Switch toggle=(Switch)text(a,"Озвучивать буквы и цифры");assertNotNull(toggle);assertTrue(toggle.isChecked());toggle.performClick();assertFalse(a.getSharedPreferences("amin",0).getBoolean("key_speech",true));snapshot(a,"speech");
    a.findViewById(2005).performClick();choice(a,"Язык интерфейса:").performClick();d=ShadowAlertDialog.getLatestAlertDialog();d.getListView().performItemClick(null,2,2);idle();layout(a);assertTrue(((RadioButton)a.findViewById(2005)).isChecked());assertEquals("Овозхонӣ",((RadioButton)a.findViewById(2004)).getText().toString());
    Bundle state=new Bundle();a.onSaveInstanceState(state);c.pause().stop().destroy();
    ActivityController<SettingsActivity> restored=open(new Intent(),state);assertTrue(((RadioButton)restored.get().findViewById(2005)).isChecked());restored.pause().stop().destroy();
  }
  @Test public void largeFontAndDirectModelsRoute()throws Exception {
    Configuration config=new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());config.fontScale=2f;
    RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,RuntimeEnvironment.getApplication().getResources().getDisplayMetrics());
    ActivityController<SettingsActivity> c=open(new Intent().putExtra("settings_tab","models"),null);SettingsActivity a=c.get();assertTrue(((RadioButton)a.findViewById(2002)).isChecked());
    a.findViewById(1400).performClick();layout(a);
    for(int i=0;i<8;i++){RadioButton tab=a.findViewById(2000+i);assertTrue(tab.getHeight()>=56);assertTrue(tab.getWidth()>=100);assertTrue(tab.getLayout().getHeight()+tab.getCompoundPaddingTop()+tab.getCompoundPaddingBottom()<=tab.getHeight());}
    snapshot(a,"large-font");c.pause().stop().destroy();
  }
  @Test public void selfSpeechUsesOfflineVoiceAndStopsForReaderOrRecording() {
    Context context=RuntimeEnvironment.getApplication();Locale locale=Locale.forLanguageTag("tg-TJ");
    ShadowTextToSpeech.addLanguageAvailability(locale);
    ShadowTextToSpeech.addVoice(new Voice("offline-tg",locale,Voice.QUALITY_HIGH,Voice.LATENCY_LOW,false,new HashSet<String>()));
    SelfSpeech speech=new SelfSpeech(context);speech.setActive(true);speech.speakLetter("ӣ","tg");
    TextToSpeech tts=ShadowTextToSpeech.getLastTextToSpeechInstance();assertNotNull(tts);ShadowTextToSpeech shadow=Shadows.shadowOf(tts);shadow.getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    assertEquals("ӣ",shadow.getLastSpokenText());assertEquals(TextToSpeech.QUEUE_FLUSH,shadow.getQueueMode());assertFalse(shadow.getCurrentVoice().isNetworkConnectionRequired());
    shadow.clearLastSpokenText();speech.setMuted(true);speech.speakLetter("ғ","tg");assertNull(shadow.getLastSpokenText());assertTrue(shadow.isStopped());
    speech.setMuted(false);AminIme.voiceRunning=true;speech.speakLetter("қ","tg");assertNull(shadow.getLastSpokenText());AminIme.voiceRunning=false;
    AccessibilityManager manager=(AccessibilityManager)context.getSystemService(Context.ACCESSIBILITY_SERVICE);Shadows.shadowOf(manager).setEnabled(true);Shadows.shadowOf(manager).setTouchExplorationEnabled(true);speech.speakLetter("ҳ","tg");assertNull(shadow.getLastSpokenText());
    speech.close();assertTrue(shadow.isShutdown());
  }
  @Test public void spokenFeedbackServiceSuppressesOwnVoiceAndMissingVoiceDoesNotFallback() {
    Context context=RuntimeEnvironment.getApplication();AccessibilityManager manager=(AccessibilityManager)context.getSystemService(Context.ACCESSIBILITY_SERVICE);
    AccessibilityServiceInfo info=new AccessibilityServiceInfo();info.feedbackType=AccessibilityServiceInfo.FEEDBACK_SPOKEN;
    Shadows.shadowOf(manager).setEnabled(true);Shadows.shadowOf(manager).setEnabledAccessibilityServiceList(Collections.singletonList(info));
    assertTrue(SelfSpeech.screenReaderActive(context));SelfSpeech speech=new SelfSpeech(context);speech.setActive(true);speech.speakLetter("а","ru");assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance());speech.close();
    Shadows.shadowOf(manager).setEnabledAccessibilityServiceList(Collections.emptyList());speech=new SelfSpeech(context);speech.setActive(true);speech.speakLetter("ӣ","tg");TextToSpeech tts=ShadowTextToSpeech.getLastTextToSpeechInstance();ShadowTextToSpeech shadow=Shadows.shadowOf(tts);shadow.getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();assertNull(shadow.getLastSpokenText());assertTrue(ShadowToast.getTextOfLatestToast().toString().contains("Тоҷикӣ"));speech.close();
  }
  @Test @Config(sdk=35) public void modernAndroidInsetsAndServiceListenerWork() throws Exception {
    ActivityController<SettingsActivity> c=open(new Intent().putExtra("settings_tab","speech"),null);
    assertTrue(((RadioButton)c.get().findViewById(2004)).isChecked());
    SelfSpeech speech=new SelfSpeech(RuntimeEnvironment.getApplication());speech.close();
    snapshot(c.get(),"modern-speech");c.pause().stop().destroy();
  }
  @Test public void actualLetterKeyCommitsAndSpeaksWithoutReader() throws Exception {
    Context context=RuntimeEnvironment.getApplication();Locale locale=Locale.forLanguageTag("tg-TJ");
    ShadowTextToSpeech.addLanguageAvailability(locale);
    org.robolectric.android.controller.ServiceController<AminIme> controller=Robolectric.buildService(AminIme.class).create();
    AminIme ime=controller.get();StringBuilder committed=new StringBuilder();
    android.view.inputmethod.InputConnection connection=(android.view.inputmethod.InputConnection)java.lang.reflect.Proxy.newProxyInstance(
        android.view.inputmethod.InputConnection.class.getClassLoader(),new Class<?>[]{android.view.inputmethod.InputConnection.class},(proxy,method,args)->{
          if(method.getName().equals("commitText")){committed.append(args[0]);return true;}
          if(method.getReturnType()==boolean.class)return true;
          if(method.getReturnType()==int.class)return 0;
          return null;
        });
    org.robolectric.util.ReflectionHelpers.setField(ime,"mStartedInputConnection",connection);
    View keyboard=ime.onCreateInputView();ime.onWindowShown();
    View letter=null;for(View v:all(keyboard))if(v instanceof Button&&"ғ".contentEquals(((Button)v).getText()))letter=v;
    assertNotNull(letter);letter.performClick();assertEquals("ғ",committed.toString());
    ShadowTextToSpeech tts=Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance());tts.getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();assertEquals("ғ",tts.getLastSpokenText());
    AccessibilityManager manager=(AccessibilityManager)context.getSystemService(Context.ACCESSIBILITY_SERVICE);Shadows.shadowOf(manager).setEnabled(true);Shadows.shadowOf(manager).setTouchExplorationEnabled(true);
    letter.performClick();assertEquals("ғғ",committed.toString());assertEquals(1,tts.getSpokenTextList().size());
    controller.destroy();
  }
  @Test public void networkAndUninstalledVoicesAreNotUsed() {
    Context context=RuntimeEnvironment.getApplication();Locale locale=Locale.forLanguageTag("ru-RU");ShadowTextToSpeech.addLanguageAvailability(locale);
    Voice network=new Voice("network",locale,Voice.QUALITY_HIGH,Voice.LATENCY_LOW,true,new HashSet<String>());
    Set<String> missing=new HashSet<String>();missing.add(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
    ShadowTextToSpeech.addVoice(network);ShadowTextToSpeech.addVoice(new Voice("missing",locale,Voice.QUALITY_HIGH,Voice.LATENCY_LOW,false,missing));
    SelfSpeech speech=new SelfSpeech(context);speech.setActive(true);TextToSpeech raw=ShadowTextToSpeech.getLastTextToSpeechInstance();raw.setVoice(network);speech.speakLetter("а","ru");
    ShadowTextToSpeech tts=Shadows.shadowOf(raw);tts.getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();assertNull(tts.getLastSpokenText());assertTrue(ShadowToast.getTextOfLatestToast().toString().contains("Русский"));speech.close();
  }

  @Test @Config(sdk=35) public void reconnectToNewAndroidDefault() {
    Context c=RuntimeEnvironment.getApplication();
    Locale ru=Locale.forLanguageTag("ru-RU");
    ShadowTextToSpeech.addLanguageAvailability(ru);
    SelfSpeech svc=new SelfSpeech(c);svc.setActive(true);
    TextToSpeech first=ShadowTextToSpeech.getLastTextToSpeechInstance();
    Shadows.shadowOf(first).getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    svc.typed("я","ru");assertEquals("я",Shadows.shadowOf(first).getLastSpokenText());
    c.getContentResolver().notifyChange(android.provider.Settings.Secure.getUriFor("tts_default_synth"),null);
    idle();
    TextToSpeech second=ShadowTextToSpeech.getLastTextToSpeechInstance();
    assertNotSame(first,second);assertTrue(Shadows.shadowOf(first).isShutdown());
    Shadows.shadowOf(second).getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    assertNull(Shadows.shadowOf(second).getLastSpokenText());
    svc.typed("ж","ru");assertEquals("ж",Shadows.shadowOf(second).getLastSpokenText());
    svc.close();
  }

  @Test public void backupSystemAfterInitFailure() {
    Context c=RuntimeEnvironment.getApplication();
    c.getSharedPreferences("amin",0).edit().putString("key_speech_engine","example.pinned").putBoolean("system_tts_backup",true).apply();
    ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("tg-TJ"));
    SelfSpeech svc=new SelfSpeech(c);svc.typed("ғ","tg");
    TextToSpeech first=ShadowTextToSpeech.getLastTextToSpeechInstance();
    Shadows.shadowOf(first).getOnInitListener().onInit(TextToSpeech.ERROR);idle();
    TextToSpeech second=ShadowTextToSpeech.getLastTextToSpeechInstance();
    assertNotSame(first,second);assertTrue(Shadows.shadowOf(first).isShutdown());
    Shadows.shadowOf(second).getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    assertEquals("ғ",Shadows.shadowOf(second).getLastSpokenText());
    svc.typed("ҷ","tg");assertSame(second,ShadowTextToSpeech.getLastTextToSpeechInstance());
    assertEquals("ҷ",Shadows.shadowOf(second).getLastSpokenText());
    assertEquals("example.pinned",ModelStore.saved(c,"key_speech_engine","system"));svc.close();
  }

  @Test public void backupForMissingOfflineLanguage() {
    Context c=RuntimeEnvironment.getApplication();
    c.getSharedPreferences("amin",0).edit().putString("key_speech_engine","example.pinned").putBoolean("system_tts_backup",true).apply();
    SelfSpeech svc=new SelfSpeech(c);svc.typed("ӯ","tg");
    TextToSpeech first=ShadowTextToSpeech.getLastTextToSpeechInstance();
    Shadows.shadowOf(first).getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    TextToSpeech second=ShadowTextToSpeech.getLastTextToSpeechInstance();
    assertNotSame(first,second);
    ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("tg-TJ"));
    Shadows.shadowOf(second).getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    assertEquals("ӯ",Shadows.shadowOf(second).getLastSpokenText());
    svc.close();
  }

  @Test public void explicitReaderCoexistenceOnly() {
    Context c=RuntimeEnvironment.getApplication();
    AccessibilityManager manager=(AccessibilityManager)c.getSystemService(Context.ACCESSIBILITY_SERVICE);
    Shadows.shadowOf(manager).setEnabled(true);Shadows.shadowOf(manager).setTouchExplorationEnabled(true);
    ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("ru-RU"));
    SelfSpeech svc=new SelfSpeech(c);svc.typed("а","ru");assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance());
    c.getSharedPreferences("amin",0).edit().putString("key_speech_mode","force").apply();
    svc.typed("б","ru");TextToSpeech t=ShadowTextToSpeech.getLastTextToSpeechInstance();
    Shadows.shadowOf(t).getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();
    assertEquals("б",Shadows.shadowOf(t).getLastSpokenText());svc.close();
  }
}
