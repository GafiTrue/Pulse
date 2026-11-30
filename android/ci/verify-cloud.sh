#!/usr/bin/env bash
set -euo pipefail

adb install cloud-apk/pulse-cloud-debug.apk
if python3 android/ci/cloud-smoke.py; then
    exit 0
fi

cp android/ci/CloudTlsProbe.kt pulse-source/android/app/src/androidTest/java/dev/pulse/app/
cd pulse-source/android
./gradlew --no-daemon "-PpulseBackendUrl=$PULSE_BACKEND_URL" \
    -Pandroid.testInstrumentationRunnerArguments.class=dev.pulse.app.CloudTlsProbe \
    connectedDebugAndroidTest || true
find app/build/outputs/androidTest-results -name '*.xml' -exec cat {} \;
exit 1
