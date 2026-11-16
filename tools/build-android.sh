#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ -n "${MOODIUM_JAVA_HOME:-}" ]; then
    JAVA_HOME="$MOODIUM_JAVA_HOME"
else
    JAVA_HOME="$(/usr/libexec/java_home -v 17)"
fi
export JAVA_HOME
if [ -n "${MOODIUM_PROXY_PORT:-}" ]; then
    exec ./gradlew "-Dhttp.proxyHost=127.0.0.1" "-Dhttp.proxyPort=$MOODIUM_PROXY_PORT" "-Dhttps.proxyHost=127.0.0.1" "-Dhttps.proxyPort=$MOODIUM_PROXY_PORT" :app:testDebugUnitTest :app:assembleDebug "$@"
fi
exec ./gradlew :app:testDebugUnitTest :app:assembleDebug "$@"
