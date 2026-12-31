set -e
mkdir -p shots
P=io.github.jjixi999.esp8266flasher
adb install out/ESP8266-Flasher-debug.apk
adb logcat -c
for s in home firmware about settings usb; do
  adb shell am force-stop $P
  adb shell am start -W -n $P/.MainActivity --es screen $s
  sleep 8
  adb shell pidof $P
  adb exec-out screencap -p > shots/$s.png
done
if adb logcat -d | grep -A20 "FATAL EXCEPTION"; then exit 1; fi
