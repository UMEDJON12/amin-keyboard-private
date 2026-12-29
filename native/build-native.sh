#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to an Android NDK r27c or newer directory}"
tools="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
build_abi() {
  local abi="$1" target="$2" compiler="$3"
  local flags=()
  if [[ "$abi" == armeabi-v7a ]]; then flags=(-mfpu=vfpv3-d16); fi
  cargo build --locked --offline --manifest-path tinyasr/Cargo.toml --target "$target" --release --features c-api
  mkdir -p "../lib/$abi"
  "$tools/${compiler}26-clang" "${flags[@]}" -shared -fPIC -O2 -Wl,-soname,libamin_asr.so -Wl,-z,defs -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -Wl,--exclude-libs,ALL -I . -o "../lib/$abi/libamin_asr.so" amin_asr.c "tinyasr/target/$target/release/libtinyasr.a" -lm -ldl -llog
  "$tools/llvm-strip" --strip-unneeded "../lib/$abi/libamin_asr.so"
}
build_abi armeabi-v7a armv7-linux-androideabi armv7a-linux-androideabi
build_abi x86 i686-linux-android i686-linux-android
build_abi x86_64 x86_64-linux-android x86_64-linux-android
build_abi arm64-v8a aarch64-linux-android aarch64-linux-android
