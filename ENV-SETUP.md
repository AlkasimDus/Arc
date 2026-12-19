# Environment setup (Arc / eArena build) — handoff doc

> **Phase-4 status (2026-12-18):** chat suite green **203/203 (30 classes)**, APK 20.2 MB
> built with the manual-d8 ritual below, Phase 4 committed as **`e224104`** — awaiting PO review.

If this session (or a new one) starts on a **fresh sandbox**, re-run these steps.
Measured on 2026-12-17: sandbox = 2 cores / 2 GB RAM / 28 GB disk, platform
baseline ~1 GB, no swap → Gradle must stay lean or the kernel OOM-kills it.

## Why (symptoms this fixes)
- JuiceFS FUSE (/home/user) stalls test workers in D-state → builds wedge for minutes.
- 2 GB RAM: daemon+worker > ~900 MB → kernel OOM kill mid-build (dmesg: "Out of memory: Killed process ... java").

## One-time migration (ext4 targets, ~10–15 min)
```bash
# Gradle user home (deps + transforms): copy modules-2 + wrapper only (rest regenerates)
mkdir -p /var/tmp/gradle-home/caches
tar -C /home/user/.gradle/caches -cf - modules-2 | tar -C /var/tmp/gradle-home/caches -xf -
tar -C /home/user/.gradle -cf - wrapper    | tar -C /var/tmp/gradle-home -xf -

# JDK
mkdir -p /var/tmp/toolchain
tar -C /home/user/toolchain -cf - . | tar -C /var/tmp/toolchain -xf -

# Android SDK (build needs platforms/android-37.2 + build-tools/36.0.0 only)
mkdir -p /var/tmp/android-sdk/platforms
tar -C /home/user/Android/Sdk -cf - build-tools licenses platform-tools \
  | tar -C /var/tmp/android-sdk -xf -
tar -C /home/user/Android/Sdk/platforms -cf - android-37.2 android-36 \
  | tar -C /var/tmp/android-sdk/platforms -xf -

# Robolectric android-all jar
mkdir -p /var/tmp/robolectric-deps
cp /home/user/.m2/repository/org/robolectric/android-all-instrumented/*/android-all-instrumented-*.jar \
   /var/tmp/robolectric-deps/

# Project build copy (keeps gradle project state off FUSE)
mkdir -p /var/tmp/arcproj
cd /home/user && tar -cf - settings.gradle.kts build.gradle.kts gradle.properties \
  local.properties gradle app/src app/build.gradle.kts app/proguard-rules.pro gradlew gradlew.bat \
  | tar -C /var/tmp/arcproj -xf -
```
`local.properties` must contain `sdk.dir=/var/tmp/android-sdk`.

## Standard run recipe (tests)
```bash
export JAVA_HOME=/var/tmp/toolchain/jdk-21.0.13.1+2 \
       ANDROID_HOME=/var/tmp/android-sdk \
       GRADLE_USER_HOME=/var/tmp/gradle-home
cd /var/tmp/arcproj && ./gradlew :app:testDebugUnitTest --console=plain \
  --no-daemon --no-watch-fs --offline --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx320m -XX:MaxMetaspaceSize=192m"
# Full KSP regen (first run after clean): metaspace must be 320m, heap ≤768m.
# APK: assembleDebug with -Xmx768m -XX:MaxMetaspaceSize=320m (dex peak ≈ 870 MB RSS).
```
Sync /home/user edits → /var/tmp/arcproj (`cp` changed files) before each build
from the copy; commits always happen in /home/user.

## Key facts
- Build dir is absolute: `/var/tmp/earena-build` (root build.gradle.kts layout override).
- Tests: 70/70, 13 classes (incl. SupabaseClientCreationTest — crash regression guard).
- APK checks: aapt2 badging = com.arc.app / 'Arc'; okhttp engine in classes13.dex;
  META-INF/services/io.ktor.client.HttpClientEngineContainer present.
- Never `pkill -f` (self-match); kill java by exact pid or `pkill -9 -x java`.
- Desired upgrade: ≥4 GB RAM / ≥4 cores would remove all OOM retries.

## Phase-4 addendum (2026-12-18, validated post-wipe)
- **Serialize gradle invocations**: wait for `pgrep -x java` empty before and after each
  run — two consecutive `--no-daemon` single-use daemons overlap (the exiting one still
  holds ~250 MB) and the box OOM-kills globally.
