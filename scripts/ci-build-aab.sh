#!/usr/bin/env bash
set -euo pipefail
exec bash "$(dirname -- "${BASH_SOURCE[0]}")/ci-build-android.sh" aab "${1:-unsigned}"
