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

prefs xbox false true; adb shell settings put system user_rotation 1; open_app; shot 00_elegir 6
adb shell input swipe 1200 800 1200 300 400; shot 00_elegir_scroll 2
for c in xseries ps1 ps3 vita nes snes gb gbc gba nds sms genesis gamegear saturn dreamcast atari lynx jaguar neogeo pce macos steamdeck android; do
  prefs $c true true; adb shell settings put system user_rotation 1; open_app; shot ${c} 8
done
prefs ps1 true true; open_app; sleep 7; key ENTER; shot ps1_memoria 2
prefs nds true true; open_app; sleep 4; key DPAD_DOWN; key DPAD_RIGHT; key ENTER; shot nds_apps 2
prefs vita true true; open_app; sleep 4; key ENTER; shot vita_livearea 2
prefs steamdeck true true; open_app; sleep 4; key ENTER; shot deck_juego 2
prefs macos true true; open_app; sleep 4; key DPAD_UP; shot mac_launchpad 2
ls -la shots
