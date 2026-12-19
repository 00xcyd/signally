# Signally

A passive Wi-Fi and cell-tower survey app for Android, built for the F-Droid
community. It lists nearby networks and cells, flags weak Wi-Fi configurations,
explains common security weak spots, and exports observations as CSV.

![Signally main screen](docs/ui-demo.png)

![Signally Learn screen](docs/ui-learn.png)

![Signally Learn tools](docs/ui-learn-tools.png)

The test device is a `NoteBook10Pro` tablet running Android 8.1 (API 27,
`armeabi-v7a`, 2 GB RAM). The app uses `minSdk 23` and `targetSdk 34`, so it also
runs on current Android releases.

## Download

- Source: <https://github.com/00xcyd/signally>
- Latest signed APK: <https://github.com/00xcyd/signally/releases/latest>
- F-Droid: submission metadata is prepared in `docs/fdroiddata-entry.yml`; the
  app is not yet listed in the main F-Droid repository.

## What it does

- **Wi-Fi scan:** SSID, BSSID, channel, frequency, RSSI, and advertised security
  capabilities.
- **Weak-configuration flags:** open, WEP, WPS, and TKIP.
- **Cell scan:** GSM, WCDMA, LTE, CDMA, and NR (on API 29+) with MCC/MNC,
  LAC/TAC, CID/PCI, RSSI, and registered/neighbor state.
- **Expandable observation cards:** tap a card to reveal full details — SSID,
  BSSID, channel and frequency, signal quality, security, flags, cell identity,
  registered state, location, and observation timestamp.
- **Scan feedback animation:** pulsing radar rings around the header mark, an
  indeterminate progress bar, cycling status text, and a pulsing icon on the
  active scan tile while a scan is running.
- **Location tags:** the last known fix is attached to each observation when
  location is available.
- **CSV export:** local file, shared through the Android share sheet.
- **Learn section:** short expandable lessons on WEP, WPS, TKIP, open networks,
  and WPA3/passphrases; a WPS PIN keyspace math demo; a fixed offline PBKDF2
  dictionary demo using only built-in synthetic data (made-up network
  `DemoLab`, fixed word list); and a router-hardening checklist stored locally.
  It does not accept hashes, captures, or target inputs.
- **No network access:** the app has no `INTERNET` permission, no analytics, and
  no trackers.

## What it does not do

Signally is a survey and education tool, not an attack tool. It does not
connect to networks, capture handshakes, crack passwords, test WPS PINs, probe
third-party routers, or recover credentials. The Learn demos run only on
built-in synthetic data. Use Signally only on networks and devices you are
authorized to assess.

## Build

Requirements: JDK 17, Android SDK platform 34, and build-tools 34.0.0. This Mac
has the SDK at `/opt/homebrew/share/android-commandlinetools`.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools

cd dev/signal-scout
./gradlew assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`.

Release builds are signed only when an untracked `keystore.properties` file
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) exists at the project
root; without it, `./gradlew assembleRelease` produces an unsigned APK for
F-Droid to sign.

```sh
./gradlew assembleRelease
# signed APK: app/build/outputs/apk/release/app-release.apk
```

## Install and test on the tablet

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk

adb shell pm grant org.signalscout.app android.permission.ACCESS_FINE_LOCATION
adb shell pm grant org.signalscout.app android.permission.READ_PHONE_STATE

# Android 8.1 needs location enabled before scan results are returned.
adb shell settings put secure location_mode 3

adb shell am start -n org.signalscout.app/.MainActivity
```

To exercise the whole pipeline without tapping the UI, launch with the test
extras:

```sh
# Force-stop first so the launch extras are handled by a fresh process.
adb shell am force-stop org.signalscout.app
adb shell am start -n org.signalscout.app/.MainActivity \
  --ez auto_scan true --ez auto_export true

adb logcat -d -s SignalScanner:I Signally:I
```

For clean screenshots that do not expose real SSIDs, launch the built-in demo
mode:

```sh
adb shell am start -n org.signalscout.app/.MainActivity --ez demo true
```

The CSV is written to the app's external files directory as
`signally-<YYYYMMDD-HHMMSS>.csv`:

