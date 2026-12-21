#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-test"
rm -rf "$OUT"
mkdir -p "$OUT"
javac -encoding UTF-8 -d "$OUT" \
  "$ROOT/src/main/java/dev/fractalspace/core/Vec3d.java" \
  "$ROOT/src/main/java/dev/fractalspace/core/RadialChart.java" \
  "$ROOT/src/main/java/dev/fractalspace/core/Mandelbulb.java" \
  "$ROOT/tools/CoreSelfTest.java"
java -cp "$OUT" CoreSelfTest
