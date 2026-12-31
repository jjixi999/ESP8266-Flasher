// Demo firmware for the app's monitor, telemetry and configuration screens.
// Arduino IDE with the ESP8266 core. Settings are held in RAM and reset on reboot.
#include <ESP8266WiFi.h>

const char* SSID = "";      // optional: your network, needed for real RSSI
const char* PASSWORD = "";
String name = "node1";
unsigned long interval = 1000, last = 0;

void report() { Serial.printf("@CFG name=%s interval=%lu\n", name.c_str(), interval); }

void setup() {
  Serial.begin(115200);
  Serial.setTimeout(50);
  if (strlen(SSID)) { WiFi.mode(WIFI_STA); WiFi.begin(SSID, PASSWORD); }
}

void loop() {
  if (Serial.available()) {
    String line = Serial.readStringUntil('\n');
    line.trim();
    if (line == "get") report();
    else if (line.startsWith("set name ")) name = line.substring(9);
    else if (line.startsWith("set interval ")) interval = constrain(line.substring(13).toInt(), 100, 60000);
  }
  if (millis() - last >= interval) {
    last = millis();
    Serial.printf("@T uptime=%lu heap=%u", millis() / 1000, ESP.getFreeHeap());
    if (WiFi.status() == WL_CONNECTED) Serial.printf(" rssi=%d", WiFi.RSSI());
    Serial.println();
  }
}
