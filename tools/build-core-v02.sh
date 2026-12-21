#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-v02-classes"
rm -rf "$OUT"
mkdir -p "$OUT"
find "$ROOT/src/main/java/dev/fractalspace/core" -name '*.java' -print0 \
  | xargs -0 javac -encoding UTF-8 -d "$OUT"
jar --create --file "$ROOT/artifacts/fractalspace-core-0.2.0.jar" -C "$OUT" dev/fractalspace/core
javac -encoding UTF-8 -cp "$OUT" -d "$OUT" \
  "$ROOT/tools/GenerateDemoSection.java" \
  "$ROOT/tools/ZoomAtlasRenderer.java"
echo "Built $ROOT/artifacts/fractalspace-core-0.2.0.jar"
echo "Tool classes are in $OUT"
