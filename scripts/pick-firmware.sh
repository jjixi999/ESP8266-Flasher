#!/bin/bash
# Loads a small valid image through Android's file picker, as a user would.
P=io.github.jjixi999.esp8266flasher
tap() { # tap the first element whose text or description equals $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  xy=$(python3 -c '
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if sys.argv[1] in (n.get("text"), n.get("content-desc")):
        a = list(map(int, re.findall(r"[0-9]+", n.get("bounds"))))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
        break
' "$1")
  [ -n "$xy" ] && adb shell input tap $xy && sleep 3
}
python3 -c 'import struct; open("/tmp/demo-firmware.bin","wb").write(struct.pack("<BBBBI",0xE9,1,2,0x40,0x40100000)+bytes(4088))'
adb push /tmp/demo-firmware.bin /sdcard/Download/demo-firmware.bin
adb shell settings put global animator_duration_scale 0   # uiautomator needs an idle screen
adb shell am force-stop $P
adb shell am start -W -n $P/.MainActivity --es screen home
sleep 6
ok=1
if tap "Browse File"; then
  tap "demo-firmware.bin" || { tap "Show roots" && tap "Downloads" && tap "demo-firmware.bin"; }
  sleep 3
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  grep -q "File checks passed" /tmp/ui.xml && ok=0
  adb exec-out screencap -p > shots/firmware-loaded.png
fi
adb shell settings put global animator_duration_scale 1
exit $ok
