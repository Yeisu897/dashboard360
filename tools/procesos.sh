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
for a in com.android.settings com.android.contacts com.android.dialer com.android.deskclock; do adb shell monkey -p $a -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 2; adb shell input keyevent HOME; sleep 1; done
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
tap() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null
  X=$(grep -o "text=\"$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]" /tmp/u.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -2 | tr -d '[]' | tr ',' ' ' | tr '\n' ' ')
  if [ -n "$X" ]; then set -- $X; adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); else echo "NO $1"; fi; }
adb logcat -c
adb shell am start -n $PKG/.MainActivity
shot 1_inicio 6
tap "⚡  OPTIMIZAR"; shot 1b_optimizando 0; shot 1c_optimizado 3
tap "Juegos"; shot 2_juegos 4
adb shell input swipe 540 1700 540 500 400; shot 2b_juegos 2
tap "Apps"; shot 3_apps 5
adb shell input tap 735 2240; shot 4_sistema 4
tap "Más"; shot 5_mas 3
tap "Sonido"; shot 6_sonido 3
adb shell input swipe 540 1700 540 500 400; shot 6b_sonido 2
adb shell input keyevent BACK; sleep 1; tap "Almacenamiento"; shot 7_almacenamiento 8
adb shell input keyevent BACK; sleep 1; tap "Tiempo de uso"; shot 8_uso 6
adb shell input keyevent BACK; sleep 1; tap "Prueba de video"; shot 9_video 3
tap "▶  INICIAR PRUEBA"; shot 9b_video_corriendo 3; shot 9c_video_fin 8
adb shell input swipe 540 1700 540 400 400; shot 9d_codecs 2
adb logcat -d | grep -iE "FATAL|AndroidRuntime: (java|Caused)" | tail -30 > shots/log.txt
ls -la shots
