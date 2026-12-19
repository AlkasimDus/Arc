#!/usr/bin/env bash
# Arc APK build ritual for this 1.9 GB / no-swap / JuiceFS workspace.
# Why manual d8 + -x (session 2026-12-16):
#  - AGP's :app:mergeExtDexDebug stalls on JuiceFS FUSE reads (thread parks in
#    request_wait_answer; standalone d8 merges the same inputs in ~11 s).
#    So we merge ourselves into Gradle's exact output dir and exclude the task.
#  - workers.max must stay >= 2 or AGP dex tasks can deadlock on the worker pool.
#  - gradle.properties is stage-1 config (in-process Kotlin, metaspace 384m).
set -euo pipefail

export JAVA_HOME=/home/user/toolchain/jdk-21.0.13.1+2
export ANDROID_HOME=/home/user/Android/Sdk
cd /home/user

# Preflight: platform maintenance can wipe /var/tmp and /tmp (happened
# 2026-12-16); the JuiceFS transform cache is the source of truth and must exist.
TRANSFORMS=/home/user/.gradle/caches/9.9.4/transforms
if [ ! -d "$TRANSFORMS" ] || [ -z "$(ls -A "$TRANSFORMS" 2>/dev/null)" ]; then
  echo "ERROR: transform cache missing/empty at $TRANSFORMS" >&2
  exit 1
fi

BUILD_DIR=/var/tmp/earena-build
MERGE_OUT=$BUILD_DIR/app/intermediates/dex/debug/mergeExtDexDebug
SYNTH=$BUILD_DIR/app/intermediates/global_synthetics_dex/debug/generateDebugGlobalSynthetics/classes.dex
D8=$ANDROID_HOME/build-tools/36.0.0/d8

echo "[1/3] compile + dex-builder (in-process Kotlin, stage-1 heap)"
./gradlew :app:dexBuilderDebug --console=plain --no-daemon

echo "[2/3] manual d8 merge (external libs + global synthetics)"
# Runtime transform set: transforms/<hash>/transformed/<artifact>/classes.dex.
# An artifact can appear under TWO hash dirs (attribute variants) — keep the
# first per artifact name or d8 fails with "defined multiple times".
INPUTS=$(mktemp)
find "$TRANSFORMS" -name classes.dex -path '*/transformed/*' ! -path '*icons-extended*' -printf '%h\n' \
  | awk -F/ '{ art=$NF; if (!(art in seen)) { seen[art]=1; print $0 "/classes.dex" } }' \
  > "$INPUTS"
N=$(wc -l < "$INPUTS")
if [ "$N" -lt 100 ]; then
  echo "ERROR: only $N dex inputs found (expected ~140) — aborting, merge would be incomplete" >&2
  rm -f "$INPUTS"; exit 1
fi
echo "inputs: $N transform dex + synthetics"
[ -f "$SYNTH" ] && echo "$SYNTH" >> "$INPUTS"
rm -rf "$MERGE_OUT"; mkdir -p "$MERGE_OUT"
JAVA_TOOL_OPTIONS="-Xmx900m -XX:+UseSerialGC" \
  "$D8" --debug --min-api 24 --output "$MERGE_OUT" "@$INPUTS"
rm -f "$INPUTS"
echo "merged: $(ls "$MERGE_OUT" | wc -l) dex files, $(du -sh "$MERGE_OUT" | cut -f1)"

echo "[3/3] assemble (merge task excluded; its output is already on disk)"
./gradlew :app:assembleDebug -x :app:mergeExtDexDebug --console=plain --no-daemon

APK=$BUILD_DIR/app/outputs/apk/debug/app-debug.apk
# NOTE: copy to the workspace ROOT — 'dist/' is excluded from Arena workspace
# snapshots, so files there are invisible to the user's file viewer.
mkdir -p /home/user/dist
cp "$APK" /home/user/dist/Arc-0.1.0-debug.apk
cp "$APK" /home/user/Arc-0.1.0-debug.apk
echo "OK -> /home/user/Arc-0.1.0-debug.apk ($(stat -c%s "$APK") bytes)"
