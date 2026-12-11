#!/usr/bin/env bash
# Native-only debug build and verification. Release signing lives in the CI entrypoint.
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root/android"
mode="${1:---debug}"
case "$mode" in
  --check|--compile|--debug) ;;
  *) echo "Usage: $0 [--check|--compile|--debug]" >&2; exit 2 ;;
esac
python3 tools/verify-native-locales.py
python3 tools/verify-package.py
if [[ -e i18n || -e app/src/main/assets_src ]]; then
  echo 'Retired WebView source remains in the Android source tree.' >&2
  exit 1
fi
if [[ -d app/src/main/assets && -n "$(find app/src/main/assets -type f \( -iname '*.html' -o -iname '*.htm' -o -iname '*.xhtml' \) -print -quit)" ]]; then
  echo 'Android assets must not contain WebView HTML.' >&2
  exit 1
fi
if [[ "$mode" == --check ]]; then exit 0; fi
gradle="${PINGMEE_GRADLE_BIN:-$PWD/gradlew}"
if [[ "$mode" == --compile ]]; then
  "$gradle" --console=plain :app:compileDebugJavaWithJavac
  exit
fi
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
bt="$sdk/build-tools/36.0.0"
if [[ ! -x "$bt/aapt2" || ! -x "$bt/apksigner" ]]; then
  echo 'Install Android Build Tools 36.0.0 before verifying the debug APK.' >&2
  exit 2
fi
"$gradle" --console=plain :app:assembleDebug
read -r code name < <(python3 tools/verify-package.py)
apk="app/build/outputs/apk/debug/PingMee_${name}_build${code}_debug.apk"
"$bt/apksigner" verify "$apk"
python3 tools/verify-package.py --apk "$apk" --aapt2 "$bt/aapt2" --min-sdk 26 --target-sdk 36
printf 'Debug APK: %s\n' "$PWD/$apk"
