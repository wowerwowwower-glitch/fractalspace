#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

# 0.7 core mathematics, shader compilation/render smoke tests and source validation.
# Full historical regression can be enabled with RUN_LEGACY_REGRESSION=1.
OUT="$ROOT/build/v07-core-test-classes"
rm -rf "$OUT"
mkdir -p "$OUT"
javac -encoding UTF-8 --release 21 -d "$OUT" \
  src/main/java/dev/fractalspace/core/Vec3d.java \
  src/main/java/dev/fractalspace/core/RadialChart.java \
  src/main/java/dev/fractalspace/core/Mandelbulb.java \
  src/main/java/dev/fractalspace/core/BoundaryZoomChart.java
javac -encoding UTF-8 --release 21 -cp "$OUT" -d "$OUT" \
  tools/BoundaryZoomChartSelfTest.java \
  tools/RadialChartMovementSelfTest.java \
  tools/CurvedChartRaySelfTest.java
java -ea -cp "$OUT" BoundaryZoomChartSelfTest
java -ea -cp "$OUT" RadialChartMovementSelfTest
java -ea -cp "$OUT" CurvedChartRaySelfTest

echo "=== GLSL renderer tests ==="
"$ROOT/tools/test-renderer-arch.sh"

echo "=== Static project validation ==="
python3 "$ROOT/tools/validate-v07-project.py"

if [[ "${RUN_LEGACY_REGRESSION:-0}" == "1" ]]; then
  for script in run-core-tests.sh run-core-v02-tests.sh run-core-v03-tests.sh run-core-v04-tests.sh; do
    echo "=== Historical regression: $script ==="
    "$ROOT/tools/$script"
  done
fi

if [[ "${RUN_FULL_V05:-0}" == "1" ]]; then
  echo "=== Optional full 0.5 deep-zoom regression ==="
  "$ROOT/tools/run-core-v05-tests.sh"
fi

echo
echo "FRACTAL_SPACE_0_7_TESTS=PASS"
