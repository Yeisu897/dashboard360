#!/bin/bash
set -x
PKG=com.dash360.launcher
mkdir -p shots
TAG=$(curl -s "https://api.github.com/repos/Yeisu897/dashboard360/releases?per_page=80" | grep -o '"tag_name": *"apk-[^"]*"' | cut -d'"' -f4 | sort -V | tail -1)
curl -sL -o C.apk https://github.com/Yeisu897/dashboard360/releases/download/$TAG/ConsLauncher.apk
adb install -r -g C.apk > shots/install.txt 2>&1; echo $TAG >> shots/install.txt
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
for a in com.android.settings com.android.contacts com.android.dialer com.android.deskclock com.android.camera2 com.android.chrome; do adb shell monkey -p $a -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 1; done
adb shell input keyevent HOME
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
setc() {
cat > /tmp/p.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
  <string name="console">$1</string>
  <boolean name="console_chosen" value="true" />
  <boolean name="ask_console" value="false" />
  <boolean name="ask_profile" value="false" />
  <int name="intro_mode" value="2" />
  <boolean name="land" value="false" />
</map>
XML
adb shell am force-stop $PKG
adb push /tmp/p.xml /data/local/tmp/p.xml; adb shell chmod 644 /data/local/tmp/p.xml
adb shell run-as $PKG mkdir -p shared_prefs
adb shell run-as $PKG cp /data/local/tmp/p.xml shared_prefs/dash360.xml
}
adb logcat -c
# ---- Android
setc android
adb shell am start -n $PKG/.MainActivity; shot a1_inicio 8
adb shell input draganddrop 133 883 336 883 1500; shot a2_carpeta 3
adb shell input keyevent BACK; sleep 1
adb shell input swipe 945 1819 945 1819 1200; shot a3_editar 3
adb shell input keyevent BACK; sleep 1
adb shell input swipe 540 1700 540 500 300; shot a4_cajon 3
adb shell input swipe 540 1200 540 400 300; shot a4b_cajon_scroll 2
adb shell input keyevent BACK; sleep 1
adb shell input swipe 540 900 540 1700 300; shot a5_busqueda 3
adb shell input text "set"; shot a5b_busqueda_texto 2
adb shell input keyevent BACK; adb shell input keyevent BACK; sleep 1
adb shell input swipe 150 1300 950 1300 300; shot a6_izquierda 3
adb shell input swipe 950 1300 150 1300 300; sleep 1
adb shell input draganddrop 133 1195 1000 1195 3000; shot a7_mover_pagina 3
# ---- iPhone
setc ios
adb shell am start -n $PKG/.MainActivity; shot i1_inicio 8
adb shell input draganddrop 159 883 413 883 1500; shot i2_carpeta 3
adb shell input keyevent BACK; sleep 1; shot i3_jiggle 1
adb shell input keyevent BACK; sleep 1
adb shell input swipe 540 900 540 1700 300; shot i4_spotlight 3
adb shell input keyevent BACK; adb shell input keyevent BACK; sleep 1
adb shell input swipe 150 1300 950 1300 300; shot i5_hoy 3
adb logcat -d | grep -E "AndroidRuntime" | head -40 > shots/log.txt
