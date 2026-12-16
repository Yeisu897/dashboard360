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
for c in xbox xboxog xone aurora ps2 psp ps4 ps5 wii wiiu switch switch2 arcade windows; do
  prefs $c true true; adb shell settings put system user_rotation 1; open_app; shot $c 9
done
# Wii: canal Mii y plaza
prefs wii true true; open_app; sleep 8
key DPAD_RIGHT; key DPAD_RIGHT; key ENTER; shot wii_canal_mii 3
key ENTER; shot wii_plaza 5; shot wii_plaza2 3
# Switch: barra de abajo / PS4 biblioteca
prefs ps4 true true; open_app; sleep 8; key DPAD_UP; shot ps4_funciones 2
# iPhone en vertical
prefs ios true false; adb shell settings put system user_rotation 0; open_app; shot ios 9
adb shell input swipe 900 40 900 900 300; shot ios_centro_control 3
ls -la shots
