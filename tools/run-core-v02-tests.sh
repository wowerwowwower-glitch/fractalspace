#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-v02-test-classes"
rm -rf "$OUT"
mkdir -p "$OUT"
find "$ROOT/src/main/java/dev/fractalspace/core" -name '*.java' -print0 \
  | xargs -0 javac -encoding UTF-8 -d "$OUT"
javac -encoding UTF-8 -cp "$OUT" -d "$OUT" "$ROOT/tools/CoreV02SelfTest.java"
java -ea -cp "$OUT" CoreV02SelfTest
