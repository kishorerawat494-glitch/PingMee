#!/usr/bin/env bash
set -euo pipefail
case "${1:-}:${2:-}" in
  apk:qa|apk:qa-login|apk:release|aab:unsigned|aab:release) ;;
  *) echo "Usage: $0 apk qa|qa-login|release OR $0 aab unsigned|release" >&2; exit 2 ;;
esac
kind="$1"; variant="$2"
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
out="${PINGMEE_ARTIFACT_DIR:-$root/build/ci/$kind}"
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$sdk" || ! -d "$sdk/build-tools/35.0.0" ]]; then
  echo "Install Android platform 36 and Build Tools 35.0.0 before running this script." >&2
  exit 2
fi
tools="$sdk/build-tools/35.0.0"
umask 077
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/android"
# Copy only the Gradle inputs. Never edit the original checkout or collect local SDK/signing settings.
cp "$root/android/"{settings.gradle,gradle.properties,version.properties} "$work/android/"
mkdir "$work/android/app"
cp "$root/android/app/"{build.gradle,proguard-rules.pro} "$work/android/app/"
cp -R "$root/android/app/"{src,libs} "$work/android/app/"
# Never implicitly inherit configuration from the checkout.
rm -f "$work/android/app/src/main/assets/supabase.properties" "$work/android/app/google-services.json"

if [[ "$variant" == release ]]; then
  [[ "${GITHUB_ACTIONS:-false}" != true || "${GITHUB_REF:-}" == refs/heads/main ]] || { echo "Signing is allowed only from main." >&2; exit 2; }
  : "${PINGMEE_KEYSTORE_B64:?Signing requires PINGMEE_KEYSTORE_B64}"
  : "${PINGMEE_STORE_PASSWORD:?Signing requires PINGMEE_STORE_PASSWORD}"
  : "${PINGMEE_KEY_ALIAS:?Signing requires PINGMEE_KEY_ALIAS}"
  : "${PINGMEE_KEY_PASSWORD:?Signing requires PINGMEE_KEY_PASSWORD}"
  # These two mobile configurations are packaged in the app. Never supply a server/service-role key.
  : "${PINGMEE_SUPABASE_CONFIG_B64:?Supply the mobile Supabase publishable configuration before signing.}"
  : "${PINGMEE_FIREBASE_CONFIG_B64:?Supply the PingMee Android Firebase client configuration before signing.}"
  printf '%s' "$PINGMEE_FIREBASE_CONFIG_B64" | base64 -d > "$work/android/app/google-services.json"
fi

if [[ "$variant" == release || "$variant" == qa-login ]]; then
  : "${PINGMEE_SUPABASE_CONFIG_B64:?Supply the mobile Supabase publishable configuration.}"
  cfg="$work/android/app/src/main/assets/supabase.properties"
  printf '%s' "$PINGMEE_SUPABASE_CONFIG_B64" | base64 -d > "$cfg"
  python3 - "$cfg" <<'PY'
from pathlib import Path
import re, sys
text = Path(sys.argv[1]).read_text()
keys = {}
for line in text.splitlines():
    if not line.strip() or line.lstrip().startswith(('#', '!')):
        continue
    key, sep, value = line.partition('=')
    if not sep or key.strip() in keys:
        raise SystemExit('Invalid Supabase mobile configuration.')
    keys[key.strip()] = value.strip()
if set(keys) != {'url', 'publishableKey'} or not re.fullmatch(r'https://[A-Za-z0-9.-]+\.supabase\.co/?', keys['url']) or not re.fullmatch(r'sb_publishable_[A-Za-z0-9_-]{16,160}', keys['publishableKey']):
    raise SystemExit('Only the Supabase project URL and publishable key are allowed.')
PY
fi

extra=()
if [[ "$variant" == qa || "$variant" == qa-login ]]; then
  suffix=.qa; label="PingMee QA"
  if [[ "$variant" == qa-login ]]; then
    suffix=.qalogin; label="PingMee Login QA"
    mkdir -p "$work/android/tools"
    cp "$root/android/tools/build-ui.py" "$work/android/tools/"
    python3 - "$work/android/app/src/main/assets_src" <<'PY'
from pathlib import Path
import sys
root = Path(sys.argv[1])
def edit(relative, changes):
    path = root / relative
    content = path.read_text(encoding="utf-8")
    for old, new in changes:
        if content.count(old) != 1:
            raise SystemExit(f"Login QA UI needs updating: {relative}")
        content = content.replace(old, new)
    path.write_text(content, encoding="utf-8")

