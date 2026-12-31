# Hardware compatibility

| Item | Supported |
|---|---|
| Chips | ESP8266, ESP8285 (other chips are refused) |
| USB serial | CP210x, CH340/CH341, FTDI, PL2303, USB CDC |
| Phone | Android 7.0+ with USB host (OTG) |

Use a data cable. Logic level is 3.3 V. Boards without DTR/RTS auto-reset: hold FLASH (GPIO0 to ground), tap RST, then turn off "Automatic reset" in Settings. Weak phone power can cause failures; use a powered hub.
