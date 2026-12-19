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

---

# v1.1.0 verification (2026-12-19)

Version 1.1.0 (`versionCode` 3), `minSdk` 23, `targetSdk` 34. Adds the
interactive multi-view offline map (2D, 3D, Satellite, Terrain), device
artwork on map pins, and numbered marker clusters.

## Build and artifact

- `./gradlew clean assembleRelease lintDebug` — `BUILD SUCCESSFUL`, 0 lint
  errors/fatals.
- Release APK: 4,429,545 bytes (4.2 MB); v1 (JAR) and v2 signatures verified;
  same signer certificate SHA-256
  `4031ccc90b69b1d53b13b8686f242ea16189aea76b0a4be1f0cf74bb239703bb`.
- SHA-256 of `signally-1.1.0.apk`:
  `a076659e96b35b11c6da0ab6c827d35fddfc9905f93ed1f7f12558d87d5efd7e`.
- `aapt2 dump badging`: `versionCode='3' versionName='1.1.0'`; no `INTERNET`
  permission.
- Clean release APK installed on the `NoteBook10Pro` (Android 8.1, API 27,
  `armeabi-v7a`); in-app privacy notice shown, location + phone-state
  permissions granted through Android's prompts, demo mode loaded, no crash in
  logcat.

## Map verification (demo data, 5 synthetic observations)

- **2D** — Web Mercator grid and labels, WiFi/cell device badges, accuracy
  circles, scale bar, Fit. Two nearby cells merge into a cluster bubble `2`;
  single taps select markers and the card expands/collapses as before.
- **3D** — perspective ground plane with horizon, converging grid, accuracy
  ellipses, 3D pins (device artwork in heads), north compass, tilt 54° and
  bearing -24°. Two-finger rotation changes bearing and pinch zooms (code path
  implemented; scripted two-finger gestures were not injected via adb — manual
  gesture check recommended). Tapping pins in 3D hit-tests the pin head.
- **Satellite** — entering the mode auto-frames a 28 km span around the
  observations: the bundled NASA Landsat z12 Lagos mosaic displays the lagoon,
  coast and city texture, with a numbered cluster bubble `5` for the overlapped
  demo points and the imagery attribution line. Tapping the cluster zoomed in
  2.2x (to 12.7 km) as designed; zoom-in is capped at a 6 km span.
- **Terrain** — same regional framing with the NASA ASTER GDEM shaded-relief
  mosaic (coast/relief visible) and relief attribution; zooming in shows the
  expected mosaic softness.
- **Switching back to 2D** — after the auto-regional raster view, switching to
  2D refits the survey points and markers/device icons are shown individually
  or clustered as needed.
- **Device artwork** — bundled original artwork: generic router (Cisco,
  TP-Link, unknown), Huawei router (HUAWEI vendors), ZTE router (ZTE vendors),
  cell tower for cells. Demo `Cafe Guest`/`HomeNet` show generic routers,
  `Open Plaza` shows the Huawei router, cells show towers, inside circular
  badges with kind-colored rings.
- **Clusters** — overlapping pins collapse to a black count bubble; tapping
  zooms in. Verified in Satellite/Terrain (count 5) and 2D (count 2).

## Design and data notes

- New assets: `sat_world.jpg` (1024², NASA Blue Marble), `sat_lagos.jpg`
  (1536×1024, Landsat WELD annual z12), `terrain_world.jpg` (1024², ASTER
  shaded relief), `terrain_lagos.jpg` (1536×1024, ASTER z12), device icons
  (`dev_*.png`, 96²). Total bundled map assets ≈ 0.76 MB; release APK grew from
  3.5 MB to 4.2 MB.
- Raster bounds for the Lagos mosaic: 2.7246°E–4.0430°E, 6.1406°N–7.0137°N
  (Web Mercator z12 tiles x 2079..2093, y 1968..1977).
- The world rasters are low-resolution overviews; detailed imagery/relief is
  bundled only for the Lagos region. The Atlas (Rust/PMTiles/HTTP) stack is not
  embedded because the app has no `INTERNET` permission and no server; local
  map-pack import / Atlas-style vector tiles remain on the roadmap.
- Attribution: `assets/IMAGERY-NOTICE.txt` (NASA GIBS sources) and
  `assets/AREA-NOTICE.txt` (OSM/GeoNames); shown in the map card per mode.
- Refreshed screenshots: `fastlane/.../phoneScreenshots/1.png`–`5.png`
  (main, cells with area label, 3D map, Satellite, Terrain); docs
  `ui-main.png`, `ui-cells.png`, `ui-map.png`, `ui-map-satellite.png`,
  `ui-map-terrain.png`.

## v1.1.0 publishing

- Release commit / tag target: `3ab0a92bd98f798fd67e879513b791022fce53a2`
  (tag `v1.1.0`)
- GitHub release: <https://github.com/00xcyd/signally/releases/tag/v1.1.0>
  with `signally-1.1.0.apk` (4,429,545 bytes) and
  `signally-1.1.0.apk.sha256`
