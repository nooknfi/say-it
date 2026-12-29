#!/usr/bin/env bash
# Runs the on-device tests, keeping screenshots and logs whatever happens.
mkdir -p phone-test
adb logcat -c
./gradlew connectedDebugAndroidTest --stacktrace 2>&1 | tee phone-test/gradle.log
result=${PIPESTATUS[0]}
adb logcat -d > phone-test/logcat.txt
grep -E "SayItTest" phone-test/logcat.txt
grep -E "FATAL EXCEPTION|AndroidRuntime: |Fatal signal" phone-test/logcat.txt | head -40
for f in $(adb shell ls /sdcard/Download/ | tr -d '\r' | grep png); do adb pull "/sdcard/Download/$f" phone-test/; done
exit "$result"
