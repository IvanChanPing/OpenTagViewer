#!/bin/bash
# SCRIPTLOOKUP_OK: adb calls as in tools/live_session.py on ci-maps-vulkan, read this turn
# First start of the app before (old) and after (new) the change, three times each.
# Only opens the app and films it; touches nothing on the screen.
P=dev.wander.android.opentagviewer.debug   # app/build.gradle.kts adds .debug to a debug build
mkdir -p film
adb wait-for-device
timeout 180 adb shell am wait-for-broadcast-idle | tail -1   # just booted, the emulator is still starting other apps
for v in old new; do
  adb uninstall $P > /dev/null
  adb install $v.apk || exit 1
  L=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $P | tail -1 | tr -d '\r')
  echo "$v opens $L"
  for n in 0 1 2 3; do   # 0 only warms the emulator up
    adb shell pm clear $P
    adb logcat -b all -c
    adb shell screenrecord --time-limit 30 /sdcard/$v$n.mp4 &
    sleep 3   # the recorder needs a moment before its first picture
    adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$L" | tee film/$v$n-start.txt
    wait
    grep -q 'Status: ok' film/$v$n-start.txt || { echo "$v $n did not open"; exit 1; }
    adb logcat -d -v threadtime > film/$v$n-log.txt
    adb logcat -d -b events -v threadtime | grep -E 'wm_|am_proc_start' > film/$v$n-events.txt
    adb pull /sdcard/$v$n.mp4 film/
  done
done
ls -l film