- `docs/fdroiddata-entry.yml` updated to version 1.1.0 (`versionCode` 3),
  commit `3ab0a92bd98f798fd67e879513b791022fce53a2`
- IzzyOnDroid request text updated to 1.1.0 in `docs/izzyondroid-request.md`
  (submission still pending: Codeberg credentials are not available here)

---

# v1.1.1 verification (2026-12-19)

Version 1.1.1 (`versionCode` 4), `minSdk` 23, `targetSdk` 34. Adds Greater
Accra (Ghana) area data and NASA satellite/terrain mosaics, and switches demo
data to synthetic Accra coordinates.

## Build and artifact

- `./gradlew clean assembleRelease lintDebug` — `BUILD SUCCESSFUL`, 0 lint
  errors/fatals.
- Release APK: 4,893,491 bytes (4.7 MB); v1 (JAR) and v2 signatures verified;
  signer certificate SHA-256
  `4031ccc90b69b1d53b13b8686f242ea16189aea76b0a4be1f0cf74bb239703bb`.
- SHA-256 of `signally-1.1.1.apk`:
  `f4ee6d138dd2d16c0bf38771d4fdebc8a0d8a1921cd930d4102550c2c9c8ce3f`.
- `aapt2 dump badging`: `versionCode='4' versionName='1.1.1'`; no `INTERNET`
  permission.

## Ghana data verification

- **Area table** (`assets/areas.bin`, 14,119 entries, 337,469 bytes) rebuilt
  with GeoNames GH populated places/POIs, OpenStreetMap Accra
  suburbs/neighbourhoods/malls/markets/universities/stadiums/selected
  attractions, and curated Accra landmarks. Lookup checked directly against the
  shipped binary:
  - Accra Mall → `Near Accra Mall, Accra`
  - Airport Residential Area → `Near Airport Residential Area, Accra`
  - Osu → `Near Osu, Accra`; Osu Castle → `Near Osu Castle, Accra`
  - University of Ghana (Legon) → `Near University of Ghana, Accra`
  - East Legon → `Near East Legon, Accra`
  - Makola Market → `Near Makola Market, Accra`
  - Labadi Beach → `Near Labadi Beach, Accra`
  - Tema → `Near Tema, Accra`; Kumasi → `Near Kumasi`
  - Lagos entries retained (Shomolu → `Near Shomolu, Lagos`, Ikeja City Mall →
    `Near Ikeja City Mall, Lagos`).
- **Imagery** — downloaded NASA GIBS z12 tiles for the Greater Accra bbox
  0.62°W–0.26°E, 5.27°N–5.88°N (tile range x 2041..2050, y 1981..1987):
  Landsat WELD annual true colour (70/70 tiles) and ASTER GDEM shaded relief
  (70/70 tiles). Stitched to 1536×1075 JPEGs `sat_ghana.jpg` (277 KB) and
  `terrain_ghana.jpg` (165 KB); previews confirm the Accra/Tema coastline,
  lagoon/Volta area and relief hills. `SurveyMapView` draws the Ghana mosaic
  over the world raster in Satellite and Terrain modes using normalized Web
  Mercator bounds, alongside the existing Lagos mosaic.
- **Demo mode** — synthetic observation coordinates moved to the Accra Mall
  area (5.6224, -0.1730 etc.) so demo area labels show Accra rather than Lagos.
- **Notices** — `AREA-NOTICE.txt` and `IMAGERY-NOTICE.txt` updated for Ghana
  and Nigeria coverage.

## Device verification status

- The test tablet went to sleep and is PIN-locked (`mWakefulness=Asleep`, lock
  screen PIN entry), so the 1.1.1 debug/release builds could not be launched or
  screenshot-verified on-device during this update. The debug 1.1.1 build was
  installed before the device locked (permissions granted); launching waited on
  the lock screen.
- Nigeria-specific demo screenshots (`ui-cells`, 3D/satellite/terrain, and
  fastlane 3–5) were removed from docs and fastlane; the README/store now keeps
  the country-neutral main screen and a 2D map capture until fresh Accra
  captures can be taken on-device.
- Next on-device pass: unlock the tablet, launch demo mode, confirm cell cards
  read "Near Accra Mall, Accra", open Map → Satellite/Terrain to see the
  Greater Accra mosaics, and recapture the 3D/Satellite/Terrain screenshots.

## v1.1.1 publishing

- Release commit / tag target: `1f0a883bdad8a80b1baad79c851d1e2da7bd7fae`
  (tag `v1.1.1`)
- GitHub release: <https://github.com/00xcyd/signally/releases/tag/v1.1.1>
  with `signally-1.1.1.apk` (4,893,491 bytes) and
  `signally-1.1.1.apk.sha256`
- `docs/fdroiddata-entry.yml` updated to version 1.1.1 (`versionCode` 4),
  commit `1f0a883bdad8a80b1baad79c851d1e2da7bd7fae`
- IzzyOnDroid request updated to 1.1.1 (`docs/izzyondroid-request.md`)
