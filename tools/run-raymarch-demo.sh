#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
if [[ ! -f "$ROOT/artifacts/fractalspace-raymarcher-0.4.0.jar" ]]; then
  "$ROOT/tools/build-core-v04.sh"
fi
WIDTH="${1:-720}"
HEIGHT="${2:-480}"
OUTPUT="${3:-$ROOT/artifacts/raymarch/mandelbulb-surface-hd.png}"
java -Djava.awt.headless=true -jar "$ROOT/artifacts/fractalspace-raymarcher-0.4.0.jar" "$WIDTH" "$HEIGHT" "$OUTPUT"
