# Install and build

## Install
Download `ESP8266-Flasher-debug.apk` from Releases, open it and allow installs from that source.

## Build
Requires JDK 17, Android SDK 34, Gradle 8.9 (or open in Android Studio).
The flasher stub is not committed. Fetch it first:

    mkdir -p app/src/main/assets/stub
    curl -fL -o app/src/main/assets/stub/esp8266.json https://raw.githubusercontent.com/espressif/esptool/v4.8.1/esptool/targets/stub_flasher/2/esp8266.json
    gradle testDebugUnitTest assembleDebug

Output: `app/build/outputs/apk/debug/app-debug.apk`

## Release build
1. `keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 4096 -validity 10000 -alias esp`
2. `gradle assembleRelease`
3. `zipalign -p 4 app-release-unsigned.apk aligned.apk`
4. `apksigner sign --ks release.jks --out ESP8266-Flasher.apk aligned.apk`

Never commit the keystore or its passwords.
