#!/bin/bash
# Toma capturas reales de cada consola en el emulador.
set -x
PKG=com.dash360.launcher
mkdir -p shots
adb install -r -g ConsLauncher.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put system accelerometer_rotation 0
prefs() { # $1 consola  $2 elegida(true/false)  $3 horizontal
  cat > /tmp/p.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
  <string name="console">$1</string>
  <boolean name="console_chosen" value="$2" />
  <boolean name="ask_console" value="false" />
  <boolean name="ask_profile" value="false" />
  <int name="intro_mode" value="2" />
  <boolean name="land" value="$3" />
</map>
XML
  adb shell am force-stop $PKG
  adb push /tmp/p.xml /data/local/tmp/p.xml
  adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/p.xml shared_prefs/dash360.xml'"
}
shot() { sleep ${2:-7}; adb exec-out screencap -p > shots/$1.png; }
key() { adb shell input keyevent $1; sleep 0.6; }
open_app() { adb shell am start -n $PKG/.MainActivity; }

prefs xbox false true; adb shell settings put system user_rotation 1; open_app; shot 00_elegir
for c in n64 gc 3ds; do
  prefs $c true true; adb shell settings put system user_rotation 1; open_app; shot ${c}_intro 4; shot $c 6
done
prefs gc true true; open_app; sleep 9; key DPAD_UP; key ENTER; shot gc_juegos 3
key BACK; key DPAD_RIGHT; key ENTER; shot gc_tarjeta 3
key BACK; key DPAD_LEFT; key ENTER; shot gc_calendario 3
prefs 3ds true false; adb shell settings put system user_rotation 0; open_app; shot 3ds_vertical 9
ls -la shots
