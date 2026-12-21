#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
"$ROOT/tools/build-core-v05.sh"
cd "$ROOT"
java -Djava.awt.headless=true -jar artifacts/fractalspace-deepzoom-atlas-0.5.0.jar "$@"
