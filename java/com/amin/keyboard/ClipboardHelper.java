// SPDX-License-Identifier: GPL-3.0-or-later
package com.amin.keyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.PersistableBundle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Gboard-style clipboard chips, entity extraction, and bounded undo stack. */
final class ClipboardHelper {
  static final class Entity {
    final String kind; // "otp", "phone", "url", "email"
    final String value;
    Entity(String kind, String value) {
      this.kind = kind;
      this.value = value;
    }
  }

  static final class UndoEntry {
    final boolean isInsert;
    final String text;
    UndoEntry(boolean isInsert, String text) {
      this.isInsert = isInsert;
      this.text = text;
    }
  }

  private static final Pattern OTP_RE = Pattern.compile("(?<!\\d)(\\d{4,8})(?!\\d)");
  private static final Pattern URL_RE = Pattern.compile("https?://[^\\s<>\"']+");
  private static final Pattern EMAIL_RE = Pattern.compile("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}");
  private static final Pattern PHONE_RE = Pattern.compile("(?:\\+?\\d[\\d\\s\\-()]{6,16}\\d)");

  private static final int MAX_UNDO = 20;
  private final Deque<UndoEntry> undoStack = new ArrayDeque<UndoEntry>();

  void recordInsert(String text) {
    if (text == null || text.isEmpty()) return;
    if (undoStack.size() >= MAX_UNDO) undoStack.removeFirst();
    undoStack.addLast(new UndoEntry(true, text));
  }

  void recordDelete(String text) {
    if (text == null || text.isEmpty()) return;
    if (undoStack.size() >= MAX_UNDO) undoStack.removeFirst();
    undoStack.addLast(new UndoEntry(false, text));
  }

  UndoEntry popUndo() {
    return undoStack.pollLast();
  }

  boolean canUndo() {
    return !undoStack.isEmpty();
  }

  void clearUndo() {
    undoStack.clear();
  }

  static boolean isSensitive(ClipDescription desc) {
    if (desc == null) return false;
    if (Build.VERSION.SDK_INT >= 33) {
      PersistableBundle extras = desc.getExtras();
      if (extras != null && extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) return true;
    }
    return false;
  }

  static String readLatest(Context c, int maxAgeMinutes) {
    ClipSnapshot snap = snapshot(c, maxAgeMinutes);
    return snap == null ? null : snap.text;
  }

  static final class ClipSnapshot {
    final String text;
    final String sig;
    ClipSnapshot(String text, String sig) {
      this.text = text;
      this.sig = sig;
    }
  }

  static ClipSnapshot snapshot(Context c, int maxAgeMinutes) {
    try {
      ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
      if (cm == null || !cm.hasPrimaryClip()) return null;
      ClipData clip = cm.getPrimaryClip();
      if (clip == null || clip.getItemCount() == 0) return null;
      ClipDescription desc = clip.getDescription();
      if (isSensitive(desc)) return null;
      long ts = desc != null ? desc.getTimestamp() : 0L;
      if (maxAgeMinutes > 0 && ts > 0) {
        long ageMs = System.currentTimeMillis() - ts;
        if (ageMs > maxAgeMinutes * 60_000L) return null;
      }
      CharSequence t = clip.getItemAt(0).coerceToText(c);
      if (t == null) return null;
      String s = t.toString().trim();
      if (s.isEmpty()) return null;
      String sig = ts + ":" + s.hashCode() + ":" + s.length();
      return new ClipSnapshot(s, sig);
    } catch (RuntimeException ignored) {
      return null;
    }
  }

  static ClipSnapshot readUnconsumed(Context c, int maxAgeMinutes) {
    ClipSnapshot snap = snapshot(c, maxAgeMinutes);
    if (snap == null) return null;
    String consumed = ModelStore.saved(c, "clip_consumed_sig", "");
    return snap.sig.equals(consumed) ? null : snap;
  }

  static void markConsumed(Context c, String sig) {
    if (sig != null && !sig.isEmpty()) {
      c.getSharedPreferences("amin", 0).edit().putString("clip_consumed_sig", sig).apply();
    }
  }

  static void markCurrentConsumed(Context c) {
    ClipSnapshot snap = snapshot(c, 0);
    if (snap != null) markConsumed(c, snap.sig);
  }

  static List<Entity> extractEntities(String raw) {
    List<Entity> out = new ArrayList<Entity>();
    if (raw == null || raw.isEmpty() || raw.length() > 2000) return out;
    Matcher url = URL_RE.matcher(raw);
    while (url.find() && out.size() < 4) addUnique(out, "url", url.group());
    Matcher email = EMAIL_RE.matcher(raw);
    while (email.find() && out.size() < 4) addUnique(out, "email", email.group());
    Matcher phone = PHONE_RE.matcher(raw);
    while (phone.find() && out.size() < 4) {
      String p = phone.group().trim();
      int digits = 0;
      for (int i = 0; i < p.length(); i++) if (Character.isDigit(p.charAt(i))) digits++;
      if (digits >= 7 && digits <= 15) addUnique(out, "phone", p);
    }
    Matcher otp = OTP_RE.matcher(raw);
    while (otp.find() && out.size() < 4) {
      String code = otp.group(1);
      // Avoid extracting parts of an already extracted phone number
      boolean inside = false;
      for (Entity e : out) if (e.value.contains(code)) { inside = true; break; }
      if (!inside) addUnique(out, "otp", code);
    }
    return out;
  }

  private static void addUnique(List<Entity> list, String kind, String value) {
    for (Entity e : list) if (e.value.equals(value)) return;
    list.add(new Entity(kind, value));
  }

  static String chipLabel(String s, int maxChars) {
    String clean = s.replace('\n', ' ').replace('\r', ' ').trim();
    if (clean.length() <= maxChars) return clean;
    return clean.substring(0, maxChars - 1) + "…";
  }
}