edit("js/pages/auth.js", [
    ("if(account.signedIn){", """if(account.loginQa&&account.signedIn){
  return `<section class="account-body"><div class="account-card"><p>${esc(account.email||'')}</p><p>${esc(t('Signed in. Cloud sync is off in this build.','लॉग इन है। इस बिल्ड में क्लाउड सिंक बंद है।'))}</p><button class="btn soft" type="button" id="accountEnd">${esc(t('Sign out','साइन आउट करें'))}</button><p class="message" id="accountFeedback" role="status">${esc(tCopy(authFeedback))}</p></div></section>`;
 }
 if(account.signedIn){"""),
    ("${forgot?'':`<div class=\"account-tabs\"", "${forgot||account.loginQa?'':`<div class=\"account-tabs\""),
    ("${forgot?'':`<div data-account-google>", "${forgot||account.loginQa?'':`<div data-account-google>"),
    ('</span>`:`<div class="account-forgot-row">', '</span>`:account.loginQa?\'\':`<div class="account-forgot-row">'),
    (' <div class="account-alternate"><span>${esc(forgot?', ' ${account.loginQa?\'\':`<div class="account-alternate"><span>${esc(forgot?'),
    ('${esc(signup||forgot?login:create)}</button></div>', '${esc(signup||forgot?login:create)}</button></div>`}'),
    ("authMode=mode==='signup'?'signup':'signin'", "authMode=mode==='signup'&&!authState().loginQa?'signup':'signin'"),
    ("${!signup&&signupOtpEnabled()?", "${!signup&&!account.loginQa&&signupOtpEnabled()?"),
])
edit("js/core/bridge.js", [
    ("?rcopy('Sign in to sync & share reminders.'", "?account.loginQa?rcopy('Use your existing account to test login.','लॉग इन जाँचने के लिए अपने मौजूदा खाते का इस्तेमाल करें।'):rcopy('Sign in to sync & share reminders.'"),
    ("rcopy('Synced','सिंक है')", "account.loginQa?rcopy('Signed in','लॉग इन है'):rcopy('Synced','सिंक है')"),
])
PY
    python3 "$work/android/tools/build-ui.py"
  fi
  cat > "$work/qa.init.gradle" <<GRADLE
beforeProject { p ->
    p.pluginManager.withPlugin('com.android.application') {
        p.androidComponents.finalizeDsl { dsl ->
            dsl.buildTypes.getByName('debug').applicationIdSuffix = '$suffix'
        }
    }
}
GRADLE
  extra+=(--init-script "$work/qa.init.gradle")
  python3 - "$work/android/app/src/main/AndroidManifest.xml" "$label" <<'PY'
from pathlib import Path
import sys
import xml.etree.ElementTree as ET
ns = 'http://schemas.android.com/apk/res/android'
ET.register_namespace('android', ns)
path = Path(sys.argv[1])
tree = ET.parse(path)
tree.getroot().find('application').set(f'{{{ns}}}label', sys.argv[2])
tree.write(path, encoding='utf-8', xml_declaration=True)
PY
fi

# Keep signing credentials and app configurations out of the Gradle child process.
if [[ "$kind" == aab ]]; then
  task=bundleRelease; pattern='bundle/release'; ext=aab
elif [[ "$variant" == qa || "$variant" == qa-login ]]; then
  task=assembleDebug; pattern='apk/debug'; ext=apk
else
  task=assembleRelease; pattern='apk/release'; ext=apk
fi
env -u PINGMEE_KEYSTORE_B64 -u PINGMEE_STORE_PASSWORD -u PINGMEE_KEY_ALIAS -u PINGMEE_KEY_PASSWORD \
  -u PINGMEE_SUPABASE_CONFIG_B64 -u PINGMEE_FIREBASE_CONFIG_B64 \
  gradle -p "$work/android" --no-daemon "${extra[@]}" ":app:$task"
mapfile -t files < <(find "$work/android/app/build/outputs/$pattern" -maxdepth 1 -type f -name "*.$ext")
[[ "${#files[@]}" == 1 ]] || { echo "Expected exactly one $ext output." >&2; exit 1; }
artifact="${files[0]}"
mkdir -p "$out"
name="PingMee-$variant-${GITHUB_RUN_NUMBER:-local}.$ext"
stage="$work/$name"
if [[ "$variant" == release ]]; then
  key="$work/pingmee-signing.keystore"
  printf '%s' "$PINGMEE_KEYSTORE_B64" | base64 -d > "$key"
  if [[ "$kind" == apk ]]; then
    "$tools/zipalign" -p -f 4 "$artifact" "$work/unsigned-aligned.apk"
    "$tools/apksigner" sign --ks "$key" --ks-key-alias "$PINGMEE_KEY_ALIAS" \
      --ks-pass env:PINGMEE_STORE_PASSWORD --key-pass env:PINGMEE_KEY_PASSWORD \
      --out "$stage" "$work/unsigned-aligned.apk"
    "$tools/apksigner" verify "$stage"
  else
    jarsigner -keystore "$key" -storepass:env PINGMEE_STORE_PASSWORD -keypass:env PINGMEE_KEY_PASSWORD \
      -signedjar "$stage" "$artifact" "$PINGMEE_KEY_ALIAS"
    LC_ALL=C jarsigner -verify "$stage" > "$work/jarsigner.txt"
    grep -q 'jar verified' "$work/jarsigner.txt"
  fi
else
  cp "$artifact" "$stage"
fi
if [[ "$kind" == apk ]]; then
  package='com.pingmee.app'
  if [[ "$variant" == qa || "$variant" == qa-login ]]; then package+="$suffix"; fi
  "$tools/apksigner" verify "$stage"
  "$tools/aapt" dump badging "$stage" > "$work/badging.txt"
  grep -F "package: name='$package'" "$work/badging.txt"
fi
cp "$stage" "$out/$name"
(cd "$out" && sha256sum "$name" > "$name.sha256")
printf 'Built %s\n' "$name"
