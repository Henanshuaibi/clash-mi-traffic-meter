#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="${SDK_DIR}/build-tools/35.0.0"
PLATFORM_JAR="${SDK_DIR}/platforms/android-35/android.jar"

BUILD_DIR="${PROJECT_DIR}/build"
GEN_DIR="${BUILD_DIR}/gen"
CLS_DIR="${BUILD_DIR}/classes"
DEX_DIR="${BUILD_DIR}/dex"
RES_ZIP="${BUILD_DIR}/res.zip"
UNSIGNED_APK="${BUILD_DIR}/unsigned.apk"
ALIGNED_APK="${BUILD_DIR}/aligned.apk"
KEYSTORE="${BUILD_DIR}/debug.keystore"
OUT_APK="${PROJECT_DIR}/ClashMiTrafficMeter.apk"

rm -rf "${BUILD_DIR}"
mkdir -p "${GEN_DIR}" "${CLS_DIR}" "${DEX_DIR}"

echo "[1/6] Compiling resources with aapt2..."
"${BUILD_TOOLS}/aapt2" compile --dir "${PROJECT_DIR}/res" -o "${RES_ZIP}"

echo "[2/6] Linking APK and generating R.java..."
"${BUILD_TOOLS}/aapt2" link \
  -I "${PLATFORM_JAR}" \
  --manifest "${PROJECT_DIR}/AndroidManifest.xml" \
  --java "${GEN_DIR}" \
  -o "${UNSIGNED_APK}" \
  "${RES_ZIP}"

echo "[3/6] Compiling Java sources..."
mapfile -t JAVA_FILES < <(find "${PROJECT_DIR}/src" "${GEN_DIR}" -name '*.java' | sort)
javac \
  --release 11 \
  -encoding UTF-8 \
  -cp "${PLATFORM_JAR}" \
  -d "${CLS_DIR}" \
  "${JAVA_FILES[@]}"

echo "[4/6] Converting bytecode to DEX with d8..."
mapfile -t CLASS_FILES < <(find "${CLS_DIR}" -name '*.class' | sort)
"${BUILD_TOOLS}/d8" \
  --release \
  --min-api 26 \
  --lib "${PLATFORM_JAR}" \
  --output "${DEX_DIR}" \
  "${CLASS_FILES[@]}"

echo "[5/6] Packaging classes.dex and aligning APK..."
(cd "${DEX_DIR}" && zip -q -u "${UNSIGNED_APK}" classes.dex)
"${BUILD_TOOLS}/zipalign" -f -p 4 "${UNSIGNED_APK}" "${ALIGNED_APK}"

echo "[6/6] Signing APK (v1 + v2 + v3)..."
keytool -genkeypair -noprompt \
  -keystore "${KEYSTORE}" \
  -storepass android \
  -keypass android \
  -alias androiddebugkey \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=ClashMiTrafficMeter,O=Local,C=CN" >/dev/null 2>&1

"${BUILD_TOOLS}/apksigner" sign \
  --ks "${KEYSTORE}" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "${OUT_APK}" \
  "${ALIGNED_APK}"

"${BUILD_TOOLS}/apksigner" verify --print-certs "${OUT_APK}"
ls -lh "${OUT_APK}"
echo "SUCCESS: ${OUT_APK}"