- **Flag ladder**: fresh KSP/compile → `-Xmx768m -XX:MaxMetaspaceSize=512m`
  (320 m metaspace OOMs on KSP; 192 m fails even an incremental Kotlin recompile → run
  `compileDebugKotlin :app:compileDebugUnitTestKotlin` as its own invocation at 512 m).
  Test-run only (everything compiled) → `-Xmx320m -XX:MaxMetaspaceSize=192m`.
- **`assembleDebug` in one shot OOM-kills at `mergeExtDexDebug`** (daemon ≈1.1 GB RSS)
  → use the build-apk ritual: `:app:dexBuilderDebug` → standalone `d8`
  (`JAVA_TOOL_OPTIONS="-Xmx900m -XX:+UseSerialGC"`, inputs = transform classes.dex from
  `/var/tmp/gradle-home/caches/9.9.4/transforms`, first hash-dir per artifact, ≥100
  required, + global synthetics) → `:app:assembleDebug -x :app:mergeExtDexDebug`.
  The script `scripts/build-apk.sh` has pre-migration hardcoded paths
  (`/home/user/Android/Sdk`, `GRADLE_USER_HOME=/home/user/.gradle`) — use the env
  exports from the standard recipe instead.
- **Supabase v3 RPC**: `supabase.postgrest.rpc(function=…, parameters=…)`; parameters may
  be `mapOf("p_conversation" to id)` or `JsonObject(emptyMap())` — `JsonObjectBuilder.add`
  does not resolve in this kotlinx version.
    - **Backticked Kotlin `fun` names** cannot contain `: . [ ] < >` (JVM method-name rules) —
      e.g. `HH:mm` in a test name fails compilation.

## Auth-interlude addendum (2026-12-18, second recovery cycle)
- **3rd `/var/tmp` wipe** hit mid-auth work — recovery via this file worked again; new
  incremental rule: **transform caches are NOT in the migration recipe** and are expensive
  to rebuild (see below).
- **`mergeExtDexDebug` is a memory black hole on this box** (~1.4 GB RSS: daemon 768M heap
  fully used + 2 dex workers + platform ≈ 2 GB cgroup) — it OOM-kills the sandbox and
  wedges exec for minutes. NEVER run it to completion; run the manual-d8 ritual instead.
- **Restoring the transform cache fast:** the full source is 2.1 GB / 10k dirs (hours over
  JuiceFS). Only the dex-bearing hash-dirs matter for the manual ritual (~126 MB):
  `find $SRC -name classes.dex -path '*/transformed/*' -printf '%h\n' | sed 's#/transformed/.*##' | sort -u`
  → `cd $SRC && tar -cf - -T relpaths | tar -C $DST -xf -` (243 dirs in ~2 min).
  `assembleDebug -x mergeExtDexDebug` never consults the transform registry, so files-only
  restore is enough.
- **Gradle logs to `/var/tmp/*.log` while the box is stressed** — writing build output to
  `/home/user` (JuiceFS) mid-storm wedges the tool's snapshot layer (every command then
  times out even from `cwd=/`). Copy logs to `/home/user` only when healthy.
- **`pkill -f <pattern>` self-matches this shell** (command line contains the pattern) —
  use `pgrep -x tar` / `pkill -9 -x java` (exact name) or explicit pids.
- **Exec wedge recovery recipe:** stop launching heavy commands; probe with tiny builtins
  (`echo X`); kill by exact name; the kernel OOM killer clears runaway JVMs on its own —
  memory returns within a minute or two.
