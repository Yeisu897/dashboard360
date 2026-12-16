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
  <boolean name="console_chosen" value="false" />
  <boolean name="ask_profile" value="false" />
  <int name="intro_mode" value="2" />
  <boolean name="land" value="true" />
</map>
XML
adb push /tmp/p.xml /data/local/tmp/p.xml
adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/p.xml shared_prefs/dash360.xml'"
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 9; adb exec-out screencap -p > shots/p1_tarjetas.png
adb shell input keyevent BUTTON_X; sleep 2; adb exec-out screencap -p > shots/p2_carrusel.png
adb shell input keyevent DPAD_RIGHT; sleep 2; adb exec-out screencap -p > shots/p3_carrusel2.png
adb logcat -d -v brief | grep -iE "FATAL|AndroidRuntime: |Exception" | tail -40 > shots/log.txt
