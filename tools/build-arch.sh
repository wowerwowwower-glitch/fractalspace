#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if ! command -v java >/dev/null 2>&1; then
  echo "ERROR: Java 21 is required. Install: sudo pacman -S jdk21-openjdk" >&2
  exit 1
fi
if ! java -version 2>&1 | grep -Eq 'version "21([.]|$)|openjdk 21([.]|$)'; then
  echo "ERROR: Fractal Space 0.8 targets Java 21. Select it with:" >&2
  echo "  sudo archlinux-java set java-21-openjdk" >&2
  exit 1
fi
if ! command -v gradle >/dev/null 2>&1; then
  echo "ERROR: Gradle is missing. Install it with: sudo pacman -S gradle" >&2
  exit 1
fi

GRADLE_VERSION="$(gradle --version | awk '$1 == "Gradle" { print $2; exit }')"
if [[ -z "$GRADLE_VERSION" ]]; then
  echo "ERROR: Could not determine Gradle version." >&2
  exit 1
fi
MIN_VERSION="9.2.1"
LOWEST="$(printf '%s\n' "$MIN_VERSION" "$GRADLE_VERSION" | sort -V | head -n1)"
if [[ "$LOWEST" != "$MIN_VERSION" ]]; then
  echo "ERROR: Gradle $GRADLE_VERSION detected; Loom 1.14 requires Gradle $MIN_VERSION or newer." >&2
  exit 1
fi

cd "$ROOT"
echo "Building Fractal Space 0.8.0 with Java 21 and Gradle $GRADLE_VERSION..."
gradle --no-daemon clean build
JAR="$ROOT/build/libs/fractalspace-0.8.0.jar"
if [[ ! -f "$JAR" ]]; then
  echo "ERROR: Gradle finished but the remapped mod JAR was not found at $JAR" >&2
  echo "Inspect build/libs/ and the Gradle output." >&2
  exit 1
fi
echo
echo "BUILD SUCCESS"
echo "Mod JAR: $JAR"
ls -lh "$JAR"
