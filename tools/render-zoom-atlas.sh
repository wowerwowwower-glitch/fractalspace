#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/zoom-atlas-classes"
rm -rf "$OUT"
mkdir -p "$OUT"
find "$ROOT/src/main/java/dev/fractalspace/core" -name '*.java' -print0 \
  | xargs -0 javac -encoding UTF-8 -d "$OUT"
javac -encoding UTF-8 -cp "$OUT" -d "$OUT" "$ROOT/tools/ZoomAtlasRenderer.java"
cd "$ROOT"
java -Djava.awt.headless=true -cp "$OUT" ZoomAtlasRenderer "artifacts/mandelbulb-zoom-atlas.png"
