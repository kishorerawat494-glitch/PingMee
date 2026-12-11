#!/usr/bin/env bash
# Independent verification of toolchain and Gradle daemon before Android compile.
# Do not print environment variables or Firebase config. No release signing.
set -euo pipefail
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT/android"
source tools/gradle-toolchain.properties
MODE="${1:---preflight}"
case "$MODE" in --preflight|--compile|--debug) ;; *) echo 'Usage: verify-native.sh --preflight|--compile|--debug' >&2; exit 2;; esac
blockers=0
block(){ printf 'BLOCKED %s\n' "$1"; blockers=$((blockers+1)); }
pass(){ printf 'PASS %s\n' "$1"; }
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -n "$SDK" && -s "$SDK/platforms/android-$ANDROID_PLATFORM/android.jar" ]]; then pass "SDK platform $ANDROID_PLATFORM"; else block "SDK platform $ANDROID_PLATFORM absent"; fi
if [[ "$MODE" == --debug ]]; then
  if [[ -n "$SDK" && -x "$SDK/build-tools/36.0.0/aapt2" ]]; then pass 'Build Tools 36.0.0 aapt2'; else block 'Build Tools 36.0.0 aapt2 absent'; fi
fi
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVA_SPEC=''
if command -v "$JAVA_BIN" >/dev/null 2>&1; then
  JAVA_SPEC=$("$JAVA_BIN" -XshowSettings:properties -version 2>&1 | awk '/java.specification.version = / {print $NF}' || true)
  if [[ "$JAVA_SPEC" == "$JDK_MAJOR" ]]; then pass "Pinned JDK $JDK_MAJOR"; else block "Pinned JDK $JDK_MAJOR required; detected ${JAVA_SPEC:-unknown}"; fi
  if "$JAVA_BIN" tools/LoopbackProbe.java; then pass 'JVM TCP loopback (not Gradle daemon)'; else block 'JVM loopback failed'; fi
else block 'Java executable absent'; fi
if [[ -s app/google-services.json || -s ../config/private/google-services.json ]]; then pass 'Firebase config present (content validation remains with Gradle)'; else echo 'INFO Firebase is not included in this debug configuration'; fi
GRADLE=''
if [[ -n "${PINGMEE_GRADLE_BIN:-}" ]]; then GRADLE="$PINGMEE_GRADLE_BIN"; elif [[ -x ./gradlew ]]; then GRADLE="$PWD/gradlew"; elif command -v gradle >/dev/null; then GRADLE=$(command -v gradle); fi
if [[ -z "$GRADLE" || ! -x "$GRADLE" ]]; then block 'Gradle executable absent'; echo 'NOT RUN isolated Gradle daemon probe';
elif [[ "$JAVA_SPEC" != "$JDK_MAJOR" ]]; then echo 'NOT RUN daemon probe (pinned JDK missing)';
else
  if INFO=$("$GRADLE" --version 2>&1) && grep -Fxq "Gradle $GRADLE_VERSION" <<< "$INFO"; then
    pass "Gradle $GRADLE_VERSION"
    # Standalone project has no Android plugin or dependencies; daemon transport is isolated.
    TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
    printf "rootProject.name = 'pingmee-daemon-probe'\n" > "$TMP/settings.gradle"
    printf 'tasks.register("pingmeeProbe") { doLast { println("PINGMEE_DAEMON_OK") } }\n' > "$TMP/build.gradle"
    if GRADLE_USER_HOME="$TMP/home" "$GRADLE" --project-dir "$TMP" --no-daemon --offline --console=plain --stacktrace pingmeeProbe > "$TMP/probe.log" 2>&1 && grep -Fxq PINGMEE_DAEMON_OK "$TMP/probe.log"; then
      pass 'Actual isolated Gradle task / daemon transport';
    else
      block 'Isolated Gradle task failed independently of Android SDK/dependencies';
      # Only the diagnostic probe log (no project secrets) is emitted.
      cat "$TMP/probe.log"
    fi
  else block "Gradle startup/version check failed (expected $GRADLE_VERSION)"; fi
fi
printf 'Preflight blockers: %s\n' "$blockers"
if ((blockers)); then echo 'NOT RUN Android resource linking / Java compile / package verification'; exit 3; fi
if [[ "$MODE" != --preflight ]]; then
  # The actual project verifies Firebase, resource linking, javac, and optionally APK bytes/version.
  PINGMEE_GRADLE_BIN="$GRADLE" bash "$ROOT/scripts/build-apk.sh" "$MODE"
fi
