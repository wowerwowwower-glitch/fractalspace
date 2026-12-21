#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
"$ROOT/tools/build-core-v05.sh"
OUT="$ROOT/build/core-v05-classes"
java -Djava.awt.headless=true -cp "$OUT" CoreV05SelfTest
