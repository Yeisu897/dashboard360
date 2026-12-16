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
shot 01_isla 6
adb shell input tap 780 190; shot 02_tarjeta 2
adb shell input keyevent BACK; sleep 25; shot 03_isla_despues 1
adb shell input tap 1154 993; shot 04_casa 3
adb shell input keyevent BACK; adb shell input tap 872 993; shot 05_lista 3
adb shell input keyevent BACK; adb shell input tap 589 993; shot 06_editor 4
adb shell input tap 1900 500; shot 07_editor2 2
adb shell input keyevent BACK; sleep 1
adb shell input swipe 1200 600 1700 900 600; shot 08_isla_movida 2
adb shell settings put system user_rotation 0; shot 09_vertical 4
adb logcat -d | grep -iE "AndroidRuntime|FATAL|monitos" | tail -40 > shots/log.txt
ls -la shots
