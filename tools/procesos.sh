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
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell am start -n $PKG/.MainActivity; sleep 3; adb shell am force-stop $PKG
cat > /tmp/procesos.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="bar" value="true" />
    <boolean name="gamebar" value="true" />
    <boolean name="barOn" value="true" />
    <set name="games_add"><string>com.android.deskclock</string></set>
    <int name="bx" value="0" />
    <int name="by" value="600" />
</map>
XML
adb push /tmp/procesos.xml /data/local/tmp/procesos.xml
adb shell chmod 644 /data/local/tmp/procesos.xml
adb shell run-as $PKG mkdir -p shared_prefs
adb shell run-as $PKG cp /data/local/tmp/procesos.xml shared_prefs/procesos.xml
adb shell "cat /data/local/tmp/procesos.xml | run-as $PKG sh -c 'cat > shared_prefs/procesos.xml'"
adb shell run-as $PKG cat shared_prefs/procesos.xml > shots/info.txt 2>&1
adb shell am start -n $PKG/.MainActivity --ei open 7; sleep 5; shot 1_pantalla 1; adb shell input swipe 540 1800 540 600 300; shot 1b_pantalla 2
adb shell dumpsys activity services $PKG | grep -E "ServiceRecord|isForeground" >> shots/info.txt
adb shell monkey -p com.android.deskclock -c android.intent.category.LAUNCHER 1; sleep 8; shot 2_juego_burbuja 1
adb shell dumpsys window windows | grep -iE "procesos|Window #" | head -30 >> shots/info.txt
adb logcat -d | grep -E "ProcesosGB|AndroidRuntime|WindowManager.*procesos" | tail -40 >> shots/info.txt
adb shell dumpsys window windows | grep -B2 -A12 "procesos" | grep -E "Window #|mFrame|mHasSurface|isVisible|mViewVisibility|ty=|mAttrs" >> shots/info.txt
adb shell input tap 70 690; sleep 2; shot 3_panel 1
X=(0 396 544 688 832)
for t in 1 2 3 4; do adb shell input tap ${X[$t]} 828; sleep 2; shot "4_panel_$t" 1; adb shell input swipe 700 1300 700 900 300; sleep 1; shot "4_panel_${t}_b" 1; done
adb shell input tap 544 828; sleep 1; adb shell input tap 540 944; sleep 2; shot 5_mira 1
adb shell input tap 876 600; sleep 1; adb shell input tap 608 160; sleep 2; shot 5b_toque_pasa 1
adb shell input tap 540 1200; sleep 1; shot 5c_toque_centro 1
adb logcat -d | grep -E "ProcesosGB|AndroidRuntime|WindowManager.*procesos" | tail -40 >> shots/info.txt
adb shell dumpsys window windows | grep -B2 -A12 "procesos" | grep -E "Window #|mFrame|mHasSurface|isVisible|mViewVisibility|ty=|mAttrs" >> shots/info.txt
adb shell input tap 70 690; sleep 2; shot 3_panel 1
for t in 1 2 3 4; do
  adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null
  case $t in 1) L="📳";; 2) L="🎯";; 3) L="🌈";; 4) L="🔊";; esac
  X=$(grep -o "text=\"$L\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]" /tmp/u.xml | grep -o '\[[0-9]*,[0-9]*\]' | head -2 | tr -d '[]' | tr ',' ' ' | tr '\n' ' ')
  if [ -n "$X" ]; then set -- $X; adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); fi
  sleep 2; shot "4_panel_$t" 1
done
tap "🎯"; sleep 1; tap "🎯 Prender mira"; sleep 2; shot 5_mira 1
adb shell input tap 540 1500; sleep 1; shot 5b_toque_pasa 1
adb logcat -d | grep -E "AndroidRuntime" | head -40 > shots/log.txt
ls -la shots
