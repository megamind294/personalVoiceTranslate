#!/bin/bash
# Dedicated test emulator only. Replaces models in the debug application.
set -eu
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell run-as pvt.app mkdir -p files
for pair in "${BUNDLE:-PVT-tiny.zip}:test.zip" ".tools/en.pcm:en.pcm" ".tools/pl.pcm:pl.pcm"; do
  adb shell -T run-as pvt.app sh -c "'cat > files/${pair#*:}'" < "${pair%:*}"
done
adb shell am instrument -w pvt.app.test/androidx.test.runner.AndroidJUnitRunner
