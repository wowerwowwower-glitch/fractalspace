#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
if [[ ! -f "$ROOT/artifacts/fractalspace-deepzoom-0.5.0.jar" ]]; then
  "$ROOT/tools/build-core-v05.sh"
fi
java -Djava.awt.headless=true -jar "$ROOT/artifacts/fractalspace-deepzoom-0.5.0.jar" "$@"
