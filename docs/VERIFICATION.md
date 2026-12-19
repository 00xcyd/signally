# Verification log

Date: 2026-12-19

## Build

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
cd dev/signal-scout
./gradlew clean assembleDebug lintDebug
```

- Gradle 8.9, AGP 8.5.2, Kotlin 1.9.24
- `compileSdk 34`, `targetSdk 34`, `minSdk 23`
- Application ID: `org.signalscout.app` (display name: Signally)
- Version: 1.0.0 (versionCode 1)
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk` (3.5 MB)
- `./gradlew clean assembleDebug lintDebug`: `BUILD SUCCESSFUL`, 0 lint errors
- `./gradlew clean assembleRelease lintDebug`: `BUILD SUCCESSFUL`, 0 lint errors
- Signed release APK: `app/build/outputs/apk/release/app-release.apk` (2.8 MB)
  - `apksigner verify`: v1 (JAR) and v2 schemes verified; 1 signer
  - Signer DN: `CN=Signally, OU=Signally, O=00xcyd, C=NG`
  - Certificate SHA-256: `4031ccc90b69b1d53b13b8686f242ea16189aea76b0a4be1f0cf74bb239703bb`
  - Signing key stored outside the repository at
    `~/.android-keystores/signally-release.jks` (credentials in
    `~/.android-keystores/signally-release.properties` and untracked
    `keystore.properties`)

## Device

- Model: `NoteBook10Pro`
- Android 8.1.0 (API 27)
- ABI: `armeabi-v7a`
- RAM: 2 GB
- Display: 800 x 1280
- Unrooted (shell uid 2000, no `su`)

## Install and permissions

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant org.signalscout.app android.permission.ACCESS_FINE_LOCATION
adb shell pm grant org.signalscout.app android.permission.READ_PHONE_STATE
adb shell settings put secure location_mode 3
```

Install succeeded. `appops get` reported `FINE_LOCATION: allow` and
`COARSE_LOCATION: allow`. The manifest requests no `INTERNET` permission.

The signed release APK was also installed on the tablet (after uninstalling the
debug build), permissions were granted again, and it launched to the main screen
in demo mode with the same UI; `dumpsys package` reported versionName `1.0.0`,
versionCode `1`, and no `DEBUGGABLE` flag.

## Live scan

Launch (with the two lab apps temporarily disabled, as described below):

```sh
adb shell am start -n org.signalscout.app/.MainActivity \
  --ez auto_scan true --ez auto_export true
