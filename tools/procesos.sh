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
adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity; sleep 4
adb shell uiautomator dump /sdcard/ui2.xml >/dev/null; adb pull /sdcard/ui2.xml shots/ui2.xml
X=$(grep -o 'text="Probar mi Internet"[^>]*bounds="\[[0-9]*,[0-9]*\]' shots/ui2.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -1 | tr -d '[]' | tr ',' ' ')
set -- $X; adb shell input tap $(( $1 + 40 )) $(( $2 + 20 )); sleep 3
adb shell input keyevent BACK; sleep 1
adb shell uiautomator dump /sdcard/ui3.xml >/dev/null; adb pull /sdcard/ui3.xml shots/ui3.xml
X=$(grep -o 'text="Probar mi Internet"[^>]*bounds="\[[0-9]*,[0-9]*\]' shots/ui3.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -1 | tr -d '[]' | tr ',' ' ')
if [ -n "$X" ]; then set -- $X; adb shell input tap $(( $1 + 40 )) $(( $2 + 20 )); sleep 3; fi
adb shell uiautomator dump /sdcard/ui4.xml >/dev/null; adb pull /sdcard/ui4.xml shots/ui4.xml
X=$(grep -o 'text="INICIAR"[^>]*bounds="\[[0-9]*,[0-9]*\]' shots/ui4.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -1 | tr -d '[]' | tr ',' ' ')
shot 7_speed_inicio 1
set -- $X; adb shell input tap $(( $1 + 100 )) $(( $2 + 30 )); shot 8_speed_corriendo 7; shot 9_speed_final 20
adb shell input swipe 540 1800 540 600 400; shot 9b_speed_gen 2
adb logcat -d | grep -iE "FATAL|AndroidRuntime: (java|Caused)" | tail -30 > shots/log.txt
ls -la shots
