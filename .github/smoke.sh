#!/usr/bin/env bash
# Installs the debug APK on the emulator, opens every screen, plays a few taps and prints any crash.
set -x
APK=JBird2/app/build/outputs/apk/debug/app-debug.apk
adb root || true
sleep 3
adb install -r "$APK"
adb logcat -c
resumed() { adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"; }
adb shell am start -W -n com.example.jbird/.MainMenuActivity
sleep 8; echo "== MENU"; resumed
adb shell am start -W -n com.example.jbird/.CustomizationActivity
sleep 6; echo "== WARDROBE"; resumed
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am start -W -n com.example.jbird/.MainActivity
sleep 5; echo "== GAME"; resumed
for i in $(seq 1 25); do adb shell input tap 500 900; sleep 0.35; done
sleep 8; echo "== AFTER PLAY"; resumed
# full user journey: launcher icon -> menu -> game -> back to menu (exercises release/rebuild of the backdrop)
adb shell am force-stop com.example.jbird
adb shell monkey -p com.example.jbird -c android.intent.category.LAUNCHER 1
sleep 6; echo "== LAUNCHER ICON"; resumed
adb shell am start -W -n com.example.jbird/.MainActivity
sleep 4
adb shell input keyevent KEYCODE_BACK
sleep 4; echo "== BACK TO MENU"; resumed
echo "===== CRASHES ====="
adb logcat -d -b crash
adb logcat -d -s AndroidRuntime:E
echo "===== APP LOG ====="
adb logcat -d | grep -iE "jbird|FATAL|Exception" | tail -120