```

Observed logcat from the final build:

```text
I SignalScanner: wifi startScan=true results=2
I Signally: auto_scan wifi_enabled=true location_ready=true wifi=2 cell=2
I Signally: auto_export path=/storage/emulated/0/Android/data/org.signalscout.app/files/exports/signally-20261219-004542.csv
```

The final CSV was inspected:

```csv
kind,timestamp_utc,ssid,bssid,frequency_mhz,channel,rssi_dbm,security,flags,mcc,mnc,lac_tac,cid_pci,network,registered,latitude,longitude,accuracy_m
wifi,2026-12-19T00:45:41Z,Asornet,b4:1c:30:f0:1a:3d,2412,1,-67,WPA2,WPS TKIP,,,,,,,,,
wifi,2026-12-19T00:45:41Z,WLAN1-F8131D,f8:01:13:bb:ca:3d,2472,13,-88,WPA2,WPS TKIP,,,,,,,,,
cell,2026-12-19T00:45:41Z,,,,,-109,,,620,1,60527,69611330,WCDMA,true,,,
cell,2026-12-19T00:45:41Z,,,,,-109,,,620,1,60527,69611330,WCDMA,false,,,
```

- Header: `kind,timestamp_utc,ssid,bssid,frequency_mhz,channel,rssi_dbm,security,flags,mcc,mnc,lac_tac,cid_pci,network,registered,latitude,longitude,accuracy_m`
- 2 `wifi` rows and 2 `cell` rows.
- The Wi-Fi rows carried SSID, BSSID, frequency, channel, RSSI, security, and
  flags (`WPS`, `TKIP`).
- Cell rows were WCDMA with MCC/MNC `620/1`, LAC/TAC `60527`, cell identity
  `69611330`, RSSI, and registered/neighbor state.
- Latitude and longitude were empty because no location fix was available.

## UI verification

- **Main screen (demo mode):** summary tiles showed 3 Wi-Fi networks, 2 cell
  towers, and 2 weak flags; the observations count chip showed `5 found`; the
  second card (`Cafe Guest`) was expanded with chip row (`WPA2`, `WPS`, `TKIP`)
  and detail rows for SSID, BSSID, channel/frequency, signal, security, flags,
  location, and timestamp.
- **Empty state:** shown before results returned, with the illustration and
  `No observations yet` message.
- **Scanning animation:** captured mid-scan during the live run. The header logo
  had animated radar rings, the status pill showed a `Scanning` ticker and an
  indeterminate teal progress bar, the active `Scan Wi-Fi` tile pulsed its icon,
  all action tiles were disabled and dimmed relative to the active tile, and the
  empty state remained visible until results arrived.
- **Learn screen:** opened from the main banner and returned via the back
  button. Five lesson cards expand/collapse (WEP, WPS, TKIP, open networks, WPA3).
  The WPS keyspace slider updated live: `100` attempts/sec → about `1.2 days`;
  `868` attempts/sec → about `3.2 hours` (10,000,000 effective PINs). The fixed
  offline PBKDF2 demo ran on the built-in `DemoLab` / `sunshine` example and
  reported `Found "sunshine" after 6 candidates` in about 2.9–3.2 seconds on the
  tablet. The checklist persisted `2 of 6 done` in SharedPreferences across a
  force-stop and relaunch, and the disclaimer card is displayed at the bottom.
  No input exists for hashes, captures, or targets.

## Device-only observations

- Two lab apps on the tablet interfere with surveying:
  - `com.signalsense.app` ("Signal Sense / Network Monitor") was actively
    cycling network modes (its screen showed 50 switches and 25 downgrades),
    turning Wi-Fi off, and taking foreground focus.
  - `lab.c2` runs a foreground service and was also flapping the Wi-Fi radio.
- With those apps disabled temporarily, Wi-Fi stayed on and the final scan
  succeeded:
  ```sh
  adb shell pm disable-user --user 0 com.signalsense.app
  adb shell pm disable-user --user 0 lab.c2
  adb shell svc wifi enable
  # ... run scan ...
  adb shell pm enable com.signalsense.app
  adb shell pm enable lab.c2
  ```
  Both apps were re-enabled after verification. Without that step, Signally
  reports `Wi-Fi is off` instead of silently returning an empty result.
- The USB/adb connection dropped several times during testing; the final run
  completed after the device reconnected.
- On this Android 8.1 ROM, `adb shell input swipe` can inject each move with a
  fresh `downTime`, which occasionally makes a swipe register as taps. UI
  interaction checks were repeated step-by-step to confirm the expected screen
  state.
- Without a SIM, `TelephonyManager.allCellInfo` still returned WCDMA cells.
- The demo launch extra (`--ez demo true`) loads synthetic observations for
  clean screenshots.

## Publishing

- Public repository: <https://github.com/00xcyd/signally>
- Tag: `v1.0.0` on release commit `c0331b23d77a18e8120b330ec4e462f5e6b1946b`
- GitHub release: <https://github.com/00xcyd/signally/releases/tag/v1.0.0>
  with `signally-1.0.0.apk` and its SHA-256 checksum attached
- `docs/fdroiddata-entry.yml` points at the GitHub repository and the `v1.0.0`
  release commit; the F-Droid merge request itself requires a GitLab account and
  has not been opened yet.

## Assets

- GitHub release asset: `signally-1.0.0.apk` (2.8 MB, release-signed)
- `fastlane/metadata/android/en-US/images/icon.png` (512 x 512)
- `fastlane/metadata/android/en-US/images/phoneScreenshots/1.png` — main demo
  screen (800 x 1187, system bars cropped)
- `fastlane/metadata/android/en-US/images/phoneScreenshots/2.png` — Learn
  lessons (800 x 1187)
- `fastlane/metadata/android/en-US/images/phoneScreenshots/3.png` — Learn
  lessons and WPS keyspace demo (800 x 1187)
- `fastlane/metadata/android/en-US/images/phoneScreenshots/4.png` — Learn
  offline demo and checklist (800 x 1187)
- `docs/ui-demo.png`, `docs/ui-learn.png`, `docs/ui-learn-tools.png` (README
  screenshots)
- `fastlane/metadata/android/en-US/{title,short_description,full_description}.txt`
- `fastlane/metadata/android/en-US/changelogs/1.txt`
- `LICENSE` (GPL-3.0)

---

# v1.0.1 verification (2026-12-19)

Version 1.0.1 (`versionCode` 2), `minSdk` 23, `targetSdk` 34. This release adds
the offline OUI vendor lookup, exports, offline map, background logging and log
viewer, cell-tower area labels, the ARTEX-inspired redesign, the new logo, and
the Sponsor link; it removes the Learn section.

## Build and artifact

- `./gradlew clean assembleRelease lintDebug` — `BUILD SUCCESSFUL`, 0 lint
  errors/fatals.
- Release APK: `app/build/outputs/apk/release/app-release.apk`, 3,630,904 bytes
  (3.5 MB).
- `apksigner verify`: v1 (JAR) and v2 verified; signer DN
  `CN=Signally, OU=Signally, O=00xcyd, C=NG`, certificate SHA-256
  `4031ccc90b69b1d53b13b8686f242ea16189aea76b0a4be1f0cf74bb239703bb`.
- SHA-256 of `signally-1.0.1.apk`:
  `0505fc1c0ed92a20b1d9bead9475f4405b12b20cf2fec336882681f434da8389`.
- `aapt2 dump badging`: `versionCode='2' versionName='1.0.1'`; permissions are
  location (fine/coarse), Wi-Fi state/change, phone state, foreground service,
  foreground service data sync, notifications, and the generated
  `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. There is **no `INTERNET`**
  permission.
