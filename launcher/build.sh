#!/usr/bin/env bash
# Build the Tekken 5 Native launcher+runtime APK v0.2 (one command: ./build-apk.sh)
# Build method follows the PES6 launcher proven on this machine:
# aapt2 compile/link + javac + d8 + zipalign + apksigner, no Gradle.
# Toolchain is looked up in ../../pes6-native/toolchain (JDK 17, build-tools 34,
# platform 34); override with TEKKEN5_TOOLCHAIN.
#
# Output: defaults to ../tekken5-native-launcher-v0.2.apk and never overwrites
# the v0.1 APK. An explicit output path can be passed as $1, e.g.
#   ./build-apk.sh ../tekken5-native-launcher-v0.2.apk
# A path ending in v0.1.apk is refused to protect the stage-1 deliverable.
#
# ARM64 native runtime: if ../runtime-arm64/libtekken5runtime.so exists
# (runtime worker output), it is packaged into lib/arm64-v8a/ inside the APK
# (effective abiFilters: arm64-v8a only); override its location with
# TEKKEN5_RUNTIME_SO. If it does not exist yet, the build still runs WITHOUT
# a fake .so and prints a loud warning; repackage by re-running this script
# once the final .so is available.
set -euo pipefail
cd "$(dirname "$0")"
TC="${TEKKEN5_TOOLCHAIN:-$PWD/../../pes6-native/toolchain}"
export JAVA_HOME="${JAVA_HOME:-$TC/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$TC/sdk/build-tools/34.0.0"
ANDROID_JAR="$TC/sdk/platforms/android-34/android.jar"
RUNTIME_SO="${TEKKEN5_RUNTIME_SO:-$PWD/../runtime-arm64/libtekken5runtime.so}"
OUT_APK="${1:-$PWD/../tekken5-native-launcher-v0.2.apk}"
case "$OUT_APK" in
  *v0.1.apk)
    echo "ERROR: refusing to overwrite the v0.1 APK: $OUT_APK" >&2
    echo "Use the v0.2 output name instead: ../tekken5-native-launcher-v0.2.apk" >&2
    exit 1
    ;;
esac
OUT=build; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/res"
rm -rf "$OUT/classes" "$OUT/gen"; mkdir -p "$OUT/classes" "$OUT/gen"

echo "== aapt2 compile/link =="
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res/res.zip"
"$BT/aapt2" link -o "$OUT/app-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  "$OUT/res/res.zip"
echo "== javac =="
find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"
echo "== d8 =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT" \
  $(find "$OUT/classes" -name '*.class')
echo "== package =="
cp "$OUT/app-unsigned.apk" "$OUT/app.apk"
(cd "$OUT" && zip -q app.apk classes.dex)
if [ -f "$RUNTIME_SO" ]; then
  echo "== native runtime: $RUNTIME_SO =="
  file "$RUNTIME_SO" || true
  mkdir -p "$OUT/lib/arm64-v8a"
  cp "$RUNTIME_SO" "$OUT/lib/arm64-v8a/libtekken5runtime.so"
  (cd "$OUT" && zip -q -0 app.apk lib/arm64-v8a/libtekken5runtime.so)  # .so stored, page-aligned
else
  echo "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!"
  echo "WARNING: $RUNTIME_SO DOES NOT EXIST YET."
  echo "The APK is being built WITHOUT the native runtime (no fake/stub .so)."
  echo "Once the runtime worker is done, repackage with: ./build-apk.sh"
  echo "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!"
fi
"$BT/zipalign" -p -f 4 "$OUT/app.apk" "$OUT/app-aligned.apk"
if [ ! -f "$OUT/debug.keystore" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$OUT/debug.keystore" \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Tekken5 Native Debug,O=satirr,C=ID" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android \
  --key-pass pass:android --out "$OUT_APK" "$OUT/app-aligned.apk"
"$BT/apksigner" verify --verbose "$OUT_APK" | head -5
"$BT/aapt2" dump badging "$OUT_APK" | head -8
ls -lh "$OUT_APK"
echo "OK: $OUT_APK"
