package com.amin.keyboard;

import java.nio.*;
import java.nio.file.*;
import java.util.*;

public final class VoiceTest {
  static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
  static short[] tone(int samples, int amplitude) {
    short[] a = new short[samples];
    for (int i = 0; i < samples; i++) a[i] = (short)(amplitude * Math.sin(2 * Math.PI * 230 * i / 16000));
    return a;
  }
  public static void main(String[] args) throws Exception {
    Set<String> names = new HashSet<String>();
    for (int i = 1; i < VoiceCatalog.CODES.length; i++) {
      String c = VoiceCatalog.CODES[i];
      check(names.add(c), "duplicate language");
      check(!c.equals("uk"), "excluded language exposed");
      check(VoiceCatalog.model(c) != VoiceCatalog.VAD, "language mapped to VAD");
      check(VoiceCatalog.name(c).length() > 0, "missing accessible name");
      check(VoiceCatalog.resolve(c, "tg").equals(c), "explicit selection overridden");
    }
    check(names.size() == 11, "10 languages plus Uzbek script variant");
    check(VoiceCatalog.resolve("keyboard", "ru").equals("ru"), "keyboard language");
    check(VoiceCatalog.resolve("fa", "ru").equals("fa"), "separate voice language");
    check(VoiceCatalog.resolve("uk", "en").equals("tg"), "unknown language fallback");
    check(VoiceCatalog.model("uz-Latn") == VoiceCatalog.model("uz-Cyrl"), "Uzbek duplicate pack");
    check(VoiceCatalog.model("kk") == VoiceCatalog.model("ky"), "Kazakh/Kyrgyz duplicate pack");
    check(VoiceCatalog.model("tr") == VoiceCatalog.model("az"), "Turkish/Azeri duplicate pack");
    for (int i = 0; i < VoiceCatalog.MODEL_IDS.length; i++) {
      check(VoiceCatalog.HASHES[i].matches("[0-9a-f]{64}"), "model hash");
      check(VoiceCatalog.SIZES[i] > 1000, "model size");
    }
    short[] speech = tone(6400, 1400), quiet = new short[16000];
    for (int pause : new int[] {2, 3, 5}) {
      VoiceEndpoint e = new VoiceEndpoint(pause);
      check(!e.accept(speech, speech.length) && e.heardSound(), "speech onset");
      short[] before = new short[pause * 16000 - 1];
      check(!e.accept(before, before.length), "stopped before selected pause");
      check(e.accept(new short[1], 1), "did not stop at selected pause");
      e = new VoiceEndpoint(pause);
      check(!e.accept(speech, speech.length), "speech onset 2");
      check(!e.accept(quiet, quiet.length), "short pause");
      check(!e.accept(speech, speech.length), "speech resume");
      check(!e.accept(before, before.length), "pause not reset by speech");
      check(e.accept(new short[1], 1), "resumed speech pause");
    }
    VoiceEndpoint e = new VoiceEndpoint(3);
    short[] nine = new short[160000 - 1];
    check(!e.accept(nine, nine.length), "no-speech timeout early");
    check(e.accept(new short[1], 1) && !e.heardSound(), "10-second no-speech timeout");
    e = new VoiceEndpoint(0);
    for (int i = 0; i < 60; i++) check(!e.accept(quiet, quiet.length), "manual mode ended");
    e = new VoiceEndpoint(2);
    short[] dc = new short[8000]; Arrays.fill(dc, (short) 1000);
    check(!e.accept(dc, dc.length) && !e.heardSound(), "DC offset treated as speech");
    VoiceBuffer q = new VoiceBuffer();
    short[] a = {1, 2, 3}; q.add(a, a.length); a[0] = 9;
    check(q.take()[0] == 1, "capture buffer was not copied");
    q.add(new short[] {4}, 1); q.close(null);
    check(!q.drained() && q.take()[0] == 4 && q.drained(), "tail lost at stop");
    q = new VoiceBuffer(); for (int i = 0; i < 100; i++) q.add(a, 3);
    boolean overflow = false;
    try { q.add(a, 3); } catch (IllegalStateException expected) { overflow = true; }
    check(overflow, "capture overflow silently lost audio");
    q = new VoiceBuffer(); Exception failure = new Exception("test"); q.close(failure);
    check(q.drained() && q.failure() == failure, "capture error lost");
    if (args.length > 0) {
      byte[] raw = Files.readAllBytes(Paths.get(args[0]));
      short[] pcm = new short[raw.length / 2];
      ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
      e = new VoiceEndpoint(5);
      check(!e.accept(pcm, pcm.length) && e.heardSound(), "Tajik speech stopped early");
      check(e.accept(new short[80000], 80000), "Tajik speech trailing silence");
    }
    System.out.println("PASS: catalog, language mapping, 2/3/5-second pauses, resume, manual mode, no-speech, DC offset, PCM tail and overflow, real Tajik sample");
  }
}
