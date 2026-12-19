# Changelog

All notable changes to Signally are documented here. Releases follow
[Semantic Versioning](https://semver.org/).

## [1.0.1] - 2026-12-19

A major feature and redesign release. `versionCode` 2, `minSdk` 23,
`targetSdk` 34.

### Added

- **Offline OUI vendor lookup** — bundled IEEE MA-L registry (40,747 BSSID
  prefixes) identifies the vendor for Wi-Fi observations. Locally administered
  MACs are flagged as "Randomized / private MAC".
- **Cell area labels** — every located cell tower shows a readable area such as
  "Near Ikeja City Mall, Lagos" or "Near Shomolu, Lagos". The compact offline
  landmark/neighbourhood/city table (OpenStreetMap, GeoNames) is bundled and
  also added to background log JSONL entries (`area`).
- **Export formats** — choose CSV (now with a `vendor` column), GeoJSON, KML,
  or the background log (JSONL) from the Export dialog. All formats open the
  Android share sheet.
- **Offline map** — interactive canvas plot with coordinate grid, scale bar,
  accuracy circles, pan, pinch-to-zoom, double-tap zoom, and a "You" marker
  driven by a fresh device location request. Pins are tappable: the bottom card
  shows a summary and expands to the full observation details.
- **Background logging** — opt-in foreground service scans every 15 minutes and
  appends observations to a daily JSONL file in app storage, with a persistent
  notification and Stop action. Logging resumes on app start if it was left on.
- **In-app log viewer** — "View log" on the background logging card opens a
  readable list of logged entries (network, vendor, signal quality, time, and
  location) with a Share button.
- **Consent-first permission flow** — an in-app disclosure explains location
  and phone-state access before Android's permission prompts appear. Background
  logging has its own confirmation dialog. "Not now" leaves the app usable.
- **Active location fixing** — scans and the map request fresh fixes while
  running and fall back to a recent cached fix (up to 5 minutes old). Clear
  status messages explain when there is no fix.
- **GitHub Sponsors link** — a Sponsor button in the header opens
  <https://github.com/sponsors/00xcyd> in the browser.
- **Project documentation** — user guide, privacy policy, support, security
  policy, contributing guide, issue templates, and `FUNDING.yml`.

### Changed

- **New visual identity** — light, clean ARTEX-inspired interface: neutral
  canvas, near-black primary actions, hairline borders, rounded white cards,
  tone-coded status pills, and a single violet accent.
- **New logo** — violet squircle with a white broadcast beacon mark; new
  adaptive launcher icon and matching empty-state illustration.
- **Header** — removed the PASSIVE badge and the "Passive" wording from the
  tagline in favour of the Sponsor link.
- **Permission and logging dialogs** restyled to match the new theme.

### Removed

- **Learn / "Wi-Fi security, explained" section** — the banner, lessons, demos,
  and checklist screens were removed to keep the app focused on surveying.

## [1.0.0] - 2026-12-18

Initial release: teal UI with expandable observation cards, animated scan
progress, passive Wi-Fi and cell-tower scanning, weak-configuration flags, CSV
export, and a built-in Learn section.

[1.0.1]: https://github.com/00xcyd/signally/releases/tag/v1.0.1
[1.0.0]: https://github.com/00xcyd/signally/releases/tag/v1.0.0
