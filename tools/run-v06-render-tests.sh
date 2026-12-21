#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export MESA_GL_VERSION_OVERRIDE=3.2
export MESA_GLSL_VERSION_OVERRIDE=150
python3 tools/test_glsl_egl.py
python3 tools/test_glsl_chart_egl.py
python3 tools/test_glsl_egl_low.py
python3 tools/validate_v06_previews.py
python3 tools/validate-v06-project.py
