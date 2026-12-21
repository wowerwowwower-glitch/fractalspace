#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-v04-classes"
rm -rf "$OUT"
mkdir -p "$OUT" "$ROOT/artifacts"
find "$ROOT/src/main/java/dev/fractalspace/core" "$ROOT/src/main/java/dev/fractalspace/render" -name '*.java' -print0 \
  | xargs -0 javac -encoding UTF-8 --release 21 -d "$OUT"
cp -R "$ROOT/src/main/resources/assets" "$OUT/"
javac -encoding UTF-8 --release 21 -cp "$OUT" -d "$OUT" \
  "$ROOT/tools/RaymarchDemo.java" \
  "$ROOT/tools/DirectRaymarchDemo.java" \
  "$ROOT/tools/CoreV04SelfTest.java"
jar --create --file "$ROOT/artifacts/fractalspace-core-0.4.0.jar" \
  -C "$OUT" dev -C "$OUT" assets
jar --create --file "$ROOT/artifacts/fractalspace-raymarcher-0.4.0.jar" \
  --main-class DirectRaymarchDemo -C "$OUT" .
echo "Built core library: $ROOT/artifacts/fractalspace-core-0.4.0.jar"
echo "Built runnable raymarch demo: $ROOT/artifacts/fractalspace-raymarcher-0.4.0.jar"
