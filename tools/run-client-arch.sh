#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if ! java -version 2>&1 | grep -Eq 'version "21([.]|$)|openjdk 21([.]|$)'; then
  echo "Select Java 21 first: sudo archlinux-java set java-21-openjdk" >&2
  exit 1
fi
if ! command -v gradle >/dev/null 2>&1; then
  echo "Install Gradle first: sudo pacman -S gradle" >&2
  exit 1
fi
GRADLE_VERSION="$(gradle --version | awk '$1 == "Gradle" { print $2; exit }')"
if [[ -z "$GRADLE_VERSION" ]]; then
  echo "Could not determine Gradle version." >&2
  exit 1
fi
MIN_VERSION="9.2.1"
LOWEST="$(printf '%s\n' "$MIN_VERSION" "$GRADLE_VERSION" | sort -V | head -n1)"
if [[ "$LOWEST" != "$MIN_VERSION" ]]; then
  echo "Loom 1.14 requires Gradle $MIN_VERSION or newer (found $GRADLE_VERSION)." >&2
  exit 1
fi

gradle --no-daemon runClient
