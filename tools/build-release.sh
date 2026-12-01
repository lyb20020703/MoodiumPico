#!/bin/sh
# Build a minified unsigned release. Signing is a separate, explicit step.
set -eu
cd "$(dirname "$0")/.."
JAVA_HOME="${MOODIUM_JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
export JAVA_HOME
# Remove only generated packaging outputs to avoid Zipflinger's incremental holes.
python3 - <<'PY'
from pathlib import Path
import shutil
for path in ('app/build/outputs/apk/release', 'app/build/intermediates/incremental/packageRelease'):
    target = Path(path)
    if target.exists():
        shutil.rmtree(target)
# A failed/new build must never leave a previous signed copy looking current.
for path in Path('dist/release').glob('Moodium-PICO-release-*'):
    if path.is_file():
        path.unlink()
for path in ('dist/release/validation.json', 'dist/release/mapping.txt'):
    Path(path).unlink(missing_ok=True)
PY
if [ -n "${MOODIUM_PROXY_PORT:-}" ]; then
    set -- "-Dhttp.proxyHost=127.0.0.1" "-Dhttp.proxyPort=$MOODIUM_PROXY_PORT" \
        "-Dhttps.proxyHost=127.0.0.1" "-Dhttps.proxyPort=$MOODIUM_PROXY_PORT" "$@"
fi
./gradlew "$@" :app:testReleaseUnitTest :app:assembleRelease
python3 tools/report-release.py
