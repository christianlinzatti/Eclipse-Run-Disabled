#!/usr/bin/env bash
# Builds the stand-alone Java agent jar (for IntelliJ, Maven, Gradle, ...).
# Usage: tools/build-agent.sh [output.jar]   (default: dist/run-disabled-agent.jar)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT_JAR="${1:-$ROOT/dist/run-disabled-agent.jar}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$TMP/classes" "$(dirname "$OUT_JAR")"
javac --release 17 -d "$TMP/classes" "$ROOT"/plugin/src/io/github/christianlinzatti/rundisabled/agent/*.java
VERSION="$(sed -n 's/^Bundle-Version: \([0-9.]*\)\..*/\1/p' "$ROOT/plugin/META-INF/MANIFEST.MF")"
cat > "$TMP/manifest.txt" <<MF
Premain-Class: io.github.christianlinzatti.rundisabled.agent.RunDisabledAgent
Agent-Class: io.github.christianlinzatti.rundisabled.agent.RunDisabledAgent
Implementation-Title: Eclipse-Run-Disabled agent
Implementation-Version: ${VERSION}
MF
jar --create --file "$OUT_JAR" --manifest "$TMP/manifest.txt" -C "$TMP/classes" .
echo "$OUT_JAR"