- First test run post-wipe needs a fat daemon for the one-time
  `JavaResCompressionTransform` of robolectric's 164 MB native jar: `-Xmx700m -XX:MaxMetaspaceSize=384m`
  (bible's 320m dies with `Java heap space`); afterwards 320/192 works again.

## Phase-5 Step-2 addendum (2026-12-18, fourth recovery cycle)
- **Daemon metaspace fix:** compile/test daemons die ("daemon disappeared") at the
  gradle.properties 384 m metaspace → pass `-D org.gradle.jvmargs="-Xmx768m
  -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8"` on the gradle command line
  (overrides gradle.properties; proven for ksp/compile/testCompile/assemble).
- **Worker/daemon split:** `JAVA_TOOL_OPTIONS` hits EVERY JVM (client, daemon, workers)
  but command-line -Xmx/-XX win where present → for warm test runs use
  `JAVA_TOOL_OPTIONS="-Xmx320m -XX:MaxMetaspaceSize=192m"` + `-D` jvmargs 768/512 for the
  daemon. First post-wipe test run needs `JAVA_TOOL_OPTIONS=-Xmx700m` for
  JavaResCompressionTransform (164 MB robolectric jar); once it lands in transforms,
  320/192 suffices again.
- **Test results live at** `/var/tmp/earena-build/app/test-results/testDebugUnitTest/*.xml`
  (build root = `/var/tmp/earena-build/app`, NOT `app/build` — python tallies must glob there).
- **FUSE wedge mid-test (2026-12-18):** even `echo` timed out for ~15 min → recovered by
  waiting it out + `gradlew --stop` (stuck daemon), then a clean re-run. Existing rules
  hold: logs to /var/tmp, minimal retry commands, no writes to /home/user mid-storm.
- **manual-d8 ritual re-validated post-4th-wipe:** transforms restore (243 dirs) →
  `:app:dexBuilderDebug` → standalone d8 (140 first-per-artifact inputs + global
  synthetics → 4 dex / 46 MB) → `:app:assembleDebug -x :app:mergeExtDexDebug` →
  19,845,205 B APK. Skipping the d8 step yields a 1.6 MB dex-less APK — run all steps
  in order every time.

## Phase-5 Steps 5–7 addendum (2026-12-19, post-5th-wipe + hostile host)

- **5th `/var/tmp` wipe** (2026-12-19, mid-Step-7) nuked toolchain, gradle-home,
  android-sdk, robolectric-deps, earena-build, logs. Recovery (fastest order):
  1. **`ln -s /home/user/.gradle /var/tmp/gradle-home`** — the 3.4 GB warm cache in
     `~/.gradle` SURVIVES every /var/tmp wipe; wrapper dist + transforms + modules all
     inside. Do this first and most builds need no downloads.
  2. **JDK**: system `java-21-openjdk-amd64` is **JRE-only** (only javac on the box is
     jdk-11) → download Temurin: `github.com/adoptium/temurin21-binaries/releases/
     download/jdk-21.0.13.1+2/OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz`
     → extract to `/var/tmp/toolchain/jdk-21.0.13.1+2` (real dir, not symlink).
  3. **SDK**: cmdline-tools `commandlinetools-linux-13114758_latest.zip` →
     `cmdline-tools/latest`; `yes | sdkmanager --licenses`; install
     `platform-tools platforms;android-37.2 build-tools;36.0.0`.
  4. **Robolectric offline dir**: `robolectric.dependency.dir=/var/tmp/robolectric-deps`
     is hardcoded — fetch
     `android-all-instrumented-14-robolectric-10818077-i7.jar` (151 MB, Maven Central;
     the `-i7` = DefaultSdkProvider PREINSTRUMENTED_VERSION for robolectric 4.18.1,
     SDK34 = build 10818077) into that dir or tests fail offline.
  5. Build dir `/var/tmp/earena-build` regenerates on first gradle run.
- **Daemon multiplication trap (hostile host):** stale daemons + mismatched
  `JAVA_TOOL_OPTIONS` between phases → "18 busy / 2 incompatible daemons", 3 live JVMs,
  host at <100 MB → global OOM. Recovery: `pkill -9 -x java` (frees ~1.4 GB), `rm -rf
  ~/.gradle/daemon/9.9.4`, then ONE consistent env for **all** phases:
  `JAVA_TOOL_OPTIONS="-Xmx320m -XX:+UseSerialGC -XX:MaxMetaspaceSize=192m"` + CLI
  `-D org.gradle.jvmargs="-Xmx560m -XX:MaxMetaspaceSize=400m -Dfile.encoding=UTF-8"`
  (560/400 proven for compile/testCompile/test/assemble — leaner than 768/512 to dodge
  host OOM victims at ~0.94–1.28 GB RSS, `oom_score_adj=100`).
- **Host global-OOM playbook:** `dmesg | grep "Out of memory"` names the victim;
  before any build check `free -m` avail > ~1 GB; if mid-build avail < 100 MB, kill own
  java and wait — exec itself wedges (probes time out, even `echo`).
- **manual-d8 ritual re-validated post-5th-wipe:** (wiped build dir ⇒ mergeExtDexDebug
  output gone ⇒ d8 is MANDATORY again) transforms dex (140 first-per-artifact) +
  global_synthetics → d8 `-Xmx800m` after `--stop` → 4 dex / 47 MB →
  `assembleDebug -x mergeExtDexDebug` → 19,875,807 B APK; without d8 = 1.6 MB dex-less APK.

## 6th-wipe addendum (2026-12-19 afternoon) — HOME-BASED LAYOUT IS NOW CANONICAL

- `/var/tmp` was wiped a 6th time mid-Step-8. All durable env now lives in `/home/user`
  (survives every wipe); `/var/tmp` holds only SYMLINKS. **After any wipe run
  `/home/user/var-tmp-recovery.sh`** — it recreates all five links:
  - `/var/tmp/toolchain` → `~/.toolchain` (Temurin JDK 21.0.13.1+2, real dir)
  - `/var/tmp/gradle-home` → `~/.gradle` (3.4 GB warm cache)
  - `/var/tmp/android-sdk` → `~/.android-sdk` (cmdline-tools 13114758, platform-37.2,
    build-tools 36.0.0, platform-tools, licenses accepted)
  - `/var/tmp/robolectric-deps` → `~/.robolectric-deps` (android-all-instrumented-
    14-robolectric-10818077-i7.jar)
  - `/var/tmp/earena-build` → `~/earena-build` (build outputs — incremental builds
    now survive wipes too)
- Build commands are UNCHANGED (all /var/tmp paths still resolve via the links).
- `local.properties sdk.dir=/var/tmp/android-sdk` still correct (link).
- Note: `.toolchain/`, `.android-sdk/`, `.robolectric-deps/`, `earena-build/` in the
  repo root are UNTRACKED environment data — never `git add` them.

## d8 ritual v2 (2026-12-19 night) — MANDATORY after any /var/tmp wipe

The Phase-5 launch crash (`ClassNotFoundException: okhttp3.internal.platform.
PlatformInitializer`) proved the old input recipe (first-hash over transforms
`classes.dex`) **INCOMPLETE**: jar-transformed libraries (okhttp5,
ktor-client-okhttp) are never dexed by transforms and were silently skipped —
manifest declares them, dex lacks them, app dies at startup.

Canonical recipe (scripts committed in `scripts/`):

1. **Dump the EXACT classpath** — never glob transforms:
   `gradle -I scripts/dump-runtimecp.gradle :app:help` → `/tmp/runtimecp.txt`
   (155 artifacts: 92 AAR + 63 JAR as of 0.1.0).
2. **Stage** — `python3 scripts/stage-d8-inputs.py` → `/tmp/rtinputs.txt`
   (jars as-is, AAR → extracted classes.jar, content-md5 dedup — the resolved
   list can contain duplicates — + global_synthetics classes.dex).
3. **d8: NEVER the build-tools wrapper** — `/var/tmp/android-sdk/build-tools/
   36.0.0/d8` hardcodes `-Xmx2G` (overrides JAVA_TOOL_OPTIONS, last-wins) and
   gets OOM-killed on this 2 GB host. Call the jar directly:
   `env JAVA_TOOL_OPTIONS="-Xmx600m -XX:+UseSerialGC" java -cp $BT/lib/d8.jar
   com.android.tools.r8.D8 --min-api 24 --output …/mergeExtDexDebug @/tmp/rtinputs.txt`
   (600m fits; wrapper's 2G does not. Exit 137 = kernel OOM, not a d8 error.)
4. **PRE-ASSEMBLE GATE** — every `androidx.startup` meta-data class from the
   merged manifest must resolve in the dex:
   `aapt2 dump xmltree <apk> --file AndroidManifest.xml` → for each initializer
   name (`…/Initializer`), `strings`-grep the class path in `mergeExtDexDebug/*.dex`.
   Known set of 7: okhttp PlatformInitializer, supabase auth+storage
   SupabaseInitializer, emoji2, lifecycle ProcessLifecycle, profileinstaller,
   russhwolf Settings. Also grep `engine/okhttp` (ktor engine).
5. `assembleDebug -x :app:mergeExtDexDebug` (skip only while that dir is
   fresh); after a wipe: step 1-4 first, then assemble1 → assemble2.

Host memory (2 GB box): daemon args `-Xms256m -Xmx400m -XX:MaxMetaspaceSize=256m
-XX:+UseSerialGC -XX:ReservedCodeCacheSize=48m` are now canonical for this host
(560m daemons OOM-kill during assemble; ~1 GB RSS daemons starve the box into
FUSE-thrash crawls).
