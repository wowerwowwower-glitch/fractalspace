#!/usr/bin/env bash
set -euo pipefail
if ! command -v gradle >/dev/null 2>&1; then
  echo "Gradle 9.2.1+ is required (Fabric Loom 1.14.10). Install Gradle or open this project in IntelliJ IDEA." >&2
  exit 1
fi
gradle_version="$(gradle --version | awk '/^Gradle / { print $2; exit }')"
if [[ -z "$gradle_version" ]] || [[ "$(printf '%s\n' 9.2.1 "$gradle_version" | sort -V | head -n1)" != "9.2.1" ]]; then
  echo "Gradle 9.2.1+ is required; found '${gradle_version:-unknown}'." >&2
  exit 1
fi
gradle --no-daemon build
echo "Build complete. Check build/libs/ for the remapped Fabric mod JAR."
