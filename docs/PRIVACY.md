# Signally Privacy Policy

Last updated: 2026-12-19

Signally is an offline Wi-Fi and cell-tower survey app. It does not have the
Android `INTERNET` permission, does not contain advertising, analytics, or
tracker libraries, and does not create accounts.

## What Signally reads

| Data | When | Why | Where it goes |
| --- | --- | --- | --- |
| Wi-Fi scan results (SSID, BSSID, channel, frequency, signal, security/flags) | When you tap Scan Wi-Fi, open the map's Locate, or background logging runs | To list and survey nearby networks | Kept in memory for the current session; written to files only when you export or background logging is on |
| Cell-tower information (network type, MCC/MNC, LAC/TAC, CID/PCI, signal, state) | When you tap Scan cell or background logging runs | To list and survey nearby cells | Same as above |
| Location (latitude, longitude, accuracy) | When you scan, open the map, tap Locate, or background logging runs | Android requires location permission for Wi-Fi/cell scan results; location tags observations and places your position on the map | Attached to observations in memory, exports, or background logs |
| Phone state | During cell scans | Cell-tower details on Android 8.x | Not stored separately |

Location tags are matched locally against a bundled area table (derived from
OpenStreetMap and GeoNames) to show labels such as "Near Ikeja City Mall,
Lagos". This lookup is done on the device; coordinates are never sent anywhere.

The in-app **Before you start** disclosure explains Location and Phone state
before Android's runtime permission prompts appear. Background logging shows a
separate confirmation dialog before it starts.

## Where data is stored

Everything is stored on the device:

- **Export files**: `Android/data/org.signalscout.app/files/exports/`
- **Background logs**: `Android/data/org.signalscout.app/files/logs/survey-YYYYMMDD.jsonl`
- **Preferences**: app-private SharedPreferences (privacy acknowledgement,
  background logging state and entry counter, checklist-free)

Signally does not transmit any of this data. Files leave the device only when
you choose to share them through Android's share sheet (for example, to a mail
or cloud app you pick). Uninstalling the app or clearing its storage removes
the files.

## Bundled map imagery

The satellite and terrain views use map imagery bundled inside the APK:
NASA Blue Marble Next Generation and NASA Landsat WELD regional mosaic (Lagos)
and NASA ASTER GDEM shaded relief. They are drawn locally; no map tiles are
requested from the network. Device marker artwork is original local artwork.

## Permissions

| Permission | Purpose |
| --- | --- |
| `ACCESS_FINE_LOCATION` | Required by Android to return Wi-Fi and cell scan results; tags observations and the map's "You" marker. |
| `ACCESS_COARSE_LOCATION` | Compatibility with older Android releases. |
| `ACCESS_WIFI_STATE` | Read Wi-Fi scan results. |
| `CHANGE_WIFI_STATE` | Request a Wi-Fi scan. |
| `READ_PHONE_STATE` | Read cell-tower information on devices that require it. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Run the opt-in background logging service. |
| `POST_NOTIFICATIONS` (Android 13+) | Show the background logging notification. |

There is deliberately **no** `INTERNET` permission and no request for storage,
contacts, camera, microphone, or accounts.

## Location requests

Location fixes are requested only while a scan or map locate or a background
logging scan is running, and a cached fix up to five minutes old may be reused.
Signally stops listening when the operation ends or the screen is paused.

## Children and third parties

Signally has no accounts, no ads, and no third-party SDKs that collect data. The
only third-party destinations linked from the app are the GitHub Sponsors page
(opened in your browser when you tap Sponsor) and the project's GitHub pages in
documentation.

## Contact

Questions or requests: open an issue at
<https://github.com/00xcyd/signally/issues> or email
<00xcyd@proton.me>.
