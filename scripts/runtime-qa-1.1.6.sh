#!/usr/bin/env bash
set -euo pipefail
ADB="$ANDROID_HOME/platform-tools/adb"
mkdir -p runtime-evidence
collect() {
  local result=$?
  trap - EXIT
  /usr/bin/timeout 45s "$ADB" pull /sdcard/Android/data/com.hatchtracker.app/files/qa runtime-evidence/ > runtime-evidence/pull.log 2>&1 || true
  /usr/bin/timeout 20s "$ADB" logcat -d -t 500 > runtime-evidence/logcat.txt 2>&1 || true
  printf '%s\n' "$result" > runtime-evidence/test-exit-code.txt
  exit "$result"
}
trap collect EXIT
/usr/bin/timeout 20s "$ADB" shell cmd connectivity airplane-mode enable
/usr/bin/timeout 20s "$ADB" shell svc wifi disable
/usr/bin/timeout 20s "$ADB" shell svc data disable
/usr/bin/timeout 20s "$ADB" shell dumpsys connectivity > runtime-evidence/offline-connectivity.txt
gradle --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.qaIsolatedEmulator=true '-Pandroid.testInstrumentationRunnerArguments.class=com.hatchtracker.app.StorageDeviceTest,com.hatchtracker.app.AdaptiveHeaderDeviceTest'
python - <<'PY'
from pathlib import Path
from xml.etree import ElementTree as ET
reports=list(Path('app/build/outputs/androidTest-results').rglob('TEST-*.xml'))
assert reports, 'No instrumentation XML reports'
cases=[t for path in reports for t in ET.parse(path).getroot().iter('testcase')]
required=('localDurabilityAndNewDeviceRestore','providerReadbackConflictAndInterruptedWrite','pdfAttachmentBackupAndRestore','encryptedPortableArchiveRestoreAndWrongPassword','actualAdaptiveHeaderArabicEnglishLightDark','draftPersistenceIsolatedFromSavedWork','calendarMarkersPersistWithoutChangingSavedWork')
for name in required:
    matching=[t for t in cases if t.get('name','').split('[')[0]==name]
    assert matching and all(not any(t.find(x) is not None for x in ('skipped','failure','error')) for t in matching), f'Not verified: {name}'
print('Seven required isolated Android instrumentation cases executed successfully')
PY
