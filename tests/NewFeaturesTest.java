package com.amin.keyboard;

import static org.junit.Assert.*;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.*;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class NewFeaturesTest {
  private Context c;
  @Before public void setup(){
    c=RuntimeEnvironment.getApplication();c.getSharedPreferences("amin",0).edit().clear().putString("ui","ru").putBoolean("setup_complete",true).apply();
    ModelStore.busy=false;ModelStore.cancel=false;ModelStore.percent=0;ModelStore.queuePosition=0;ModelStore.queueCount=0;ModelStore.status="";AminIme.voiceRunning=false;
    AccessibilityManager manager=(AccessibilityManager)c.getSystemService(Context.ACCESSIBILITY_SERVICE);
    Shadows.shadowOf(manager).setEnabled(false);Shadows.shadowOf(manager).setTouchExplorationEnabled(false);Shadows.shadowOf(manager).setEnabledAccessibilityServiceList(Collections.emptyList());
  }
  private static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  private static List<View> all(View view){List<View> out=new ArrayList<View>();out.add(view);if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)out.addAll(all(group.getChildAt(i)));}return out;}
  private static View text(View root,String label){for(View v:all(root))if(v instanceof TextView&&label.contentEquals(((TextView)v).getText()))return v;throw new AssertionError("Missing "+label);}
  private static View text(Activity a,String label){return text(a.getWindow().getDecorView(),label);}
  private static Button choice(Activity a,String prefix){for(View v:all(a.getWindow().getDecorView()))if(v instanceof Button&&v.getContentDescription()!=null&&v.getContentDescription().toString().startsWith(prefix))return (Button)v;throw new AssertionError(prefix);}
  private static <T extends Activity> ActivityController<T> open(Class<T> type,Intent intent){ActivityController<T> controller=Robolectric.buildActivity(type,intent);controller.get().setTheme(android.R.style.Theme_Material_NoActionBar);controller.create().start().resume().visible();idle();return controller;}
  private static void initSpeech(){TextToSpeech raw=ShadowTextToSpeech.getLastTextToSpeechInstance();assertNotNull(raw);Shadows.shadowOf(raw).getOnInitListener().onInit(TextToSpeech.SUCCESS);idle();}
  private static void installed(Context c,int id)throws Exception{
    String name=VoiceCatalog.FILES[id];
    File f=ModelStore.file(c,id);
    java.nio.file.Files.copy(java.nio.file.Paths.get("build/models070",name.substring(0,name.length()-3)),
      f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    assertTrue(ModelStore.verifyFile(f,id));
  }

  @Test public void buttonTwoOpensSystemInputSettingsAndRefreshesStatus(){
    ActivityController<SettingsActivity> controller=open(SettingsActivity.class,new Intent());SettingsActivity a=controller.get();
    text(a,"2. Выбрать Amin Keyboard").performClick();Intent next=Shadows.shadowOf(a).getNextStartedActivity();assertEquals(Settings.ACTION_INPUT_METHOD_SETTINGS,next.getAction());
    Settings.Secure.putString(a.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD,new ComponentName(a,AminIme.class).flattenToString());
    controller.pause().resume();idle();assertNotNull(text(a,"Amin Keyboard выбрана текущим способом ввода"));controller.pause().stop().destroy();
  }
  @Test public void firstLaunchStartsWizardAndRequestsOnlyMicrophone(){
    c.getSharedPreferences("amin",0).edit().putBoolean("setup_complete",false).apply();
    ActivityController<SettingsActivity> settings=open(SettingsActivity.class,new Intent());
    Intent intent=Shadows.shadowOf(settings.get()).getNextStartedActivityForResult().intent;assertEquals(SetupActivity.class.getName(),intent.getComponent().getClassName());
    Shadows.shadowOf(c.getPackageManager()).setSystemFeature(PackageManager.FEATURE_MICROPHONE,true);
    ActivityController<SetupActivity> wizard=open(SetupActivity.class,new Intent());
    ShadowActivity.PermissionsRequest permission=Shadows.shadowOf(wizard.get()).getLastRequestedPermission();assertNotNull(permission);assertArrayEquals(new String[]{Manifest.permission.RECORD_AUDIO},permission.requestedPermissions);
    text(wizard.get(),"Настроить позже").performClick();assertTrue(c.getSharedPreferences("amin",0).getBoolean("setup_complete",false));
    wizard.pause().stop().destroy();settings.pause().stop().destroy();
  }
  @Test public void initialModelsOfferSevenPacksAndConfirmTotal(){
    c.getSharedPreferences("amin",0).edit().putInt("setup_step",4).apply();
    ActivityController<SetupActivity> wizard=open(SetupActivity.class,new Intent());SetupActivity a=wizard.get();
    int total=0,checked=0;for(View v:all(a.getWindow().getDecorView()))if(v instanceof CheckBox){total++;if(((CheckBox)v).isChecked())checked++;}
    assertEquals(7,total);assertEquals(2,checked);
    text(a,"Скачать все модели").performClick();AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);TextView message=dialog.findViewById(android.R.id.message);assertTrue(message.getText().toString().contains(ModelStore.size(c,DownloadPlan.all())));
    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertFalse(ModelStore.busy);wizard.pause().stop().destroy();
  }
  @Test public void commaBeforeGlobeAndPeriodAfterSpaceWorkWithoutWindowShownCallback()throws Exception{
    ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("tg-TJ"));
    ServiceController<AminIme> controller=Robolectric.buildService(AminIme.class).create();AminIme ime=controller.get();StringBuilder committed=new StringBuilder();
    android.view.inputmethod.InputConnection connection=(android.view.inputmethod.InputConnection)java.lang.reflect.Proxy.newProxyInstance(android.view.inputmethod.InputConnection.class.getClassLoader(),new Class<?>[]{android.view.inputmethod.InputConnection.class},(proxy,method,args)->{if(method.getName().equals("commitText")){committed.append(args[0]);return true;}if(method.getReturnType()==boolean.class)return true;if(method.getReturnType()==int.class)return 0;return null;});
    ReflectionHelpers.setField(ime,"mStartedInputConnection",connection);
    View keyboard=ime.onCreateInputView();keyboard.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.AT_MOST));keyboard.layout(0,0,393,keyboard.getMeasuredHeight());
    View comma=text(keyboard,","),period=text(keyboard,".");assertSame(comma.getParent(),period.getParent());ViewGroup row=(ViewGroup)comma.getParent();assertEquals(1,row.indexOfChild(comma));assertEquals(4,row.indexOfChild(period));
    assertTrue(row.getChildAt(2).getContentDescription().toString().startsWith("Сменить язык"));
    assertEquals("Пробел",row.getChildAt(3).getContentDescription().toString());
    comma.performClick();assertEquals(",",committed.toString());text(keyboard,"ғ").performClick();initSpeech();assertEquals(",ғ",committed.toString());assertEquals("ғ",Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).getLastSpokenText());controller.destroy();
  }
  @Test public void disabledAccessibilityDoesNotLeaveAStaleReaderGuard(){
    AccessibilityManager manager=(AccessibilityManager)c.getSystemService(Context.ACCESSIBILITY_SERVICE);Shadows.shadowOf(manager).setTouchExplorationEnabled(true);Shadows.shadowOf(manager).setEnabled(false);
    assertFalse(SelfSpeech.screenReaderActive(c));ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("tg-TJ"));SelfSpeech speech=new SelfSpeech(c);speech.setActive(true);speech.speakLetter("ӣ","tg");initSpeech();assertEquals("ӣ",Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).getLastSpokenText());speech.close();
  }
  @Test public void forceModeHandlesPausedReaderAndStillMutesForRecording(){
    AccessibilityManager manager=(AccessibilityManager)c.getSystemService(Context.ACCESSIBILITY_SERVICE);Shadows.shadowOf(manager).setEnabled(true);Shadows.shadowOf(manager).setTouchExplorationEnabled(true);
    assertTrue(SelfSpeech.suppressForReader(c));c.getSharedPreferences("amin",0).edit().putString("key_speech_mode","force").apply();assertFalse(SelfSpeech.suppressForReader(c));
    ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("ru-RU"));SelfSpeech speech=new SelfSpeech(c);speech.setActive(true);speech.speakLetter("а","ru");initSpeech();ShadowTextToSpeech shadow=Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance());assertEquals("а",shadow.getLastSpokenText());shadow.clearLastSpokenText();AminIme.voiceRunning=true;speech.speakLetter("б","ru");assertNull(shadow.getLastSpokenText());speech.close();AminIme.voiceRunning=false;
  }
  @Test public void advertisedOfflineVoiceWorksWhenLanguageProbeIsIncomplete(){
    Locale locale=Locale.forLanguageTag("tg-TJ");Voice voice=new Voice("tg-advertised",locale,Voice.QUALITY_HIGH,Voice.LATENCY_LOW,false,new HashSet<String>());ShadowTextToSpeech.addVoice(voice);
    SelfSpeech speech=new SelfSpeech(c);speech.setActive(true);speech.speakLetter("ӯ","tg");initSpeech();assertEquals("ӯ",Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).getLastSpokenText());speech.close();
  }
  @Test public void engineCanBeSelectedAndInitializationCanRetry(){
    ResolveInfo info=new ResolveInfo();info.serviceInfo=new ServiceInfo();info.serviceInfo.packageName="com.example.offlinevoice";info.serviceInfo.name="VoiceService";info.nonLocalizedLabel="Offline test voice";
    Shadows.shadowOf(c.getPackageManager()).addResolveInfoForIntent(new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),info);
    ActivityController<SettingsActivity> controller=open(SettingsActivity.class,new Intent().putExtra("settings_tab","speech"));SettingsActivity a=controller.get();choice(a,"Синтезатор для букв:").performClick();AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();dialog.getListView().performItemClick(null,1,1);idle();assertEquals("com.example.offlinevoice",ModelStore.saved(c,"key_speech_engine","system"));
    text(a,"Проверить озвучивание буквы").performClick();TextToSpeech raw=ShadowTextToSpeech.getLastTextToSpeechInstance();assertEquals("com.example.offlinevoice",ReflectionHelpers.getField(raw,"mRequestedEngine"));Shadows.shadowOf(raw).getOnInitListener().onInit(TextToSpeech.ERROR);idle();
    ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("tg-TJ"));text(a,"Проверить озвучивание буквы").performClick();initSpeech();assertEquals("ӣ",Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).getLastSpokenText());controller.pause().stop().destroy();
  }
  @Test public void reportExcludesTextAudioSecretsAndProviderRejectsTraversal()throws Exception{
    String secret="PRIVATE_TEST_SENTINEL_DO_NOT_EXPORT";
    JSONObject fields=new JSONObject();fields.put("typed_text",secret);fields.put("password",secret);fields.put("api_key",secret);fields.put("reason","test_state");Diagnostics.event(c,"test_event",fields);Diagnostics.speech(c,fields);Diagnostics.error(c,"test_failure",new IllegalStateException(secret));Diagnostics.crash(c,new IllegalStateException(secret));
    File report=Diagnostics.createReport(c);StringBuilder body=new StringBuilder();try(ZipFile zip=new ZipFile(report)){Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){ZipEntry entry=entries.nextElement();assertFalse(entry.getName().endsWith(".wav"));try(InputStream in=zip.getInputStream(entry);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);body.append(new String(out.toByteArray(),StandardCharsets.UTF_8));}}}
    assertFalse(body.toString().contains(secret));assertTrue(body.toString().contains("IllegalStateException"));
    DiagnosticsProvider provider=new DiagnosticsProvider();ProviderInfo info=new ProviderInfo();info.authority=c.getPackageName()+".diagnostics";provider.attachInfo(c,info);Uri uri=DiagnosticsProvider.uri(c,report);try(ParcelFileDescriptor file=provider.openFile(uri,"r")){assertTrue(file.getStatSize()>0);}
    try(Cursor cursor=provider.query(uri,null,null,null,null)){assertTrue(cursor.moveToFirst());assertEquals(report.getName(),cursor.getString(0));}
    for(Uri bad:new Uri[]{uri.buildUpon().path("../signing.json").build(),uri.buildUpon().authority("other.authority").build()}){try{provider.openFile(bad,"r");fail("unsafe path");}catch(FileNotFoundException expected){}}
    try{provider.openFile(uri,"w");fail("write accepted");}catch(FileNotFoundException expected){}
  }
  @Test public void downloadQueuePersistsPausesAndSkipsInstalledPacks()throws Exception{
    org.junit.Assume.assumeTrue(new File("build/models070/tg.tzf").isFile());
    CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
    ModelStore.EXEC.execute(()->{blocked.countDown();try{release.await();}catch(InterruptedException ignored){}});assertTrue(blocked.await(5,TimeUnit.SECONDS));
    int[] ids={0,1,3,3,VoiceCatalog.VAD};for(int id:new int[]{0,1,3,VoiceCatalog.VAD})ModelStore.file(c,id).delete();
    ModelStore.downloadMany(c,ids);assertTrue(ModelStore.busy);assertArrayEquals(new int[]{0,1,3},ModelStore.pending(c));
    installed(c,VoiceCatalog.VAD);ModelStore.pause(c);release.countDown();ModelStore.EXEC.submit(()->{}).get(5,TimeUnit.SECONDS);assertFalse(ModelStore.busy);assertArrayEquals(new int[]{0,1,3},ModelStore.pending(c));
    CountDownLatch blocked2=new CountDownLatch(1),release2=new CountDownLatch(1);ModelStore.EXEC.execute(()->{blocked2.countDown();try{release2.await();}catch(InterruptedException ignored){}});assertTrue(blocked2.await(5,TimeUnit.SECONDS));
    ModelStore.resume(c);for(int id:new int[]{0,1,3})installed(c,id);release2.countDown();ModelStore.EXEC.submit(()->{}).get(5,TimeUnit.SECONDS);assertFalse(ModelStore.busy);assertEquals(0,ModelStore.pending(c).length);assertEquals(3,ModelStore.queueCount);assertEquals(3,ModelStore.queuePosition);
    ModelStore.downloadMany(c,new int[]{0,1,3});assertFalse(ModelStore.busy);assertEquals(0,ModelStore.remainingBytes(c,new int[]{0,1,3}));
  }
  private static void awaitReport(SettingsActivity a)throws Exception{
    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
    while(System.nanoTime()<deadline){idle();if(!ReflectionHelpers.<Boolean>getField(a,"reportBusy"))return;Thread.sleep(10);}
    fail("Report creation timed out");
  }
  @Test public void reportSaveAndShareUseUserChosenDestinations()throws Exception{
    ActivityController<SettingsActivity> controller=open(SettingsActivity.class,new Intent().putExtra("settings_tab","diagnostics"));SettingsActivity a=controller.get();
    text(a,"Сохранить отчёт").performClick();awaitReport(a);
    ShadowActivity.IntentForResult request=Shadows.shadowOf(a).getNextStartedActivityForResult();assertEquals(701,request.requestCode);assertEquals(Intent.ACTION_CREATE_DOCUMENT,request.intent.getAction());assertEquals("application/zip",request.intent.getType());assertTrue(request.intent.hasCategory(Intent.CATEGORY_OPENABLE));
    File source=ReflectionHelpers.getField(a,"pendingReport");byte[] expected=java.nio.file.Files.readAllBytes(source.toPath());CountDownLatch closed=new CountDownLatch(1);
    ByteArrayOutputStream output=new ByteArrayOutputStream(){@Override public void close()throws IOException{super.close();closed.countDown();}};
    Uri destination=Uri.parse("content://test.documents/selected-report.zip");Shadows.shadowOf(a.getContentResolver()).registerOutputStream(destination,output);
    a.onActivityResult(701,Activity.RESULT_OK,new Intent().setData(destination));assertTrue(closed.await(5,TimeUnit.SECONDS));assertArrayEquals(expected,output.toByteArray());awaitReport(a);
    assertEquals("Отчёт сохранён",ReflectionHelpers.<TextView>getField(a,"reportStatus").getText().toString());
    text(a,"Поделиться отчётом").performClick();awaitReport(a);Intent chooser=Shadows.shadowOf(a).getNextStartedActivity();assertEquals(Intent.ACTION_CHOOSER,chooser.getAction());Intent send=chooser.getParcelableExtra(Intent.EXTRA_INTENT);assertEquals(Intent.ACTION_SEND,send.getAction());assertEquals("application/zip",send.getType());assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION,send.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION);Uri uri=send.getParcelableExtra(Intent.EXTRA_STREAM);assertEquals("content",uri.getScheme());assertEquals(c.getPackageName()+".diagnostics",uri.getAuthority());assertEquals(uri,send.getClipData().getItemAt(0).getUri());
    controller.pause().stop().destroy();
  }
}
