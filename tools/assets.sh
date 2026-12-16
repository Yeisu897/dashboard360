#!/bin/bash
set -x
PKG=com.monitos.vida
mkdir -p shots
TAG=$(curl -s "https://api.github.com/repos/Yeisu897/dashboard360/releases?per_page=40" | grep -o '"tag_name": *"monitos-[^"]*"' | head -1 | cut -d'"' -f4)
curl -sL -o Monitos.apk https://github.com/Yeisu897/dashboard360/releases/download/$TAG/Monitos.apk
adb install -r -g Monitos.apk
adb logcat -c
adb shell am start -n $PKG/.MainActivity --ez export true
sleep 25
adb exec-out run-as $PKG tar c files/assets > shots/assets.tar
ls -la shots
adb logcat -d | grep -iE "FATAL|AndroidRuntime: (java|Caused)|at com.monitos" | tail -30 > shots/log.txt
