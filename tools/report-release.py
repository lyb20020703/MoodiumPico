"""Collect unsigned release artifacts and a factual size/test report."""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile

root = Path(__file__).resolve().parents[1]
apk = root / 'app/build/outputs/apk/release/app-release-unsigned.apk'
if not apk.is_file():
    raise SystemExit('No unsigned release APK found; build assembleRelease first.')
out = root / 'dist/release'
out.mkdir(parents=True, exist_ok=True)
destination = out / 'Moodium-PICO-release-unsigned.apk'
shutil.copy2(apk, destination)
suites = [ET.parse(p).getroot() for p in
          (root / 'app/build/test-results/testReleaseUnitTest').glob('TEST-*.xml')]
tests = {key: sum(int(s.get(key, 0)) for s in suites)
         for key in ('tests', 'failures', 'errors', 'skipped')}
if not suites or tests['tests'] == 0 or tests['failures'] or tests['errors']:
    raise SystemExit('Release test results are missing or failing; no validation report generated.')
with zipfile.ZipFile(apk) as archive:
    largest = [{'path': item.filename, 'bytes': item.file_size,
                'compressedBytes': item.compress_size}
               for item in sorted(archive.infolist(), key=lambda i: i.file_size, reverse=True)[:12]]
report = {
    'commit': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip(),
    'workingTreeDirty': bool(subprocess.check_output(['git', 'status', '--porcelain'], cwd=root, text=True).strip()),
    'artifact': destination.name, 'bytes': apk.stat().st_size,
    'sha256': hashlib.sha256(apk.read_bytes()).hexdigest(),
    'signing': 'unsigned', 'tests': tests, 'largestEntries': largest,
    'runtimeValidation': 'not performed for this release artifact',
    'openingVideoSha256': hashlib.sha256(
        (root / 'app/src/main/assets/video/VideoPLUS.mp4').read_bytes()).hexdigest(),
}
mapping = root / 'app/build/outputs/mapping/release/mapping.txt'
if mapping.is_file():
    shutil.copy2(mapping, out / 'mapping.txt')
(out / 'validation.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
print(json.dumps(report, ensure_ascii=False, indent=2))
