#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if ! command -v java >/dev/null 2>&1; then
  echo "ERROR: Java 21 is required. Install: sudo pacman -S jdk21-openjdk" >&2
  exit 1
fi
if ! java -version 2>&1 | grep -Eq 'version "21([.]|$)|openjdk 21([.]|$)'; then
  echo "ERROR: Fractal Space targets Java 21. Select it with:" >&2
  echo "  sudo archlinux-java set java-21-openjdk" >&2
  exit 1
fi
if [[ ! -x "$ROOT/gradlew" ]]; then
  echo "ERROR: Gradle Wrapper is missing. Run: gradle wrapper --gradle-version 9.9.3 --distribution-type bin" >&2
  exit 1
fi

cd "$ROOT"
VERSION="$(sed -n 's/^mod_version=//p' "$ROOT/gradle.properties")"
echo "Building Fractal Space $VERSION with Java 21 and Gradle Wrapper 9.9.3..."
./gradlew --no-daemon clean build
JAR="$ROOT/build/libs/fractalspace-$VERSION.jar"
if [[ ! -f "$JAR" ]]; then
  echo "ERROR: Gradle finished but the remapped mod JAR was not found at $JAR" >&2
  echo "Inspect build/libs/ and the Gradle output." >&2
  exit 1
fi
echo
echo "BUILD SUCCESS"
echo "Mod JAR: $JAR"
ls -lh "$JAR"
