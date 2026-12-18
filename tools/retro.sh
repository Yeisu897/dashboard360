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
for cns in nes snes gb gbc gba sms gamegear lynx jaguar neogeo pce; do
  setc $cns
  adb shell am start -n $PKG/.MainActivity; sleep 2.2; adb exec-out screencap -p > shots/${cns}_1intro.png; sleep 5; adb exec-out screencap -p > shots/${cns}_2menu.png
done
adb logcat -d | grep -E "AndroidRuntime" | head -40 > shots/log.txt
