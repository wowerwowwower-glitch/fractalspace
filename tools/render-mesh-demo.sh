#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
"$ROOT/tools/build-core-v03.sh"
java -Xmx2G -cp "$ROOT/build/core-v03-classes" MeshDemo "$ROOT/artifacts/mesh-demo" "${1:-40}"
java -Djava.awt.headless=true -cp "$ROOT/build/core-v03-classes" MeshPreviewRenderer \
  "$ROOT/artifacts/mesh-demo/mesh-preview.bin" \
  "$ROOT/artifacts/mesh-demo/mandelbulb-mesh-preview.png"
