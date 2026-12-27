#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
BUILD_DIR="$PROJECT_DIR/build"
SDK="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="$SDK/build-tools/35.0.0"
PLATFORM_JAR="$SDK/platforms/android-35/android.jar"

AAPT2="$BUILD_TOOLS/aapt2"
D8="$BUILD_TOOLS/d8"
ZIPALIGN="$BUILD_TOOLS/zipalign"
APKSIGNER="$BUILD_TOOLS/apksigner"

KEYSTORE="$BUILD_DIR/chroma98-release.jks"
OUT_APK="$BUILD_DIR/Chroma98-OnePlus12.apk"

echo "[1/6] Cleaning build directory..."
rm -rf "$BUILD_DIR/compiled" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex" \
       "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/aligned.apk" "$OUT_APK"
mkdir -p "$BUILD_DIR/compiled" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex"

echo "[2/6] Compiling resources with aapt2..."
"$AAPT2" compile --dir "$PROJECT_DIR/res" -o "$BUILD_DIR/compiled/res.zip"
"$AAPT2" link \
  -I "$PLATFORM_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" \
  --java "$BUILD_DIR/gen" \
  -o "$BUILD_DIR/unsigned.apk" \
  --auto-add-overlay \
  "$BUILD_DIR/compiled/res.zip"

echo "[3/6] Compiling Java sources (target bytecode 11)..."
mapfile -t JAVA_FILES < <(find "$PROJECT_DIR/src" "$BUILD_DIR/gen" -name "*.java" | sort)
javac \
  --release 11 \
  -encoding UTF-8 \
  -Xlint:-deprecation \
  -classpath "$PLATFORM_JAR" \
  -d "$BUILD_DIR/classes" \
  "${JAVA_FILES[@]}"

echo "[4/6] Converting bytecode to DEX with d8..."
mapfile -t CLASS_FILES < <(find "$BUILD_DIR/classes" -name "*.class" | sort)
"$D8" --min-api 26 --lib "$PLATFORM_JAR" --output "$BUILD_DIR/dex" "${CLASS_FILES[@]}"

echo "[5/6] Packaging classes.dex and aligning APK..."
cp "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/with_dex.apk"
(cd "$BUILD_DIR/dex" && zip -q -r "$BUILD_DIR/with_dex.apk" classes.dex)
"$ZIPALIGN" -f -p 4 "$BUILD_DIR/with_dex.apk" "$BUILD_DIR/aligned.apk"
rm -f "$BUILD_DIR/with_dex.apk"

echo "[6/6] Signing APK..."
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass chroma98pass \
    -keypass chroma98pass \
    -alias chroma98 \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Chroma98, O=Chroma98, C=IN" >/dev/null 2>&1
fi

"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias chroma98 \
  --ks-pass pass:chroma98pass \
  --key-pass pass:chroma98pass \
  --out "$OUT_APK" \
  "$BUILD_DIR/aligned.apk"

echo "Built: $OUT_APK ($(du -h "$OUT_APK" | cut -f1))"
