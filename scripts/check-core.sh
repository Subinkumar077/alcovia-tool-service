#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
BASE=src/main/java/com/alcovia/tools
javac -d "$OUT" "$BASE"/Values.java "$BASE"/ToolError.java "$BASE"/Dataset.java "$BASE"/AccessPolicy.java "$BASE"/ActionJournal.java "$BASE"/ToolCatalog.java "$BASE"/FaqSearch.java "$BASE"/ToolService.java scripts/core-check/CoreCheck.java
java -cp "$OUT" com.alcovia.tools.CoreCheck
