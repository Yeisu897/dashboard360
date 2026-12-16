#!/bin/bash
set -x
PKG=com.monitos.vida
mkdir -p shots
TAG=$(curl -s "https://api.github.com/repos/Yeisu897/dashboard360/releases?per_page=40" | grep -o '"tag_name": *"monitos-[^"]*"' | head -1 | cut -d'"' -f4)
curl -sL -o Monitos.apk https://github.com/Yeisu897/dashboard360/releases/download/$TAG/Monitos.apk
adb install -r -g Monitos.apk
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 6
adb shell input tap 872 993; sleep 2
adb shell input tap 310 344; shot 01_tarjeta 2
adb shell input tap 1700 640; shot 02_hablar 1
adb shell input tap 1200 60; sleep 0.3
adb shell input motionevent DOWN 1200 480; sleep 1.2
adb shell input motionevent MOVE 1300 520; sleep 0.3
adb shell input motionevent MOVE 1400 560; shot 03_cargando 0.5
adb shell input motionevent UP 1400 560; shot 04_soltado 1
adb shell input tap 1154 993; sleep 2
adb shell input tap 400 1040; shot 05_compra 1
adb shell input swipe 1200 640 700 700 500; shot 06_movido 1
adb shell settings put system user_rotation 0; sleep 3
adb shell input keyevent BACK; shot 07_vertical 3
adb logcat -d | grep -iE "FATAL|AndroidRuntime: (java|Caused|\tat com)" | tail -40 > shots/log.txt
ls -la shots
