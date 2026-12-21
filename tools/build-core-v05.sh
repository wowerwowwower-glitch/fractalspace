#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-v05-classes"
rm -rf "$OUT"
mkdir -p "$OUT" "$ROOT/artifacts/deep-zoom"
find "$ROOT/src/main/java/dev/fractalspace/core" "$ROOT/src/main/java/dev/fractalspace/render" -name '*.java' -print0 \
  | xargs -0 javac -encoding UTF-8 --release 21 -d "$OUT"
cp -R "$ROOT/src/main/resources/assets" "$OUT/"
javac -encoding UTF-8 --release 21 -cp "$OUT" -d "$OUT" \
  "$ROOT/tools/DeepZoomDemo.java" "$ROOT/tools/DeepZoomAtlasDemo.java" "$ROOT/tools/CoreV05SelfTest.java"
jar --create --file "$ROOT/artifacts/fractalspace-core-0.5.0.jar" -C "$OUT" dev -C "$OUT" assets
jar --create --file "$ROOT/artifacts/fractalspace-deepzoom-0.5.0.jar" \
  --main-class DeepZoomDemo -C "$OUT" .
jar --create --file "$ROOT/artifacts/fractalspace-deepzoom-atlas-0.5.0.jar" \
  --main-class DeepZoomAtlasDemo -C "$OUT" .
echo "Built core library: $ROOT/artifacts/fractalspace-core-0.5.0.jar"
echo "Built runnable deep zoom demo: $ROOT/artifacts/fractalspace-deepzoom-0.5.0.jar"
echo "Built adaptive reference-atlas demo: $ROOT/artifacts/fractalspace-deepzoom-atlas-0.5.0.jar"
