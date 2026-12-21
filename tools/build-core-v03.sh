#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-v03-classes"
rm -rf "$OUT"
mkdir -p "$OUT" "$ROOT/artifacts"
find "$ROOT/src/main/java/dev/fractalspace/core" -name '*.java' -print0 \
  | xargs -0 javac -encoding UTF-8 -d "$OUT"
jar --create --file "$ROOT/artifacts/fractalspace-core-0.3.0.jar" -C "$OUT" dev/fractalspace/core
javac -encoding UTF-8 -cp "$OUT" -d "$OUT" \
  "$ROOT/tools/MeshDemo.java" \
  "$ROOT/tools/MeshPreviewRenderer.java" \
  "$ROOT/tools/CoreV03SelfTest.java"
echo "Built $ROOT/artifacts/fractalspace-core-0.3.0.jar"
