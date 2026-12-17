#!/bin/bash
set -x
PKG=com.procesos.monitor
mkdir -p shots
TAG=$(curl -s "https://api.github.com/repos/Yeisu897/dashboard360/releases?per_page=40" | grep -o '"tag_name": *"procesos-[^"]*"' | head -1 | cut -d'"' -f4)
curl -sL -o P.apk https://github.com/Yeisu897/dashboard360/releases/download/$TAG/Procesos.apk
adb install -r -g P.apk
adb shell appops set $PKG GET_USAGE_STATS allow
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
# abrir algunas apps para que haya historial
for a in com.android.settings com.android.contacts com.android.dialer com.android.deskclock; do adb shell monkey -p $a -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 2; adb shell input keyevent HOME; sleep 1; done
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
adb logcat -c
adb shell am start -n $PKG/.MainActivity
shot 1_monitor 5
adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml shots/ui.xml
X=$(grep -o 'text="Sistema"[^>]*bounds="\[[0-9]*,[0-9]*\]' shots/ui.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -1 | tr -d '[]' | tr ',' ' ')
set -- $X; adb shell input tap $(( $1 + 40 )) $(( $2 + 30 )); shot 2_sistema 5
adb shell input swipe 540 1800 540 500 400; shot 3_sistema2 2
adb shell input swipe 540 1800 540 500 400; shot 4_sistema3 2
adb shell input swipe 540 1800 540 500 400; shot 5_sistema4 2
adb shell input swipe 540 1800 540 500 400; shot 6_sistema5 2
adb shell am start -n $PKG/.SpeedActivity; sleep 3
adb shell uiautomator dump /sdcard/ui2.xml >/dev/null; adb pull /sdcard/ui2.xml shots/ui2.xml
X=$(grep -o 'text="INICIAR"[^>]*bounds="\[[0-9]*,[0-9]*\]' shots/ui2.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -1 | tr -d '[]' | tr ',' ' ')
set -- $X; adb shell input tap $(( $1 + 100 )) $(( $2 + 30 )); shot 7_speed_corriendo 6; shot 8_speed_final 18
adb logcat -d | grep -iE "FATAL|AndroidRuntime: (java|Caused)" | tail -30 > shots/log.txt
ls -la shots