```sh
adb shell ls /sdcard/Android/data/org.signalscout.app/files/exports
adb pull /sdcard/Android/data/org.signalscout.app/files/exports/<file>.csv
```

If Wi-Fi is off, the app reports that in the status line instead of returning an
empty scan. On the test tablet, two lab apps interfere with live surveys:
`com.signalsense.app` (Signal Sense Network Monitor) cycles network modes and
takes foreground focus, and `lab.c2` runs a foreground service that flips the
Wi-Fi radio. Pause both before a live survey, then re-enable them afterward:

```sh
adb shell pm disable-user --user 0 com.signalsense.app
adb shell pm disable-user --user 0 lab.c2
adb shell svc wifi enable
# after testing
adb shell pm enable com.signalsense.app
adb shell pm enable lab.c2
```

## Verified on the test tablet

- `./gradlew clean assembleDebug lintDebug` succeeds (0 lint errors); the debug
  APK is 3.5 MB.
- `./gradlew clean assembleRelease lintDebug` succeeds; the signed release APK is
  2.8 MB and passes `apksigner verify` (v1 + v2 schemes). The release build was
  installed and launched on the tablet.
- Installed and launched on the `NoteBook10Pro` (Android 8.1.0, API 27,
  `armeabi-v7a`).
- The final live scan on the final build returned 2 Wi-Fi networks and 2 WCDMA
  cells and wrote `signally-20261219-004542.csv` with the expected columns.
- Demo mode shows 3 synthetic Wi-Fi networks and 2 cells (2 weak flags) and
  auto-expands the second card; the empty state appears before any observations.
- Scan animation was captured mid-scan: pulsing rings around the logo, the
  indeterminate progress bar, `Scanning` status ticker, pulsing active scan
  tile, and dimmed action tiles while scanning.
- Learn was verified on-device: five expandable lessons; the WPS keyspace slider
  updated (`100` attempts/sec → `1.2 days`, `868` attempts/sec → `3.2 hours`);
  the offline PBKDF2 demo found `sunshine` after 6 candidates in about 3 seconds;
  the checklist persisted `2 of 6 done` across a force-stop and relaunch; the
  back button returned to the main screen.
- The F-Droid screenshots are captured from demo mode and Learn, so they contain
  no real network names.
- The two lab apps were re-enabled after verification.

## Permissions

| Permission | Why |
| --- | --- |
| `ACCESS_FINE_LOCATION` | Android requires it for Wi-Fi and cell scan results; also used for the optional last-known location tag. |
| `ACCESS_COARSE_LOCATION` | Compatibility with older Android releases. |
| `ACCESS_WIFI_STATE` | Read scan results. |
| `CHANGE_WIFI_STATE` | Trigger a scan. |
| `READ_PHONE_STATE` | Cell and network information on devices that require it. |

There is deliberately no `INTERNET` permission. Uploading to OpenCellID,
BeaconDB, or WiGLE is a future opt-in feature and will require adding it.

## F-Droid metadata

The `fastlane/` directory contains the description, changelog, icon, and
screenshots F-Droid reads from the source repository.

`docs/fdroiddata-entry.yml` is the metadata entry for the main F-Droid
repository, already pointed at this repository and release `v1.0.0`. To submit:

1. Fork `gitlab.com/fdroid/fdroiddata` on GitLab.
2. Copy `docs/fdroiddata-entry.yml` to `metadata/org.signalscout.app.yml` in the
   fork, then run `fdroid lint org.signalscout.app`.
3. Open a merge request against `gitlab.com/fdroid/fdroiddata`.

F-Droid asks for at least six months of public development for new apps unless
the app already has users or the author maintains other F-Droid apps. In the
meantime, IzzyOnDroid or a self-hosted `fdroidserver` repo can distribute builds.

## Roadmap

- OUI/vendor lookup for BSSIDs.
- GeoJSON and KML export.
- Opt-in upload to OpenCellID, BeaconDB, or WiGLE with the user's own key.
- osmdroid map view.
- Background logging with a foreground service.
- Reproducible release builds for self-hosted distribution; F-Droid signs its
  own builds.

## License

GPL-3.0-or-later. See `LICENSE`.
