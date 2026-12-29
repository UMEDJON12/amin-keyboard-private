0.15.0 tests

InterfaceRulesTest.java is a plain JVM test for SettingsSections/SelfSpeechRules. DownloadPlanTest.java tests VoiceCatalog/DownloadPlan accounting and persistence encoding. Compile the relevant production classes and tests and run their main methods.

SettingsAndSpeechTest.java (11 tests) NewFeaturesTest.java (11 tests) DesignTest.java (5 tests) and AccessTest.java (71 tests) use Robolectric 4.14.1 and JUnit 4.13.2 on API 28/35. Run mvn -f tests/robolectric/pom.xml test with JDK 21 and Maven. Test runtime downloads are not bundled in the APK. The production build excludes the whole tests directory.

TTS and input connections are simulated. Queue tests execute real ModelStore code with executor barriers and real verified model files; they do not download or validate new model weights. Diagnostics checks include privacy, provider restrictions, save chooser/output copy and share chooser URI grants. No report is sent externally. Physical audio, microphone, pronunciation and real screen readers are untested.

Results for 0.15.0 are in results/. Create build/robo150 under the test working directory for previews. The optional model tests expect the eight unpacked files listed in VoiceCatalog under build/models070 in the same working directory. Supply verified files using their original filenames without .gz. VoiceTest runs separately with the path to a 16 kHz mono PCM16 little-endian test recording as its argument.
