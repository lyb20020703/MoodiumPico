#!/bin/sh
# Explicitly sign a TEST COPY using the standard Android debug key.
set -eu
cd "$(dirname "$0")/.."
JAVA_HOME="${MOODIUM_JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
export JAVA_HOME
MOODIUM_SDK="${ANDROID_HOME:-$(python3 - <<'PY'
from pathlib import Path
for line in Path('local.properties').read_text().splitlines():
    if line.startswith('sdk.dir='):
        print(line.split('=', 1)[1])
        break
PY
)}"
MOODIUM_SIGNER="$MOODIUM_SDK/build-tools/35.0.0/apksigner"
MOODIUM_KEY="$HOME/.android/debug.keystore"
MOODIUM_INPUT=dist/release/Moodium-PICO-release-unsigned.apk
MOODIUM_OUTPUT=dist/release/Moodium-PICO-release-test.apk
test -f "$MOODIUM_KEY" || { echo 'Existing Android debug key not found; no key was generated.' >&2; exit 1; }
test -f "$MOODIUM_INPUT" || { echo 'Build the unsigned release first.' >&2; exit 1; }
"$MOODIUM_SIGNER" sign --ks "$MOODIUM_KEY" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --out "$MOODIUM_OUTPUT" "$MOODIUM_INPUT"
"$MOODIUM_SIGNER" verify "$MOODIUM_OUTPUT"
shasum -a 256 "$MOODIUM_OUTPUT" > "$MOODIUM_OUTPUT.sha256"
echo "Test-only signed release: $MOODIUM_OUTPUT"