- Release APK installed cleanly on the `NoteBook10Pro` (Android 8.1.0, API 27,
  `armeabi-v7a`) after uninstalling the debug build; launched to demo mode.

## Verified behaviour

- **Consent first** — fresh install shows the in-app "Before you start"
  disclosure before any permission prompt. "Not now" leaves the app usable in
  demo mode. On the debug build, Continue opened Android's runtime prompts
  (`1 of 2` location, `2 of 2` phone calls); revoking permissions and tapping
  Scan Wi-Fi showed the shorter "Permission needed" rationale before the system
  prompt again. Background logging toggle shows "Turn on background logging?"
  with Not now / Start logging; Not now leaves the service stopped.
- **ARTEX-style UI** — light neutral canvas, near-black primary action, hairline
  borders, rounded white cards, tone-coded pills, violet accent; PASSIVE badge
  and "Passive" tagline wording removed; new violet beacon logo in the header,
  adaptive launcher icon and empty state.
- **New logo** — squircle violet with white broadcast beacon; 512×512 store
  icon regenerated from the same vector.
- **Learn removed** — LearnActivity, layouts, lessons/demos/checklist strings
  and banner are gone; no Learn references remain.
- **Sponsor link** — header Sponsor pill opens
  `https://github.com/sponsors/00xcyd` in the browser (observed opening Via on
  the tablet); `.github/FUNDING.yml` added.
- **OUI vendor lookup** — demo `00:1D:7E:44:55:66` shows Cisco-Linksys, LLC;
  `F8:01:13:AA:BB:CC` shows HUAWEI TECHNOLOGIES CO.,LTD; `F4:F2:6D:1A:2B:3C`
  (TP-LINK) is recognised; locally administered MACs show
  "Randomized / private MAC".
