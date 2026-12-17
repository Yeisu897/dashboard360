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
adb shell input swipe 540 1800 540 700 400; sleep 1; shot 5b_mas 1
tap "Pantalla"; shot 6_pantalla 3
tap "▶  Iniciar prueba de pantalla"; shot 6b_negro 1; adb shell input tap 540 1200; adb shell input tap 540 1200; adb shell input tap 540 1200; adb shell input tap 540 1200; adb shell input tap 540 1200; adb shell input tap 540 1200; shot 6c_degradado 1; adb shell input tap 540 1200; shot 6d_nitidez 1
adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1
adb shell input swipe 540 1800 540 700 400; sleep 1
tap "Prueba de CPU"; tap "▶  INICIAR PRUEBA DE CPU"; shot 7_cpu_corriendo 6; shot 7b_cpu_fin 18
adb shell input keyevent BACK; sleep 1; adb shell input swipe 540 1800 540 700 400; sleep 1
tap "Prueba de GPU"; tap "▶  INICIAR PRUEBA DE GPU"; shot 8_gpu_corriendo 5; shot 8b_gpu_fin 22
adb shell input keyevent BACK; sleep 1; adb shell input swipe 540 1800 540 700 400; sleep 1
tap "Prueba de batería"; shot 9_bateria 4; adb shell input swipe 540 1700 540 600 400; shot 9b_bateria 2
adb shell input keyevent BACK; sleep 1; adb shell input swipe 540 1800 540 700 400; sleep 1
tap "Prueba de estrés"; tap "▶  INICIAR ESTRÉS (3 min)"; shot 10_estres 20
adb logcat -d | grep -iE "FATAL|AndroidRuntime: (java|Caused)" | tail -30 > shots/log.txt
ls -la shots
