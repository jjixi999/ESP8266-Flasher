set -e
mkdir -p shots
P=io.github.jjixi999.esp8266flasher
adb install out/ESP8266-Flasher-debug.apk
adb logcat -c
# startup sequence, then the home screen it leads to
adb shell am start -W -n $P/.MainActivity
sleep 1
adb exec-out screencap -p > shots/intro.png
sleep 8
adb shell pidof $P
# landscape
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 5
adb exec-out screencap -p > shots/landscape.png
adb shell settings put system user_rotation 0
sleep 3
for s in home firmware about settings usb; do
  adb shell am force-stop $P
  adb shell am start -W -n $P/.MainActivity --es screen $s
  sleep 8
  adb shell pidof $P
  adb exec-out screencap -p > shots/$s.png
done
if adb logcat -d | grep -A20 "FATAL EXCEPTION"; then exit 1; fi
