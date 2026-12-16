#!/bin/bash
set -x
PKG=com.dash360.launcher
mkdir -p shots
adb install -r -g ConsLauncher.apk
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
cat > /tmp/p.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
  <string name="console">xone</string>
  <boolean name="console_chosen" value="true" />
  <boolean name="ask_profile" value="false" />
  <int name="intro_mode" value="2" />
  <boolean name="land" value="true" />
</map>
XML
adb push /tmp/p.xml /data/local/tmp/p.xml
adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/p.xml shared_prefs/dash360.xml'"
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 9; adb exec-out screencap -p > shots/d1_inicio.png
adb shell input keyevent DPAD_RIGHT; sleep 1; adb shell input keyevent DPAD_RIGHT; sleep 1; adb exec-out screencap -p > shots/d2_mover.png
adb shell input keyevent DPAD_DOWN; sleep 1; adb exec-out screencap -p > shots/d3_abajo.png
adb shell input tap 300 800; sleep 2; adb exec-out screencap -p > shots/d4_toque.png
adb shell input keyevent ENTER; sleep 3; adb exec-out screencap -p > shots/d5_enter.png
adb logcat -d -v brief | grep -iE "AndroidRuntime|FATAL|Exception|dash360" | tail -80 > shots/log.txt
cat shots/log.txt
