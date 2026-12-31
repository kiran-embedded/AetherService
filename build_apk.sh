#!/usr/bin/env bash
set -eo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${HOME}/Android/Sdk}}"
[ ! -d "${SDK_DIR}" ] && SDK_DIR="/home/kirancybergrid/Android/Sdk"
BUILD_TOOLS="${SDK_DIR}/build-tools/34.0.0"
PLATFORM_JAR="${SDK_DIR}/platforms/android-34/android.jar"
SIGN_DIR="${AETHER_SIGN_DIR:-${HOME}/.aether-signing}"
if [ -z "${AETHER_KEYSTORE:-}" ] && [ -f "${SIGN_DIR}/release.keystore" ] && [ -f "${SIGN_DIR}/pass.txt" ]; then
    AETHER_KEYSTORE="${SIGN_DIR}/release.keystore"
    AETHER_KEYSTORE_PASS="$(cat "${SIGN_DIR}/pass.txt")"
    AETHER_KEY_ALIAS="${AETHER_KEY_ALIAS:-aether}"
fi
DEBUG_KEYSTORE="${ROOT_DIR}/packaging/aether_fpsmeter/debug.keystore"
if [ -n "${AETHER_KEYSTORE:-}" ] && [ -f "${AETHER_KEYSTORE}" ]; then
    KEYSTORE="${AETHER_KEYSTORE}"
    KEYSTORE_PASS="${AETHER_KEYSTORE_PASS:-android}"
    KEY_ALIAS="${AETHER_KEY_ALIAS:-aether}"
else
    KEYSTORE="${DEBUG_KEYSTORE}"
    KEYSTORE_PASS="android"
    KEY_ALIAS="androiddebugkey"
fi
SIGN_LINEAGE="${AETHER_SIGN_LINEAGE:-${SIGN_DIR}/lineage_debug_to_release}"

AAPT2="${BUILD_TOOLS}/aapt2"
D8="${BUILD_TOOLS}/d8"
ZIPALIGN="${BUILD_TOOLS}/zipalign"
APKSIGNER="${BUILD_TOOLS}/apksigner"

BUILD_DIR="${SCRIPT_DIR}/build"
GEN_DIR="${BUILD_DIR}/gen"
CLASSES_DIR="${BUILD_DIR}/classes"
RES_ZIP="${BUILD_DIR}/compiled_res.zip"
OUTPUT_APK="${SCRIPT_DIR}/AetherEngineCore.apk"

echo "[aether-apk] Compiling Headless AETHER Engine Android Service with QS Tiles..."
rm -rf "${BUILD_DIR}"
mkdir -p "${CLASSES_DIR}" "${GEN_DIR}/com/aether/service"

# 1. Compile Vector Drawables and String Resources
"${AAPT2}" compile --dir "${SCRIPT_DIR}/res" -o "${RES_ZIP}"

# 2. Link Resources & Generate R.java
"${AAPT2}" link -o "${BUILD_DIR}/unaligned.apk" \
    -I "${PLATFORM_JAR}" \
    --manifest "${SCRIPT_DIR}/AndroidManifest.xml" \
    "${RES_ZIP}" \
    --java "${GEN_DIR}"

# 3. Compile Java Source Files (including generated R.java)
javac -cp "${PLATFORM_JAR}" \
    -d "${CLASSES_DIR}" \
    "${SCRIPT_DIR}/src/com/aether/service/"*.java \
    "${GEN_DIR}/com/aether/service/"*.java

# 4. DEX Conversion
"${D8}" --lib "${PLATFORM_JAR}" \
    --output "${BUILD_DIR}/" \
    "${CLASSES_DIR}/com/aether/service/"*.class

# 5. Inject classes.dex into package
(cd "${BUILD_DIR}" && zip -q -u unaligned.apk classes.dex)

# 5. Zipalign (4-byte boundary)
"${ZIPALIGN}" -p -f 4 "${BUILD_DIR}/unaligned.apk" "${OUTPUT_APK}"

# 6. Cryptographic Signing (v1 + v2 + v3 scheme)
if [ -f "${SIGN_LINEAGE}" ] && [ "${KEYSTORE}" != "${DEBUG_KEYSTORE}" ] && [ -f "${DEBUG_KEYSTORE}" ]; then
    "${APKSIGNER}" sign --ks "${DEBUG_KEYSTORE}" --ks-pass pass:android --ks-key-alias androiddebugkey \
        --next-signer --ks "${KEYSTORE}" --ks-pass "pass:${KEYSTORE_PASS}" --ks-key-alias "${KEY_ALIAS}" \
        --lineage "${SIGN_LINEAGE}" \
        --v1-signing-enabled false --v2-signing-enabled true \
        --v3-signing-enabled true --v4-signing-enabled false \
        --rotation-min-sdk-version 28 \
        "${OUTPUT_APK}"
else
    "${APKSIGNER}" sign --ks "${KEYSTORE}" \
        --ks-pass "pass:${KEYSTORE_PASS}" \
        --ks-key-alias "${KEY_ALIAS}" \
        --v1-signing-enabled false --v2-signing-enabled true \
        --v3-signing-enabled false --v4-signing-enabled false \
        "${OUTPUT_APK}"
fi

"${APKSIGNER}" verify "${OUTPUT_APK}"

ROOT_DIR="$(cd "${SCRIPT_DIR}/../.." && pwd)"
if [ -d "${ROOT_DIR}/packaging/anykernel3/tools" ]; then
    # AetherService.apk only (no duplicate AetherEngineCore.apk)
    cp -f "${OUTPUT_APK}" "${ROOT_DIR}/packaging/anykernel3/tools/AetherService.apk"
    chmod 0644 "${ROOT_DIR}/packaging/anykernel3/tools/AetherService.apk"
    echo "[aether-apk] Synchronized to packaging/anykernel3/tools/AetherService.apk"
fi

echo "[aether-apk] Successfully generated headless APK: $(ls -lh "${OUTPUT_APK}" | awk '{print $9, "(" $5 ")"}')"
