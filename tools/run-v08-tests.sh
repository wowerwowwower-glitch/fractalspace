#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

OUT="$ROOT/build/v08-core-test-classes"
rm -rf "$OUT"
mkdir -p "$OUT"

javac -encoding UTF-8 --release 21 -d "$OUT" \
  src/main/java/dev/fractalspace/core/Vec3d.java \
  src/main/java/dev/fractalspace/core/Mandelbulb.java \
  src/main/java/dev/fractalspace/core/FractalVolume.java \
  src/main/java/dev/fractalspace/core/WorldFractalCollider.java

javac -encoding UTF-8 --release 21 -cp "$OUT" -d "$OUT" \
  tools/FractalVolumeSelfTest.java \
  tools/WorldFractalColliderSelfTest.java

java -ea -cp "$OUT" FractalVolumeSelfTest
java -ea -cp "$OUT" WorldFractalColliderSelfTest

if [[ "${SKIP_EGL_TEST:-0}" != "1" ]]; then
  echo "=== Actual world-volume GLSL + depth-buffer test (Mesa EGL) ==="
  python3 tools/test_world_volume_egl.py
  echo "=== Clean world-volume preview ==="
  FRAC_TEST_BLOCKER=0 python3 tools/test_world_volume_egl.py
fi

python3 tools/validate-v08-project.py

echo "FRACTAL_SPACE_0_8_TESTS=PASS"
