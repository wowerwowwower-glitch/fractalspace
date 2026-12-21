#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
for script in run-core-tests.sh run-core-v02-tests.sh run-core-v03-tests.sh run-core-v04-tests.sh run-core-v05-tests.sh; do
  echo "=== $script ==="
  "$ROOT/tools/$script"
done
