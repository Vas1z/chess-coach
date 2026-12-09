#!/usr/bin/env bash
set -euo pipefail

root=${1:-app/build/outputs/apk}
output=${2:-docs/screenshots}
apk=$(find "$root" -name '*-debug.apk' -print -quit)
test_apk=$(find "$root" -name '*-debug-androidTest.apk' -print -quit)
test -n "$apk" && test -n "$test_apk"
timeout 240 adb install --no-streaming -r "$apk"
timeout 120 adb install --no-streaming -r -t "$test_apk"
adb shell pm clear studio.vas1z.chesscoach
if ! adb shell cmd connectivity airplane-mode enable; then
    adb shell settings put global airplane_mode_on 1
    adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true
fi
adb shell svc wifi disable
adb shell svc data disable
test "$(adb shell settings get global airplane_mode_on | tr -d '\r')" = 1
mkdir -p "$output"
instrument_status=0
timeout 600 adb shell am instrument -w -r studio.vas1z.chesscoach.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "$output/instrumentation.txt" || instrument_status=$?
adb exec-out run-as studio.vas1z.chesscoach tar -cf - -C files/screenshots . | tar -xf - -C "$output" || true
test "$instrument_status" -eq 0
grep -Eq '^OK \([1-9][0-9]* tests?\)' "$output/instrumentation.txt"
test -f "$output/03-training.png"
test -f "$output/06-lesson.png"
