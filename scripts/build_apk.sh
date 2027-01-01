#!/usr/bin/env bash
# Сборка APK Cargo Business Simulator без Android Studio: aapt2 + javac + d8 + zipalign + apksigner.
# Все ассеты (.cbt-модели, атлас деревьев) генерируются процедурно скриптом scripts/build_assets.py.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
if [ ! -d "$SDK" ]; then
  echo "Android SDK not found (ANDROID_HOME=$SDK)"
  exit 1
fi
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
PLATFORM="$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)"
JAR="$PLATFORM/android.jar"
OUT="$ROOT/build"
SO64="${SO64_PATH:-$ROOT/core/target/aarch64-linux-android/release/libcbs.so}"
SO32="${SO32_PATH:-$ROOT/core/target/armv7-linux-androideabi/release/libcbs.so}"
APK_NAME="cargo-business-simulator.apk"
VERSION_NAME="${VERSION_NAME:-0.5.0}"

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/stage/lib/arm64-v8a" "$OUT/stage/lib/armeabi-v7a" "$OUT/stage/assets"

echo "build-tools: $BT"
echo "platform:    $PLATFORM"

HAVE_SO=0
if [ -f "$SO64" ]; then
  cp "$SO64" "$OUT/stage/lib/arm64-v8a/libcbs.so"
  HAVE_SO=1
  ls -l "$SO64"
fi
if [ -f "$SO32" ]; then
  cp "$SO32" "$OUT/stage/lib/armeabi-v7a/libcbs.so"
  HAVE_SO=1
  ls -l "$SO32"
fi
if [ "$HAVE_SO" -eq 0 ]; then
  echo "No libcbs.so built for any ABI"
  exit 1
fi

# процедурные модели: машина, колёса, грузы, спортбайк, дерево и палитра-атлас
python3 scripts/build_assets.py "$OUT/stage/assets"
ls -l "$OUT/stage/assets/"

"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" \
  --manifest "$ROOT/android/AndroidManifest.xml" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 2 --version-name "$VERSION_NAME"

find "$ROOT/android/src" -name '*.java' > "$OUT/sources.list"
javac -encoding UTF-8 -nowarn -source 8 -target 8 -classpath "$JAR" -d "$OUT/classes" @"$OUT/sources.list"

find "$OUT/classes" -name '*.class' > "$OUT/classes.list"
"$BT/d8" --release --min-api 26 --lib "$JAR" --output "$OUT/dex" $(cat "$OUT/classes.list")

cp "$OUT/dex/classes.dex" "$OUT/stage/classes.dex"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
( cd "$OUT/stage" && zip -q -r -X "$OUT/unsigned.apk" . )

"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KS="$OUT/debug.keystore"
if [ -f "$ROOT/android/debug.keystore.b64" ]; then
  base64 -d "$ROOT/android/debug.keystore.b64" > "$KS"
else
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi

"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/$APK_NAME" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/$APK_NAME" | head -3
ls -l "$OUT/$APK_NAME"
