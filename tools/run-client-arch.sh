#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if ! java -version 2>&1 | grep -Eq 'version "21([.]|$)|openjdk 21([.]|$)'; then
  echo "Select Java 21 first: sudo archlinux-java set java-21-openjdk" >&2
  exit 1
fi
if [[ ! -x ./gradlew ]]; then
  echo "Gradle Wrapper is missing; generate it with Gradle 9.9.3 first." >&2
  exit 1
fi

./gradlew --no-daemon runClient
