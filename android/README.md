# AutoTPMS for Android and Android Auto

Native app (Kotlin, Jetpack Compose, Car App Library) that reads Bluetooth LE tire pressure sensors
and shows them on the phone and on the car display. Requires Android 12 or newer.

## Building

```
./gradlew assembleDebug            # app/build/outputs/apk/debug
./gradlew testDebugUnitTest        # tests
./gradlew recordRoborazziDebug     # tests + screenshots in app/build/outputs/roborazzi and .../car
```

### APK from GitHub Actions

The **Build AutoTPMS APK** workflow runs on changes to `main`, pull requests, `v*` tags and on demand.
`AutoTPMS-vX.Y.Z-bN-debug.apk` is in the run's **Artifacts**, and for `v*` tags also in **Releases**.
Change the base version in `version.txt`; `versionCode` is 100 + the run number. Every build uses the same debug key,
so a new version installs over the old one.

### In-app updates

A build on `main` also publishes the APK and `version.json` on the [download page](https://nikarmo.github.io/Auto-TPMS/)
(`site/`, GitHub Pages with **GitHub Actions** as the source). The app reads `version.json` when it is opened, offers a newer
build on the monitor and in the settings, downloads it and opens the Android installer. Nothing else uses the internet.

An app installed with `adb install -i com.android.vending` may disappear from Android Auto after such an update. To keep it
there, install new versions with [AAEnabler](https://github.com/malebuffy/aaenabler) on the phone, or from a computer with
`adb install -r -i com.android.vending AutoTPMS.apk`.

## Several vehicles

Every vehicle has its own name, type, sensors, recommended pressures, readings and alerts; units, alert thresholds and the look
are shared. Add one in the settings, and switch by tapping the vehicle's name on the phone or **Vehicle** in the car. Sensors of
all vehicles are monitored all the time, whichever is on screen. When only another vehicle's sensors come in for 5 minutes, the
app suggests switching to it, but never does so by itself.

## Android Auto

- The car screen is drawn by the app (`draw/CarArt.kt`, `car/CarCanvas.kt`) on the surface that Android Auto lends to apps with
  a map (`MapWithContentTemplate`, Car API 7). Android Auto puts its own card on top; ours holds only what the drawing does not say.
- The service declares the **IOT** and **POI** categories. As **NAVIGATION** it could do without the card, but would then take the
  place of the map instead of standing next to it.
- When no surface arrives within 5 seconds, plain templates take over. After two such sessions in a row the app starts with
  those, until its next version.
- Android Auto allows unlimited refreshes only while the title and row titles stay the same.
  Keep live values in row text or images.
- **Car emulator (DHU):** works with an APK installed from a computer.
  Enable developer mode in Android Auto, then run `adb forward tcp:5277 tcp:5277` and `desktop-head-unit`.
- **Real car:** Android Auto hides such apps unless they come from the Play Store. For your own testing, as in
  Auto Weather: uninstall the previous copy and use `adb install -i com.android.vending AutoTPMS.apk`.
  The official way is internal testing in Play Console: create `keystore.properties` (`storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`) and run `./gradlew bundleRelease`.

## Supported sensors

Only sensors that broadcast their data (no pairing in Bluetooth settings):

| Type | Recognized by | Notes |
|---|---|---|
| TPMS-16 (VSTM, ZEEPIN, TP630 and similar) | company `0x0100`, 16 bytes | knows its factory wheel position and has a rapid-drop alarm |
| LyTPMS | company `0x00AC`, 15 bytes | 0.03 bar resolution; battery level unknown |
| BR | name `BR`, service `0x27A5` | absolute pressure, converted assuming 101.3 kPa |

The formats come from public reverse engineering: ricallinson/tpms, andi38/TPMS, julianjc84/TPMS, theengs/decoder.
Add a new type in `core/Decoder.kt` and, if it has a different identifier, in the filters in `ble/TpmsScanner.kt`.

Sensors transmit mostly when pressure changes, so silence while parked is normal. A reading older than 30 minutes
is labelled with its age, and a detected fault does not disappear just because the sensor went quiet.

The app is an aid. It does not replace the factory TPMS or checking the pressure with a gauge.
