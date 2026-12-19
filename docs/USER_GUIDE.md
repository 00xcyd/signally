# Signally User Guide

Signally is a passive Wi-Fi and cell-tower survey app for Android. It reads the
scan results Android already provides, tags them with a location fix when one is
available, and keeps everything on your device.

## First launch and permissions

On first launch Signally shows a **Before you start** notice explaining what it
reads and why:

- **Location** — Android requires location permission to return Wi-Fi and cell
  scan results, and Signally also uses it to tag observations and draw your
  position on the map.
- **Phone state** — used to read cell-tower details. It is never used to
  identify you or make calls.

Tap **Continue** to see Android's permission prompts, or **Not now** to explore
the app first. You can grant permissions later; tapping Scan, Map, Logging, or
View log will bring the explanation back before the system prompt.

For best results keep **Location** turned on in Android settings (GPS or
high-accuracy mode). Some Android 8.x devices return no Wi-Fi results at all
when location services are off.

## Main screen

- **Scan Wi-Fi** — runs a Wi-Fi scan and shows every network Android reports:
  SSID, BSSID, channel, frequency, signal strength, security, and flags.
- **Scan cell** — runs a cell scan and shows the serving and neighbouring
  cells (network type, MCC/MNC, LAC/TAC, cell identity/PCI, signal, and
  registered/neighbour state). Located cell towers also show their area, for
  example "Near Ikeja City Mall, Lagos".
- **Map** — opens the offline map of located observations.
- **Export** — opens the export chooser.
- **Background logging** — the card with the switch. It shows the current
  state, how many entries have been logged, and a **View log** button.
- **Sponsor** — opens <https://github.com/sponsors/00xcyd> in your browser.

The three summary cards at the top count Wi-Fi networks, cell towers, and weak
flags for the current scan results.

### Observation cards and flags

Each result is shown as a card with the network or cell name, a subtitle
(BSSID, channel, security for Wi-Fi; LAC/TAC and cell for cells), signal
strength, and a quality label. Tap a card to expand the full details, including
the **Vendor** row. Tap it again to collapse.

- **Green** — WPA2 or WPA3 security, or a registered cell.
- **Amber** — WPA mixed mode, WPS, or TKIP; fair signal.
- **Red** — Open or WEP networks; weak signal.

### Vendor lookup

The vendor comes from a bundled copy of the IEEE MA-L registry (40,747 BSSID
prefixes) and works entirely offline. If the second-least-significant bit of the
first BSSID octet is set, the address is locally administered, and Signally
shows **Randomized / private MAC** instead of guessing a vendor.

### Cell tower area labels

For each located cell observation Signally looks up the nearest landmark (mall,
market, university, stadium, airport, attraction), neighbourhood, or city in a
compact offline table (built from OpenStreetMap and GeoNames data) and shows a
label such as **Near Ikeja City Mall, Lagos**, **Near Victoria Island, Lagos**,
or **Near Shomolu, Lagos**. The label appears in the cell card subtitle, in the
expanded **Area** row, on the map's selection card, and as the `area` field in
background log entries. Cells without a location fix show "No location fix" and
have no area.

## Offline map

The map is drawn on a local canvas — there is no tile server and no network
access.

- Drag to pan, pinch to zoom, double-tap to zoom in, and use **Fit** to frame
  all located observations and your position.
- **Locate** asks the device for a fresh location fix. Opening the map does the
  same automatically and gives up after 20 seconds; tapping Locate waits up to
  60 seconds. A fix up to 5 minutes old is reused immediately.
- **You** is the device's own position with an accuracy circle. Wi-Fi markers
  are violet, cell markers are blue; observations without coordinates stay off
  the map but remain in the list.
- Tap a marker to select it. The bottom card shows a short summary (vendor,
  BSSID, channel, security, signal, coordinates for Wi-Fi; carrier codes, LAC,
  signal, coordinates for cells). Tap the card (or its chevron) to expand the
  full details — SSID, BSSID, vendor, channel/frequency, signal, security,
  flags, location with accuracy, and timestamp. Tap again to collapse.

If no fix is available the map shows a no-fix message and existing located pins
still display. Readings scanned without a fix are never pinned to a guessed
location.

## Exports

Tap **Export** and choose one of:

| Format | What it contains |
| --- | --- |
| CSV | One row per observation with the visible columns, including `vendor`. |
| GeoJSON | A `FeatureCollection` of Point features with observation properties. |
| KML | Opening in any map app shows pins with names and descriptions. |
| Background log (JSONL) | The latest daily log file from background logging. |

The generated file is saved to the app's external files directory
(`Android/data/org.signalscout.app/files/exports/`) and handed to the Android
share sheet. Nothing is uploaded by Signally.

## Background logging

Turn on the switch in the **Background logging** card. Signally first explains
that it will scan every 15 minutes, tag observations with location, and append
them to a file on the device, then asks you to confirm.

- A persistent notification shows the current interval, entry count, and a
  **Stop** action.
- Each scan appends one JSON object per observation to
  `Android/data/org.signalscout.app/files/logs/survey-YYYYMMDD.jsonl`.
- If location services are off, the scan is skipped and the notification says
  so.
- Android 13+ also asks for notification permission; if you decline, logging
  still runs but Android hides its notification.
- Logging resumes after a force-stop or reboot when you open the app again, as
  long as the switch was left on.

Tap **View log** to read the latest log file in the app: entries are listed
newest first with network name, vendor/BSSID/channel/security (or MCC/MNC/LAC/
cell), signal strength and quality, time (UTC), and coordinates. **Share** sends
the raw JSONL file through the Android share sheet.

## Location fixes

A fresh location fix is requested while Wi-Fi, cell, and map requests run; the
newest recent fix is attached to observations. If no fix is available, scans
still list networks and cells and explicitly say "no location fix" — those rows
have no coordinates and are not drawn on the map.

Battery note: the GNSS receiver is only requested while a scan or Locate is
active (or while background logging's periodic scan runs). The app does not
hold an always-on location listener.

## Troubleshooting

- **"Wi-Fi is off"** — turn Wi-Fi on and scan again.
- **"Location services are off" / no results** — enable Location in Android
  settings; Android hides scan results otherwise.
- **Map says "No location fix"** — move where the device can see the sky, tap
  **Locate**, then run a new scan. Readings taken earlier without a fix are not
  retroactively placed.
- **No vendor shown** — the BSSID may be locally administered (randomized) or
  absent from the bundled IEEE registry; it is shown as "Randomized / private
  MAC" or "Unknown vendor".
- **Background log empty** — turn on background logging and wait for the first
  scan (it runs immediately, then every 15 minutes). Check that Location is on.

## Safety and scope

Signally is strictly passive: it does not connect to networks, capture
handshakes, crack passwords, test WPS PINs, or probe routers. Use it only on
networks and devices you own or are authorized to assess.
