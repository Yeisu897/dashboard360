#!/bin/bash
set -x
PKG=com.dash360.launcher
mkdir -p shots
TAG=$(curl -s "https://api.github.com/repos/Yeisu897/dashboard360/releases?per_page=80" | grep -o '"tag_name": *"apk-[^"]*"' | cut -d'"' -f4 | sort -V | tail -1)
curl -sL -o C.apk https://github.com/Yeisu897/dashboard360/releases/download/$TAG/ConsLauncher.apk
ls -la C.apk > shots/install.txt; echo "TAG=$TAG" >> shots/install.txt; adb install -r -g C.apk >> shots/install.txt 2>&1
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
adb shell appops set $PKG GET_USAGE_STATS allow
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
cat > /tmp/p.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
  <string name="console">xbox</string>
  <boolean name="console_chosen" value="true" />
  <boolean name="ask_console" value="false" />
  <boolean name="ask_profile" value="false" />
  <int name="intro_mode" value="2" />
  <boolean name="land" value="false" />
</map>
XML
adb push /tmp/p.xml /data/local/tmp/p.xml; adb shell chmod 644 /data/local/tmp/p.xml
adb shell run-as $PKG mkdir -p shared_prefs
adb shell run-as $PKG cp /data/local/tmp/p.xml shared_prefs/dash360.xml
adb logcat -c
adb shell am start -n $PKG/.MainActivity; shot 1_launcher 8
adb shell am start -n $PKG/com.procesos.monitor.MainActivity; shot 2_procesos 6
adb shell input keyevent HOME; sleep 2; shot 3_home 3
adb shell am start -n $PKG/com.procesos.monitor.MainActivity --ei open 20; shot 4_procesos_temas 4
# aviso estilo Xbox encima de otra app con teclado
adb shell cmd notification allow_listener $PKG/$PKG.NotiService
adb shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact; sleep 4
adb shell input tap 540 700; sleep 2; shot 5_teclado 1
adb shell cmd notification post -t "Mensaje de prueba" pruebatag "Hola, esto es una notificación"; sleep 2; shot 6_aviso 0
adb shell input text "abc"; sleep 1; shot 7_escribe_con_aviso 0
adb shell dumpsys window windows | grep -E "Window #.*procesos|Window #.*dash360|mAttrs=.*OVERLAY" | head -10 > shots/info.txt
adb logcat -d | grep -E "AndroidRuntime" | head -40 > shots/log.txt
ls -la shots
