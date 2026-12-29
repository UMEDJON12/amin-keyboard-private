#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_DEPS:=../deps}"
if [ -z "${JAVA_HOME:-}" ]; then
 if [ -x "$ANDROID_DEPS/jdk/usr/lib/jvm/java-21-openjdk-amd64/bin/javac" ]; then
  JAVA_HOME="$ANDROID_DEPS/jdk/usr/lib/jvm/java-21-openjdk-amd64"
 elif command -v javac >/dev/null 2>&1; then
  JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
 elif [ -n "${ECJ_JAR:-}" ]; then
  JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
 else
  echo "Set JAVA_HOME to a JDK 21 directory or ECJ_JAR to an Eclipse compiler jar." >&2
  exit 1
 fi
fi
export JAVA_HOME
if [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -z "${BUILD_TOOLS:-}" ]; then
 BUILD_TOOLS="$ANDROID_SDK_ROOT/build-tools/35.0.0"
 ANDROID_JAR="${ANDROID_JAR:-$ANDROID_SDK_ROOT/platforms/android-35/android.jar}"
 R8_JAR="${R8_JAR:-$BUILD_TOOLS/lib/d8.jar}"
fi
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_DEPS/android-15}"
ANDROID_JAR="${ANDROID_JAR:-$ANDROID_DEPS/android-35/android.jar}"
R8_JAR="${R8_JAR:-$BUILD_TOOLS/lib/d8.jar}"
export PATH="$JAVA_HOME/bin:$PATH"
mkdir -p outputs/classes outputs/dex
if [ -n "${ECJ_JAR:-}" ]; then
 java -jar "$ECJ_JAR" -8 -encoding UTF-8 -bootclasspath "$BUILD_TOOLS/core-lambda-stubs.jar:$ANDROID_JAR" -d outputs/classes java/com/amin/keyboard/*.java
else
 "$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$BUILD_TOOLS/core-lambda-stubs.jar:$ANDROID_JAR" -d outputs/classes java/com/amin/keyboard/*.java
fi
python3 - <<'JAR'
import pathlib,zipfile
with zipfile.ZipFile('outputs/code.jar','w') as z:
 for p in pathlib.Path('outputs/classes').rglob('*.class'):z.write(p,str(p.relative_to('outputs/classes')))
JAR
java -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 26 --lib "$ANDROID_JAR" --output outputs/dex outputs/code.jar
"$BUILD_TOOLS/aapt2" compile --dir res -o outputs/resources.zip
"$BUILD_TOOLS/aapt2" link -o outputs/base.apk --manifest AndroidManifest.xml -I "$ANDROID_JAR" --min-sdk-version 26 --target-sdk-version 35 --auto-add-overlay -A assets outputs/resources.zip
python3 package.py
"$BUILD_TOOLS/zipalign" -P 16 -f -v 4 outputs/unsigned.apk outputs/aligned.apk > outputs/alignment.txt
if [ -z "${AMIN_KEYSTORE:-}" ]; then
 echo "Unsigned aligned APK is ready. Set AMIN_KEYSTORE and AMIN_KEY_PASSWORD to sign."
 exit 0
fi
KEY_ALIAS="${AMIN_KEY_ALIAS:-amin}"
"$BUILD_TOOLS/apksigner" sign --ks "$AMIN_KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:AMIN_KEY_PASSWORD --key-pass env:AMIN_KEY_PASSWORD --out outputs/Amin-Keyboard-0.17.0-universal.apk outputs/aligned.apk
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs outputs/Amin-Keyboard-0.17.0-universal.apk > outputs/signature.txt
