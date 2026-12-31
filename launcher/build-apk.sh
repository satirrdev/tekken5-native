#!/usr/bin/env bash
# Build the Tekken 5 Native shell + ARMSX2 core APK v0.8 (one command: ./build-apk.sh)
# Build method follows the PES6 launcher proven on this machine:
# aapt2 compile/link + javac + d8 + zipalign + apksigner, no Gradle.
# Toolchain is looked up in ../../pes6-native/toolchain (JDK 17, build-tools 34,
# platform 34); override with TEKKEN5_TOOLCHAIN.
#
# Output: defaults to ../tekken5-native-launcher-v0.8.apk and never overwrites
# the v0.1-v0.7 APKs. An explicit output path can be passed as $1, e.g.
#   ./build-apk.sh ../tekken5-native-launcher-v0.8.apk
#   ./build-apk.sh build/launcher-v08-test.apk   (test build, clearly named)
# A path ending in v0.1.apk-v0.7.apk is refused to protect the
# earlier deliverables.
#
# ARMSX2 core slot (stage 8): the previous in-house engine is
# discarded by user decision and must NEVER be packaged again (no
# libtekken5runtime.so, no fallback). If the ARMSX2 core library
# exists at ../armsx2-core/libarmsx2core.so (integration worker
# output; override with TEKKEN5_CORE_SO), it is packaged into
# lib/arm64-v8a/ (arm64-v8a only). Otherwise this builds a SHELL-ONLY
# APK with a loud warning: Play will honestly show "ARMSX2 core not
# installed in this shell build yet". Repackage by re-running this
# script once the proven core .so is available. Any extra core
# libraries/assets the core needs are the integration worker's to
# add here, together with its GPL license texts.
set -euo pipefail
cd "$(dirname "$0")"
TC="${TEKKEN5_TOOLCHAIN:-$PWD/../../pes6-native/toolchain}"
export JAVA_HOME="${JAVA_HOME:-$TC/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$TC/sdk/build-tools/34.0.0"
ANDROID_JAR="$TC/sdk/platforms/android-34/android.jar"
CORE_SO="${TEKKEN5_CORE_SO:-$PWD/../armsx2-core/libarmsx2core.so}"
OUT_APK="${1:-$PWD/../tekken5-native-launcher-v0.8.apk}"
case "$OUT_APK" in
  *v0.1.apk|*v0.2.apk|*v0.3.apk|*v0.4.apk|*v0.5.apk|*v0.6.apk|*v0.7.apk)
    echo "ERROR: refusing to overwrite an earlier deliverable APK: $OUT_APK" >&2
    echo "Use the v0.8 output name instead: ../tekken5-native-launcher-v0.8.apk" >&2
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
# Never package the discarded engine, even if a stale .so is around.
rm -rf "$OUT/lib"
if [ -f "$CORE_SO" ]; then
  echo "== ARMSX2 core: $CORE_SO =="
  file "$CORE_SO" || true
  mkdir -p "$OUT/lib/arm64-v8a"
  cp "$CORE_SO" "$OUT/lib/arm64-v8a/libarmsx2core.so"
  (cd "$OUT" && zip -q -0 app.apk lib/arm64-v8a/libarmsx2core.so)  # .so stored, page-aligned
else
  echo "!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!"
  echo "WARNING: ARMSX2 CORE NOT FOUND AT $CORE_SO"
  echo "Building a SHELL-ONLY APK (no core, no old engine, no fake .so)."
  echo "Play will show: ARMSX2 core not installed in this shell build yet."
  echo "Once the integration worker proves the core build, repackage"
  echo "with: TEKKEN5_CORE_SO=/path/to/libarmsx2core.so ./build-apk.sh"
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
# Redirect before head: piping straight into head can SIGPIPE (exit 141)
# under `set -o pipefail` after the APK is already packaged and signed.
"$BT/apksigner" verify --verbose "$OUT_APK" > "$OUT/apksigner-verify.txt"
head -5 "$OUT/apksigner-verify.txt"
"$BT/aapt2" dump badging "$OUT_APK" > "$OUT/badging.txt"
head -8 "$OUT/badging.txt"
ls -lh "$OUT_APK"
echo "OK: $OUT_APK"
