#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
MOODIUM_JAVA_HOME="${MOODIUM_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
MOODIUM_KOTLINC="${MOODIUM_KOTLINC:-/Applications/Android Studio.app/Contents/plugins/Kotlin/kotlinc/bin/kotlinc}"
MOODIUM_TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$MOODIUM_TMP_DIR"' EXIT
JAVA_HOME="$MOODIUM_JAVA_HOME" "$MOODIUM_KOTLINC" app/src/main/java/com/moodium/domain/*.kt tools/DomainSmoke.kt -include-runtime -d "$MOODIUM_TMP_DIR/domain.jar"
"$MOODIUM_JAVA_HOME/bin/java" -jar "$MOODIUM_TMP_DIR/domain.jar"
