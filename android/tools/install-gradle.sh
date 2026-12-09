#!/usr/bin/env bash
# Opt-in bootstrap; never runs on a source-only check.
set -euo pipefail
DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
source "$DIR/gradle-toolchain.properties"
DEST="${PINGMEE_GRADLE_CACHE:-${HOME}/.cache/pingmee-gradle}"
mkdir -p "$DEST"
ZIP="$DEST/gradle-$GRADLE_VERSION-bin.zip"
if [[ ! -f "$ZIP" ]]; then
  TMP=$(mktemp "$DEST/.download.XXXXXX")
  trap 'rm -f "$TMP"' EXIT
  curl --fail --location --retry 2 --proto '=https' --tlsv1.2 "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip" -o "$TMP"
  printf '%s  %s\n' "$GRADLE_BIN_SHA256" "$TMP" | sha256sum --check --status
  mv "$TMP" "$ZIP"
fi
printf '%s  %s\n' "$GRADLE_BIN_SHA256" "$ZIP" | sha256sum --check --status || { echo 'Gradle archive checksum mismatch' >&2; exit 1; }
# Extract into a fresh directory, avoid trusting a pre-existing executable.
STAGE=$(mktemp -d "$DEST/.extract.XXXXXX")
trap 'rm -rf "$STAGE"' EXIT
unzip -q "$ZIP" -d "$STAGE"
test -x "$STAGE/gradle-$GRADLE_VERSION/bin/gradle"
if [[ -e "$DEST/gradle-$GRADLE_VERSION" ]]; then
  # The archive checksum does not authenticate a previously extracted directory.
  # Reject altered cached executables instead of silently returning their path.
  if [[ -L "$DEST/gradle-$GRADLE_VERSION" ]] || ! diff -qr --no-dereference "$STAGE/gradle-$GRADLE_VERSION" "$DEST/gradle-$GRADLE_VERSION" >/dev/null; then
    echo 'Existing Gradle installation differs from verified archive; remove it explicitly before reinstalling.' >&2
    exit 1
  fi
else
  mv "$STAGE/gradle-$GRADLE_VERSION" "$DEST/gradle-$GRADLE_VERSION"
fi
# Compare executable mode as well as bytes; do not return an unusable launcher.
test -x "$DEST/gradle-$GRADLE_VERSION/bin/gradle"
printf '%s\n' "$DEST/gradle-$GRADLE_VERSION/bin/gradle"
