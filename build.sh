#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK_DIR="/opt/android-sdk"
BUILD_TOOLS="$SDK_DIR/build-tools/35.0.0"
PLATFORM_JAR="$SDK_DIR/platforms/android-35/android.jar"

SRC_DIR="$PROJECT_DIR/app/src/main"
BUILD_DIR="$PROJECT_DIR/build"
RES_DIR="$SRC_DIR/res"
MANIFEST="$SRC_DIR/AndroidManifest.xml"
JAVA_DIR="$SRC_DIR/java"
OUT_APK="$PROJECT_DIR/PrivacyDisplay-SitarAlkhususiya.apk"
KEYSTORE="$PROJECT_DIR/debug.keystore"

echo "==> Cleaning build directory..."
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/compiled_res" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex"

echo "==> 1/6 Compiling resources with aapt2..."
"$BUILD_TOOLS/aapt2" compile --dir "$RES_DIR" -o "$BUILD_DIR/compiled_res.zip"

echo "==> 2/6 Linking resources and generating R.java..."
"$BUILD_TOOLS/aapt2" link \
    -o "$BUILD_DIR/base.apk" \
    -I "$PLATFORM_JAR" \
    --manifest "$MANIFEST" \
    --java "$BUILD_DIR/gen" \
    --auto-add-overlay \
    "$BUILD_DIR/compiled_res.zip"

echo "==> 3/6 Compiling Java sources (Java 11 bytecode for Android API 26+)..."
mapfile -t JAVA_FILES < <(find "$JAVA_DIR" "$BUILD_DIR/gen" -name "*.java" | sort)
javac \
    --release 11 \
    -Xlint:deprecation \
    -classpath "$PLATFORM_JAR" \
    -d "$BUILD_DIR/classes" \
    "${JAVA_FILES[@]}"

echo "==> 4/6 Converting bytecode to DEX with d8..."
mapfile -t CLASS_FILES < <(find "$BUILD_DIR/classes" -name "*.class" | sort)
"$BUILD_TOOLS/d8" \
    --min-api 26 \
    --lib "$PLATFORM_JAR" \
    --output "$BUILD_DIR/dex" \
    "${CLASS_FILES[@]}"

echo "==> 5/6 Packaging classes.dex & aligning APK..."
cp "$BUILD_DIR/base.apk" "$BUILD_DIR/unsigned.apk"
(
    cd "$BUILD_DIR/dex"
    zip -qj "$BUILD_DIR/unsigned.apk" classes.dex
)
"$BUILD_TOOLS/zipalign" -f -p 4 "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/aligned.apk"

echo "==> 6/6 Signing APK (v1 + v2 + v3)..."
if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair \
        -v \
        -keystore "$KEYSTORE" \
        -storepass android \
        -keypass android \
        -alias privacydisplay \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -dname "CN=Privacy Display, O=Local Build, C=IQ" >/dev/null 2>&1
fi

"$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" \
    --ks-pass pass:android \
    --key-pass pass:android \
    --ks-key-alias privacydisplay \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --v3-signing-enabled true \
    --out "$OUT_APK" \
    "$BUILD_DIR/aligned.apk"

echo "==> Verifying APK signature and metadata..."
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$OUT_APK"
echo "--- BADGING ---"
"$BUILD_TOOLS/aapt2" dump badging "$OUT_APK" | head -n 25
echo "--- SIZE ---"
ls -lh "$OUT_APK"
