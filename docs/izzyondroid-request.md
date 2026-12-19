# IzzyOnDroid inclusion request — ready to post

IzzyOnDroid moved its issue tracker from GitLab to Codeberg. Open a new issue at:

**<https://codeberg.org/IzzyOnDroid/repodata/issues/new/choose>** → choose **App Inclusion Request**

This environment has no Codeberg credentials, so the issue could not be filed
automatically. Paste the content below (adjust the AI Accountability checkboxes
if you want to state them differently).

---

**Title:** `[AppRequest] Signally`

## Guidelines

- [x] I am the developer of the app.
- [x] The app complies with the App Inclusion Policy.
- [x] The app is not already listed in the repo or issue tracker.
- [x] The Fastlane folder is available in the app's repo.

## App meta-data

**Link to the source code**

https://github.com/00xcyd/signally

**Link to app in another app store**

None yet (F-Droid packaging metadata is prepared in `docs/fdroiddata-entry.yml`)

**License used**

GPL-3.0-or-later

**Categories**

- Security
- System

**Summary**

Signally is an offline Wi-Fi and cell-tower survey app for Android with OUI
vendor lookup, cell area labels, an offline map, CSV/GeoJSON/KML exports and
background logging — with no INTERNET permission, ads, trackers or accounts.

**Description**

Signally is a passive, offline Wi-Fi and cell-tower survey tool. Scan nearby
networks and cells, identify the vendor behind each BSSID, see a readable area
for each located cell tower, plot located observations on an offline map, and
export the survey.

- Wi-Fi scan: SSID, BSSID, channel, frequency, RSSI, advertised security
  capabilities, and weak-configuration flags (Open, WEP, WPS, TKIP).
- Cell scan: network type, MCC/MNC, LAC/TAC, cell identity/PCI, RSSI, and
  registered/neighbour state.
- Offline OUI vendor lookup: bundled IEEE MA-L registry (40,747 prefixes);
  locally administered MACs are labelled "Randomized / private MAC".
- Cell area labels: each located cell shows an area such as "Near Accra Mall,
  Accra" or "Near Osu, Accra" from a bundled offline OpenStreetMap/GeoNames
  landmark/neighbourhood/city table (global cities + Ghana and Nigeria detail).
- Offline map with 2D, 3D, Satellite and Terrain views. 2D is a clean
  coordinate grid; 3D is a perspective view with horizon, grid, 3D pins and
  two-finger rotation; Satellite uses bundled NASA Blue Marble + NASA Landsat
  Greater Accra (Ghana) and Lagos (Nigeria) mosaics; Terrain uses NASA ASTER
  shaded relief (world + Greater Accra and Lagos). Pins show device
  artwork (generic router, Huawei, ZTE or cell tower), overlapping pins cluster
  and zoom in when tapped, and tapping a pin opens an expandable detail card.
- Exports: CSV (with vendor), GeoJSON, KML, and background log JSONL through
  Android's share sheet.
- Background logging (opt-in): scans every 15 minutes, appends to a daily JSONL
  file on the device, shows a persistent notification with a Stop action, and
  resumes when the app is reopened if left on. The in-app View log screen lists
  entries (network, vendor, signal, time, location, area) and can share the
  latest log.
- Consent first: in-app disclosure explaining Location and Phone state before
  Android's runtime permission prompts, and a separate confirmation before
  background logging. "Not now" leaves the app usable.
- No INTERNET permission, no analytics, no trackers, no accounts. Everything
  stays on the device.
- Strictly passive: it does not connect to networks, capture handshakes, crack
  passwords, test WPS PINs, or probe routers.

Version 1.1.1 (versionCode 4), minSdk 23, targetSdk 34. Tested on Android 8.1
(API 27, armeabi-v7a) and built for current Android releases. All map imagery
is bundled in the APK (NASA public-domain imagery via GIBS) and rendered locally; no network requests are made.

Fastlane metadata is in `fastlane/metadata/android/en-US/` (title, short and
full descriptions, changelog `4.txt` for versionCode 4, 512×512 icon, five
800×1187 phone screenshots).

**Build instructions**

```sh
git clone https://github.com/00xcyd/signally.git
cd signally
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk   # platform 34, build-tools 34.0.0
./gradlew clean assembleRelease
# app/build/outputs/apk/release/app-release.apk
```

Standard Gradle Android project (AGP 8.5.2, Kotlin 1.9.24, Gradle 8.9); no
flavors, no submodules, no custom build steps. The signed APK is attached to
tagged GitHub releases: <https://github.com/00xcyd/signally/releases/tag/v1.1.1>
(`signally-1.1.1.apk`; `versionName` 1.1.1, `versionCode` 4).

## AI Tools Usage

**Assistance Level**

Substantial – Used throughout development

**"AI" Tool(s)**

OpenCode (AI coding agent with DeepSeek model) and Android Studio/Gradle
toolchain

**What did the tools help with, and how?**

The AI coding agent helped implement the app's features (scanning, OUI vendor
lookup, area lookup table build script, exports, offline map, background
logging and log viewer), the light ARTEX-inspired UI redesign and new logo,
documentation, and adb-based verification scripts. The human maintainer set the
requirements, tested builds on a real Android 8.1 tablet, reviewed behaviour and
screenshots, and directed every iteration.

**AI Accountability**

- [x] The human developer(s) reviewed and edited all "AI"-generated outputs
- [x] The human developer(s) ran manual tests and manually verified all changes

## Further Notices

The app contains no network permission by design. The only external link in the
app is an optional Sponsor button that opens
<https://github.com/sponsors/00xcyd> in the user's browser (the app itself has no
Internet access). Optional sponsor info is also in `.github/FUNDING.yml`.