- **Cell area labels** — offline binary table (13,480 entries: 12,423 global
  cities pop ≥ 50k from GeoNames, 1,108 Nigeria populated places/POIs, 170
  OpenStreetMap Lagos POIs/neighbourhoods, curated landmarks). Loading the
  binary table takes 538 ms on the tablet (down from 12,667 ms for the initial
  TSV prototype). Demo cells show "Near Shomolu, Lagos" in the card subtitle; a
  sample lookup at Ikeja City Mall gives "Near Ikeja City Mall, Lagos"; at
  Victoria Island "Near Victoria Island, Lagos"; University of Lagos "Near
  University of Lagos, Lagos". The cell card, expanded Area row, map summary
  and expanded details all show the label; background log JSONL entries include
  an `area` field. Map footer credits OpenStreetMap/GeoNames; attribution is in
  `assets/AREA-NOTICE.txt`.
- **Map** — the fit-before-layout zoom bug remains fixed. Grid, scale bar,
  accuracy circles, Wi-Fi (violet) and cell (blue) markers render. Live located
  scans were verified earlier with the test-only mock-location helper; real
  GNSS on this tablet still never produces a fix, and the no-fix messages are
  shown. Tapping a cell pin shows the bottom summary card ("Near Shomolu, Lagos
  · 310 / 260 · LAC 1234 · -91 dBm · 6.52410, 3.37950"); tapping the card
  expands a details panel with **Area**, MCC/MNC, LAC/TAC, Cell/PCI, signal,
  state, location and timestamp; tapping again collapses it.
- **Log viewer** — "View log" opens LogActivity listing the latest JSONL file
  newest-first with network/vendor/signal/time/location and cell area;
  Share sends the JSONL file. Verified the screen opens and back returns to the
  main screen.
- **Background logging** — switch on shows the consent dialog; Start logging
  starts the foreground service (persistent notification + Stop action) and
  appends entries (`log_append wifi=… cell=… written=… total=…`); toggling off
  stops the service; state persists across force-stop and relaunch.
- **Screenshots** — refreshed from demo mode only: `docs/ui-main.png`,
  `docs/ui-cells.png`, `docs/ui-map.png`; fastlane `1.png`–`4.png` (800×1187,
  status/nav bars cropped) and `icon.png` (512×512).

## Notes and limits

- Located-path checks rely on a test-only mock-location helper
  (`com.example.mockfix`) installed on the tablet; it is not part of the
  repository or the app and can be uninstalled.
- During verification the tablet was also being used interactively, so some
  screen states were observed live rather than through scripted taps.
- The map remains a local canvas plot with no basemap tiles in 1.0.1. The
  2D/3D/satellite/terrain basemap views and vendor device images on pins are
  planned for 1.1.0 and are not claimed here.
- The data table in `assets/areas.bin` is 320,136 bytes; `oui.tsv.gz.bin`
  remains 393,215 bytes. The release APK grew from 2.8 MB (1.0.0) to 3.5 MB.

## v1.0.1 publishing

- Release commit / tag target: `09cd309f9dc30c5290186b26d9bd668e5bf07422`
  (tag `v1.0.1`)
- GitHub release: <https://github.com/00xcyd/signally/releases/tag/v1.0.1>
  with `signally-1.0.1.apk` (3,630,904 bytes) and
  `signally-1.0.1.apk.sha256`
- `docs/fdroiddata-entry.yml` updated to version 1.0.1 (`versionCode` 2),
  commit `09cd309f9dc30c5290186b26d9bd668e5bf07422`, with AuthorName/AuthorEmail
- GitHub repository description, homepage (GitHub Sponsors), and topics
  refreshed; `.github/FUNDING.yml` added
- IzzyOnDroid submission: pending — the tracker moved to Codeberg (no credentials in this environment); ready-to-paste request is in `docs/izzyondroid-request.md` with the link to open it
