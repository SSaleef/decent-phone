#!/bin/sh
# Runs the tests on the connected phone and prints what the app logged.
adb logcat -c
gradle connectedDebugAndroidTest -Pemulator
result=$?
adb logcat -d -s DecentPhone AndroidRuntime TestRunner | tail -150
exit $result
