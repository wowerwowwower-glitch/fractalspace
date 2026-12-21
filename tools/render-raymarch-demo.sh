#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-v04-classes"
if [[ ! -d "$OUT" ]]; then "$ROOT/tools/build-core-v04.sh"; fi
WIDTH="${1:-320}"
HEIGHT="${2:-200}"
OUTPUT="${3:-$ROOT/artifacts/raymarch/mandelbulb-raymarch.png}"
java -Djava.awt.headless=true -cp "$OUT" RaymarchDemo "$WIDTH" "$HEIGHT" "$OUTPUT"
