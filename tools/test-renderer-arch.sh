#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

# Full object: one normal-resolution smoke frame and one low-quality frame.
python3 tools/test_glsl_egl.py
python3 tools/test_glsl_egl_low.py

# Signed chart smoke tests on both sides of the same d=0 boundary.
python3 tools/test_glsl_chart_v07.py --depth -12 --width 256 --height 168 \
  --max-steps 112 --iterations 20 --output artifacts/v07-boundary-outside-test.png
python3 tools/test_glsl_chart_v07.py --depth 9.2639498238 --width 256 --height 168 \
  --max-steps 112 --iterations 20 --output artifacts/v07-boundary-inside-test.png

# Deep-depth precision smoke tests near the current float chart limit.
python3 tools/test_glsl_chart_v07.py --depth 50 --width 192 --height 126 \
  --max-steps 144 --iterations 20 --output artifacts/v07-boundary-zoom-50.png
python3 tools/test_glsl_chart_v07.py --depth 57 --width 192 --height 126 \
  --max-steps 144 --iterations 20 --output artifacts/v07-boundary-zoom-57.png
python3 tools/validate-v07-previews.py

# The 4-panel atlas is intentionally opt-in on software Mesa, where it is slow.
if [[ "${RUN_V07_ATLAS:-0}" == "1" ]]; then
  python3 tools/test_glsl_chart_v07.py --depth -12 --width 192 --height 126 \
    --max-steps 80 --iterations 16 --atlas --output artifacts/v07-boundary-atlas-seed.png
fi
