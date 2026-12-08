#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
# Gradle is the single source of truth for package and version metadata.
read_gradle_value() {
  awk -v key="$1" '$1 == key { if (++count == 1) print $2 } END { if (count != 1) exit 1 }' app/build.gradle | tr -d "'" | tr -d '"'
}
APP_ID=$(read_gradle_value applicationId)
NAMESPACE=$(read_gradle_value namespace)
COMPILE_SDK=$(read_gradle_value compileSdk)
MIN_SDK=$(read_gradle_value minSdk)
TARGET_SDK=$(read_gradle_value targetSdk)
VERSION_CODE=$(read_gradle_value versionCode)
VERSION_NAME=$(read_gradle_value versionName)
[[ "$APP_ID" =~ ^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$ ]]
[[ "$NAMESPACE" =~ ^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$ ]]
grep -Fq "static final String AUTH_SCHEME=\"$APP_ID\";" "app/src/main/java/${NAMESPACE//./\/}/AuthGateway.java" || { echo 'Android application ID and auth callback scheme differ.' >&2; exit 1; }
for version in "$COMPILE_SDK" "$MIN_SDK" "$TARGET_SDK" "$VERSION_CODE"; do
  [[ "$version" =~ ^[0-9]+$ ]]
done
[[ "$VERSION_NAME" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
python3 i18n/sync.py --check
# Optional release check against the exact HTML the reviewer approved.
UI_ASSET=app/src/main/assets/interface.html
if [[ -n "${PINGMEE_APPROVED_PREVIEW:-}" ]]; then
  cmp -s "$UI_ASSET" "$PINGMEE_APPROVED_PREVIEW" || {
    echo 'Android UI differs from the approved browser preview.' >&2
    exit 1
  }
fi
verify_ui_asset() {
  local archive="$1" entry="$2"
  if ! unzip -p "$archive" "$entry" | cmp -s "$UI_ASSET" -; then
    echo 'Packaged interface.html does not match the Android UI source.' >&2
    exit 1
  fi
}
if [[ "${1:-}" == --check ]]; then
  printf 'Source check: %s %s (%s), SDK compile=%s, target=%s, min=%s\n' "$APP_ID" "$VERSION_NAME" "$VERSION_CODE" "$COMPILE_SDK" "$TARGET_SDK" "$MIN_SDK"
  exit 0
fi
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
test -n "$SDK" || { echo 'Set ANDROID_SDK_ROOT to an Android SDK with the configured platform and Build Tools 36.0.0.' >&2; exit 1; }
BT="$SDK/build-tools/36.0.0"
test -x "$BT/aapt2" || BT="$SDK/build-tools/android-16"
JAR="$SDK/platforms/android-$COMPILE_SDK/android.jar"
test -f "$JAR"; test -x "$BT/apksigner"
KIND="${2:-apk}"
test "$KIND" = apk || test "$KIND" = bundle
OUT="${1:-$PWD/dist}"; mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
mkdir -p "$TMP/classes" "$TMP/gen" "$TMP/dex"
sed -e "s/<manifest /<manifest package=\"$APP_ID\" /" -e "s/[$]{applicationId}/$APP_ID/g" app/src/main/AndroidManifest.xml > "$TMP/AndroidManifest.xml"
"$BT/aapt2" compile --dir app/src/main/res -o "$TMP/res.zip"
FORMAT=()
if test "$KIND" = bundle; then FORMAT+=(--proto-format); fi
"$BT/aapt2" link "${FORMAT[@]}" -I "$JAR" --manifest "$TMP/AndroidManifest.xml" --java "$TMP/gen" --custom-package "$NAMESPACE" --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" -0 wav -A app/src/main/assets -o "$TMP/base.apk" "$TMP/res.zip"
(cd app/libs && sha256sum -c SHA256SUMS)
find app/src/main/java "$TMP/gen" -name '*.java' | sort > "$TMP/sources.txt"
if command -v javac >/dev/null; then COMPILER=(javac); else COMPILER=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${COMPILER[@]}" -encoding UTF-8 -source 17 -target 17 -cp "$JAR:app/libs/Java-WebSocket-1.6.0.jar:app/libs/slf4j-api-2.0.16.jar" -d "$TMP/classes" "@$TMP/sources.txt"
(cd "$TMP/classes" && zip -q -r "$TMP/classes.jar" .)
"$BT/d8" --lib "$JAR" --min-api "$MIN_SDK" --output "$TMP/dex" "$TMP/classes.jar" app/libs/Java-WebSocket-1.6.0.jar app/libs/slf4j-api-2.0.16.jar
if test "$KIND" = bundle; then
  test -f "${BUNDLETOOL_JAR:-}" || { echo 'Set BUNDLETOOL_JAR to the official bundletool all-in-one jar.' >&2; exit 1; }
  mkdir -p "$TMP/module/manifest" "$TMP/module/dex"
  unzip -qo "$TMP/base.apk" -d "$TMP/module"
  mv "$TMP/module/AndroidManifest.xml" "$TMP/module/manifest/"
  cp "$TMP/dex/"classes*.dex "$TMP/module/dex/"
  (cd "$TMP/module" && zip -q -r "$TMP/module.zip" .)
  BUNDLE="$OUT/PingMee-release-unsigned.aab"
  test ! -f "$BUNDLE" || { echo "Output already exists: $BUNDLE" >&2; exit 1; }
  java -jar "$BUNDLETOOL_JAR" build-bundle --modules="$TMP/module.zip" --output="$BUNDLE"
  java -jar "$BUNDLETOOL_JAR" validate --bundle="$BUNDLE"
  verify_ui_asset "$BUNDLE" base/assets/interface.html
  echo "AAB (unsigned): $BUNDLE"
  exit 0
fi
(cd "$TMP/dex" && zip -q -0 "$TMP/base.apk" classes*.dex)
"$BT/zipalign" -f -P 16 4 "$TMP/base.apk" "$TMP/aligned.apk"
KEY="${REMIND_DEBUG_KEYSTORE:-$OUT/.remindai-debug.keystore}"
if ! test -f "$KEY"; then
  keytool -genkeypair -noprompt -keystore "$KEY" -storepass android -keypass android -alias remindai-debug     -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=RemindAI Debug,O=RemindAI' >/dev/null 2>&1
fi
APK="$OUT/PingMee-debug.apk"
"$BT/apksigner" sign --ks "$KEY" --ks-key-alias remindai-debug --ks-pass pass:android --key-pass pass:android --out "$APK" "$TMP/aligned.apk"
"$BT/apksigner" verify --verbose "$APK"
verify_ui_asset "$APK" assets/interface.html
"$BT/aapt2" dump badging "$APK" | grep -E "^package:|^sdkVersion:|^targetSdkVersion:|^application-label:"
echo "APK: $APK"
