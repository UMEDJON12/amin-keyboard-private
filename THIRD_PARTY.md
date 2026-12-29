# Components

Amin Keyboard Java code and JNI bridge are provided under GPL-3.0-or-later. The complete corresponding source is included in this archive.

TinyASR is by dkaraush and contributors, distributed by TelegramMessenger. Its source, README and GPL license are included under native/tinyasr. The four Android libraries are built from the included source with the C API feature. For 0.6.0 ARMv7 uses the portable path unless NEON is enabled at compile time. The modified conditional compilation is marked in src/kernels.rs and src/lid/gemm.rs. The bundled source snapshot is the same snapshot used to build the included static library before linking the JNI bridge. The model format and C API version of this snapshot are 10. Native code is based on the open-source project and does not contain proprietary code taken from the Diktovka APK.

Upstream project is https://github.com/dkaraush/tinyasr.
Model repository is https://huggingface.co/TelegramMessenger/TinyASR.
The model revision is pinned to 7a22af6ecb5b28aab96afb92be6b528b079a4d7d. Download file sizes and SHA-256 values are in VoiceCatalog.java (used by ModelStore.java). Model files are not included in the APK or source archive.

TinyASR includes Silero VAD support. The VAD model is downloaded separately as a shared dependency from the same upstream repository. See the upstream model repository for the model attribution and terms.

Apple sound effects are separate data assets extracted from the user-provided iOS27-Sounds-Originals.zip. They are not relicensed under the code license. The exact original notice is included in assets/licenses/Apple-sounds-notice.txt. The source archive provides no license to use these Apple assets. That notice must accompany the assets. The sound effects can be disabled or replaced with separately licensed files.

No PixelBoard code, UI resources, Google application binaries, or proprietary Diktovka code are included in this app. The independently written interface uses Android framework widgets. The launcher icon is an original vector drawing of the letter A.

Rust standard library notices are included as Rust-LICENSE-MIT.txt and Rust-LICENSE-APACHE.txt. The Silero VAD MIT notice is included as Silero-VAD-MIT.txt.
