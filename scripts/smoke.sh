set -e
mkdir -p shots
P=io.github.jjixi999.esp8266flasher
adb install out/ESP8266-Flasher-debug.apk
adb logcat -c
# startup sequence: one held frame per phase, then a live run
n=1
for at in 0.20 0.36 0.54 0.90; do
  adb shell am force-stop $P
  adb shell am start -W -n $P/.MainActivity --ef intro_at $at
  sleep 4
  adb exec-out screencap -p > shots/intro-$n.png
  n=$((n+1))
done
adb shell am force-stop $P
adb shell am start -W -n $P/.MainActivity
sleep 15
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
bash scripts/pick-firmware.sh || echo "::warning::could not drive the system file picker; file loading was not checked"
if adb logcat -d | grep -A20 "FATAL EXCEPTION"; then exit 1; fi
