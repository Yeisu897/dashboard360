#!/bin/bash
set -x
PKG=com.procesos.monitor
mkdir -p shots
TAG=$(curl -s "https://api.github.com/repos/Yeisu897/dashboard360/releases?per_page=40" | grep -o '"tag_name": *"procesos-[^"]*"' | cut -d'"' -f4 | sort -V | tail -1)
curl -sL -o P.apk https://github.com/Yeisu897/dashboard360/releases/download/$TAG/Procesos.apk
adb install -r -g P.apk
adb shell appops set $PKG GET_USAGE_STATS allow
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
for a in com.android.settings com.android.contacts com.android.dialer com.android.deskclock; do adb shell monkey -p $a -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 2; adb shell input keyevent HOME; sleep 1; done
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
tap() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null
  X=$(grep -o "text=\"$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]" /tmp/u.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -2 | tr -d '[]' | tr ',' ' ' | tr '\n' ' ')
  if [ -n "$X" ]; then set -- $X; adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); return; fi
  if [ -z "$2" ]; then adb shell input swipe 540 1800 540 900 400; sleep 1; tap "$1" again; else echo "NO $1"; fi; }
adb logcat -c
adb shell am start -n $PKG/.MainActivity
shot 1_inicio 6
adb shell input swipe 540 1800 540 700 400; shot 1b_inicio 2
tap "Juegos"; shot 2_juegos 4
for k in 1 2 3 4 5 6; do adb shell input swipe 540 1900 540 600 300; sleep 1; shot 2_juegos_$k 1; done
tap "Más"; shot 3_mas 3
adb shell input swipe 540 1800 540 600 300; shot 3b_mas 2
adb shell input swipe 540 1800 540 600 300; shot 3c_mas 2
adb shell input keyevent BACK; sleep 1; tap "Más"; sleep 2
for p in "Limpiador" "Analizador de Wi-Fi" "Uso de datos" "Automático y widget" "Prueba de hardware" "Logros" "Temas" "Probar mi control" "Pantalla" "Prueba de batería"; do
  tap "$p"; sleep 4; n=$(echo "$p" | tr ' ' '_'); shot "4_$n" 1; adb shell input swipe 540 1800 540 700 300; shot "4_${n}_b" 2
  adb shell input keyevent BACK; sleep 2
done
tap "Temas"; sleep 2; tap "Rojo gamer"; sleep 3; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 2; shot 5_tema_rojo 2
adb logcat -d | grep -E "AndroidRuntime" | head -40 > shots/log.txt
ls -la shots
