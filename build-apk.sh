#!/usr/bin/env bash
#
# Build the Nova GMS Assistant debug APK.
#
# Usage:
#   ./build-apk.sh            # debug APK
#   ./build-apk.sh release    # release APK (unsigned; you must sign it yourself)
#
# Requirements (NOT included in this repository):
#   - JDK 17+ on PATH (or set JAVA_HOME)
#   - Android SDK platform android-35 + build-tools
#   - Gradle 8.9+ (the script will generate the wrapper for you if `gradle` is present)
#
# This script NEVER downloads or builds anything from third-party sources;
# it only invokes the standard Android Gradle Plugin chain.
set -euo pipefail

MODE="${1:-debug}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$REPO_ROOT/nova-gms-assistant"

echo "==> Project directory: $PROJECT_DIR"

# ── Pre-flight checks ────────────────────────────────────────────────
if [[ -z "${JAVA_HOME:-}" && -z "$(command -v java 2>/dev/null || true)" ]]; then
    echo "ERROR: JDK not found. Export JAVA_HOME or install a JDK 17+ (e.g. Temurin)."
    exit 1
fi
JAVA_VERSION="$(java -version 2>&1 | head -1)"
echo "==> Java: $JAVA_VERSION"

if [[ -z "${ANDROID_HOME:-}" && -z "${ANDROID_SDK_ROOT:-}" ]]; then
    if [[ -n "${LOCAL_ANDROID_HOME:-}" ]]; then
        export ANDROID_HOME="$LOCAL_ANDROID_HOME"
        export ANDROID_SDK_ROOT="$LOCAL_ANDROID_HOME"
    else
        echo "ERROR: ANDROID_HOME / ANDROID_SDK_ROOT not set."
        echo "       Either export ANDROID_HOME=/path/to/sdk, or set LOCAL_ANDROID_HOME in this shell."
        exit 1
    fi
fi
echo "==> Android SDK: ${ANDROID_HOME:-${ANDROID_SDK_ROOT}}"

# ── Gradle ───────────────────────────────────────────────────────────
if [[ -x "$PROJECT_DIR/gradlew" ]]; then
    GRADLE="$PROJECT_DIR/gradlew"
elif command -v gradle >/dev/null 2>&1; then
    GRADLE="gradle"
else
    echo "ERROR: neither gradlew nor gradle found."
    echo "       Install a Gradle 8.9+ distribution (or open the project in Android Studio,"
    echo "       which generates the wrapper), then re-run this script."
    exit 1
fi

# ── Build ────────────────────────────────────────────────────────────
cd "$PROJECT_DIR"

if [[ "$MODE" == "release" ]]; then
    echo "==> Building RELEASE APK (unsigned — sign it yourself with apksigner before distribution)"
    "$GRADLE" :app:assembleRelease --stacktrace
else
    echo "==> Building DEBUG APK"
    "$GRADLE" :app:assembleDebug --stacktrace
fi

# ── Locate output ────────────────────────────────────────────────────
APK=$(find "$PROJECT_DIR/app/build/outputs/apk" -name "*.apk" | sort | head -1)
if [[ -z "$APK" ]]; then
    echo "ERROR: APK not found in app/build/outputs/apk — build failed."
    exit 1
fi

echo
echo "==> APK built: $APK"
sha256sum "$APK"

if [[ "$MODE" == "release" ]]; then
    echo
    echo "NOTE: release APK is unsigned (no signing config in the repo by design)."
    echo "      Sign with your own keystore, e.g.:"
    echo "        ~/Android/Sdk/build-tools/34.0.0/apksigner sign --ks your.keystore --ks-key-alias yourkey $APK"
fi
