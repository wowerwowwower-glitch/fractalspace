#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core-v04-test-classes"
rm -rf "$OUT"
mkdir -p "$OUT"
find "$ROOT/src/main/java/dev/fractalspace/core" "$ROOT/src/main/java/dev/fractalspace/render" -name '*.java' -print0 \
  | xargs -0 javac -encoding UTF-8 --release 21 -d "$OUT"
javac -encoding UTF-8 --release 21 -cp "$OUT" -d "$OUT" "$ROOT/tools/CoreV04SelfTest.java"
java -ea -cp "$OUT" CoreV04SelfTest
