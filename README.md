# Signally

A passive Wi-Fi and cell-tower survey app for Android. Scan nearby networks and
cells, see the hardware vendor behind each BSSID, plot located observations on an
offline map, export the survey, and keep a hands-off background log. Built for
F-Droid, with no `INTERNET` permission, no accounts, no analytics, and no
trackers.

![Signally main screen](docs/ui-main.png)

![Signally 2D offline map](docs/ui-map.png)

Tested on a `NoteBook10Pro` tablet running Android 8.1 (API 27, `armeabi-v7a`,
2 GB RAM) and built with `minSdk 23` / `targetSdk 34`, so it also runs on
current Android releases.

## Download

- Source: <https://github.com/00xcyd/signally>
- Latest signed APK: <https://github.com/00xcyd/signally/releases/latest>
- F-Droid: submission metadata is prepared in `docs/fdroiddata-entry.yml`;
  listing in the main F-Droid repository is pending.
- IzzyOnDroid: submission pending.

## What it does

- **Wi-Fi scan** — SSID, BSSID, channel, frequency, RSSI, and advertised
  security capabilities.
- **Weak-configuration flags** — open, WEP, WPS, and TKIP.
- **Cell scan** — GSM, WCDMA, LTE, CDMA, and NR (on API 29+) with MCC/MNC,
  LAC/TAC, CID/PCI, RSSI, and registered/neighbor state.
- **Offline OUI vendor lookup** — the bundled IEEE MA-L registry maps 40,747
  BSSID prefixes to vendors. Locally administered MACs are labelled
  "Randomized / private MAC".
- **Area labels for cell towers** — each located cell tower gets a readable
  area, e.g. "Near Accra Mall, Accra", "Near Osu, Accra", "Near Airport
  Residential Area, Accra", "Near Ikeja City Mall, Lagos" or "Near Shomolu,
  Lagos", from a bundled offline landmark/neighbourhood/city table
  (OpenStreetMap, GeoNames; global cities plus Ghana and Nigeria detail). Shown
  on the cell card, in expanded details, on the map, and in background logs.
- **Expandable observation cards** — tap a card for every available field,
  including the vendor, coordinates, accuracy, and timestamp.
- **Interactive offline map with 2D, 3D, satellite and terrain views** — all
  rendered on-device with no tile server and no network access:
  - **2D** — ARTEX-light coordinate grid with pan, pinch zoom and double-tap
    zoom.
  - **3D** — perspective tilt with a vanishing horizon, grid and 3D device
    pins; drag with two fingers to rotate.
  - **Satellite** — bundled NASA Blue Marble world imagery plus NASA Landsat
    mosaics for the Greater Accra (Ghana) and Lagos (Nigeria) regions.
  - **Terrain** — bundled NASA ASTER shaded relief (world + Greater Accra and
    Lagos mosaics).
  - Pins show device artwork (generic router, Huawei router, ZTE router or cell
    tower) chosen from the OUI vendor; overlapping pins form a numbered cluster
    that zooms in when tapped. A "You" marker shows the device's own location.
    Tap a pin for a summary card; tap the card to expand full details,
    including the area label and attribution.
  - Imagery and area data are bundled assets (NASA public-domain imagery,
    OpenStreetMap/GeoNames areas); attribution is shown on the map card.
- **Exports** — CSV (includes the vendor column), GeoJSON, KML, and the
  background log as JSONL, shared through Android's share sheet.
- **Background logging** — an opt-in foreground service logs a scan every 15
  minutes to `Android/data/org.signalscout.app/files/logs/survey-YYYYMMDD.jsonl`.
  A persistent notification shows the status and has a Stop action. The in-app
  **View log** screen lists entries (network, vendor, signal, time, location)
  and can share the latest log file.
- **Consent first** — Signally explains what is read and why before Android's
  permission prompts appear, and asks before enabling background logging. The
  app stays usable if you tap "Not now".
- **No network access** — no `INTERNET` permission, no analytics, no trackers.

## What it does not do

Signally is a survey tool, not an attack tool. It does not connect to networks,
capture handshakes, crack passwords, test WPS PINs, probe routers, or recover
credentials. Use it only on networks and devices you own or are authorized to
assess.

## Privacy

Everything stays on the device. Observations, exports, and background logs live
in the app's private or app-specific storage and leave the phone only when you
choose to share a file. See [docs/PRIVACY.md](docs/PRIVACY.md) for
permission-by-permission details.

## Documentation

- [User guide](docs/USER_GUIDE.md)
- [Privacy policy](docs/PRIVACY.md)
- [Support](SUPPORT.md) — including how to sponsor the project
- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)
- [Security policy](SECURITY.md)
- [Verification log](docs/VERIFICATION.md)
- [F-Droid metadata template](docs/fdroiddata-entry.yml)
- [IzzyOnDroid inclusion request](docs/izzyondroid-request.md)

## Support the project

Signally is developed in the open. If it is useful to you, you can sponsor its
maintenance at <https://github.com/sponsors/00xcyd>. The same link is in the app
header (opens in your browser; the app itself still has no network permission).

## Build

Requirements: JDK 17, Android SDK platform 34, and build-tools 34.0.0.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools

./gradlew assembleDebug
# debug APK: app/build/outputs/apk/debug/app-debug.apk
```

Release builds are signed only when an untracked `keystore.properties` file
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) exists at the project
root; without it, `./gradlew assembleRelease` produces an unsigned APK for
F-Droid to build and sign.

```sh
./gradlew clean assembleRelease lintDebug
# signed APK: app/build/outputs/apk/release/app-release.apk
```

## Install and test on a device

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Launch the built-in synthetic demo (no real SSIDs in screenshots)
adb shell am start -n org.signalscout.app/.MainActivity --ez demo true

# Exercise a live scan and CSV export without tapping the UI
adb shell am force-stop org.signalscout.app
adb shell am start -n org.signalscout.app/.MainActivity \
  --ez auto_scan true --ez auto_export true
adb logcat -d -s Signally:I
```

Exports are written to
`/sdcard/Android/data/org.signalscout.app/files/exports/`; background logs are
written to `/sdcard/Android/data/org.signalscout.app/files/logs/`.

## Roadmap

- User-importable offline map packs (MBTiles / PMTiles) and Atlas-style vector
  tiles rendered locally, with no network permission or connection.
- Higher-detail bundled imagery for regions beyond Greater Accra and Lagos.
- Opt-in upload to OpenCellID, BeaconDB, or WiGLE with the user's own key.

## License

GPL-3.0-or-later. See [`LICENSE`](LICENSE).
