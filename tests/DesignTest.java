package com.amin.keyboard;

import static com.amin.keyboard.SettingsAndSpeechTest.*;
import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class DesignTest {
  SharedPreferences prefs;

  @Before
  public void init() {
    prefs = RuntimeEnvironment.getApplication().getSharedPreferences("amin", 0);
    prefs.edit().clear().putBoolean("setup_complete", true).putString("ui", "ru").apply();
    AminIme.voiceRunning = false;
  }

  @Test
  public void menuBackAndAppearance() throws Exception {
    ActivityController<SettingsActivity> ctl = open(new Intent(), null);
    SettingsActivity a = ctl.get();
    a.findViewById(1400).performClick();
    layout(a);
    snapshot(a, "sections");
    int last = 0;
    for (int i : new int[] {0, 7, 1, 2, 3, 4, 6, 5}) {
      View v = a.findViewById(2000 + i);
      assertTrue(v.getWidth() > 300);
      assertTrue(v.getTop() >= last);
      last = v.getBottom();
    }
    a.onBackPressed();
    layout(a);
    assertFalse(a.findViewById(2007).isShown());
    text(a, "Настроить дизайн").performClick();
    layout(a);
    snapshot(a, "design");
    for (int k : new int[] {1, 2, 0}) {
      a.findViewById(3000 + k).performClick();
      layout(a);
      assertTrue(((RadioButton) a.findViewById(3000 + k)).isChecked());
      assertEquals(Palette.IDS[k], prefs.getString("visual_theme", ""));
      snapshot(a, "design-" + k);
    }
    text(a, "Жирные буквы").performClick();
    assertTrue(prefs.getBoolean("heavy_letters", false));
    text(a, "Попробовать ввод").performClick();
    idle();
    AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
    assertTrue(d.isShowing());
    d.dismiss();
    ctl.pause().stop().destroy();
  }

  static void draw(View v, int w, int h, String name) throws Exception {
    v.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, w, h);
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(b));
    try (FileOutputStream s = new FileOutputStream("build/robo150/" + name + ".png")) {
      b.compress(Bitmap.CompressFormat.PNG, 100, s);
    }
  }

  @Test
  public void physicalKeyboardThemesAndLayouts() throws Exception {
    ServiceController<AminIme> ctl = Robolectric.buildService(AminIme.class).create();
    AminIme ime = ctl.get();
    for (String id : Palette.IDS) {
      prefs
          .edit()
          .putString("visual_theme", id)
          .putString("key_layout", id.equals("contrast") ? "large" : "familiar")
          .putBoolean("heavy_letters", id.equals("contrast"))
          .apply();
      View v = ime.onCreateInputView();
      int h = v.getLayoutParams().height;
      draw(v, 393, h, "ime-" + id);
      String letters = "";
      int icons = 0;
      for (View b : all(v)) {
        if (b.getTag() instanceof String) letters += b.getTag();
        if (b instanceof ImageButton) {
          icons++;
          assertNotNull(b.getContentDescription());
          assertTrue(b.getHeight() >= 48);
        }
        if (b instanceof Button && b.getTag() != null) {
          Button key = (Button) b;
          assertTrue(key.getLayout().getEllipsisCount(0) == 0);
          assertTrue(key.getPaint().measureText(key.getText().toString()) <= key.getWidth());
        }
      }
      assertEquals("ғёӯйқукенгшҳзхъфҷвапролджэячсмитӣбю", letters);
      assertEquals(7, icons);
    }
    ctl.destroy();
  }

  @Test
  public void setupAndCompactNavigation() throws Exception {
    ActivityController<SetupActivity> ctl = Robolectric.buildActivity(SetupActivity.class);
    ctl.get().setTheme(android.R.style.Theme_Material_NoActionBar);
    ctl.create().start().resume().visible();
    idle();
    snapshot(ctl.get(), "welcome");
    text(ctl.get(), "Далее").performClick();
    idle();
    assertNotNull(text(ctl.get(), "1. Включить клавиатуру"));
    ctl.pause().stop().destroy();
  }

  @Test
  public void passwordsCommitSilentlyAndDoNotLaunchDictation() throws Exception {
    ServiceController<AminIme> ctl = Robolectric.buildService(AminIme.class).create();
    AminIme ime = ctl.get();
    android.view.inputmethod.EditorInfo info = new android.view.inputmethod.EditorInfo();
    info.inputType =
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
    org.robolectric.util.ReflectionHelpers.setField(ime, "mInputEditorInfo", info);
    StringBuilder result = new StringBuilder();
    Class<?> cl = android.view.inputmethod.InputConnection.class;
    Object connection =
        java.lang.reflect.Proxy.newProxyInstance(
            cl.getClassLoader(),
            new Class<?>[] {cl},
            (obj, m, args) -> {
              if (m.getName().equals("commitText")) result.append(args[0]);
              if (m.getReturnType() == boolean.class) return true;
              if (m.getReturnType() == int.class) return 0;
              return null;
            });
    org.robolectric.util.ReflectionHelpers.setField(ime, "mStartedInputConnection", connection);
    View keyboard = ime.onCreateInputView();
    for (View key : all(keyboard)) {
      if ("ғ".equals(key.getTag())) key.performClick();
      if (String.valueOf(key.getContentDescription()).startsWith("Начать голосовой ввод"))
        key.performClick();
    }
    assertEquals("ғ", result.toString());
    assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance());
    assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
    ctl.destroy();
  }

  @Test
  public void tajikMenuAndLargeKeysAtNarrowWidth() throws Exception {
    prefs
        .edit()
        .putString("ui", "tg")
        .putString("height", "64")
        .putString("key_shape", "flat")
        .putString("key_spacing", "wide")
        .putString("key_layout", "large")
        .apply();
    ActivityController<SettingsActivity> ctl = open(new Intent(), null);
    SettingsActivity a = ctl.get();
    a.findViewById(1400).performClick();
    layout(a);
    snapshot(a, "sections-tg");
    assertEquals("Намуд", ((RadioButton) a.findViewById(2007)).getText().toString());
    ctl.pause().stop().destroy();
    ServiceController<AminIme> service = Robolectric.buildService(AminIme.class).create();
    View keyboard = service.get().onCreateInputView();
    int h = keyboard.getLayoutParams().height;
    draw(keyboard, 320, h, "ime-wide");
    int n = 0;
    for (View v : all(keyboard))
      if (v instanceof Button && v.getTag() != null) {
        n++;
        assertEquals(64, v.getHeight());
        assertTrue(v.getWidth() >= 40);
      }
    for (View icon : all(keyboard)) if(icon instanceof ImageButton)
      assertTrue("toolbar glyph too small",icon.getWidth()-2*icon.getPaddingLeft()>=20);
    assertEquals(35, n);
    service.destroy();
  }
}
