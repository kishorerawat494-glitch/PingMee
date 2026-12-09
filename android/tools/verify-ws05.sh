#!/usr/bin/env bash
# Run from any cwd against the isolated integration candidate. Fail closed.
set -euo pipefail
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
python3 android/tools/build-ui.py --check
python3 android/tools/verify-reconciliation.py
python3 android/tools/verify-bridge-source.py
python3 android/tools/test-build-verification.py
bash scripts/build-apk.sh --check
case "${1:---source}" in
  --source) ;;
  --compile|--debug) bash android/tools/verify-native.sh "$1" ;;
  *) echo 'Usage: verify-ws05.sh --source|--compile|--debug' >&2; exit 2 ;;
esac
