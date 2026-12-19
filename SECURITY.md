# Security Policy

## Reporting a vulnerability

Please report security issues privately:

- Email <00xcyd@proton.me>, or
- Open a draft security advisory at
  <https://github.com/00xcyd/signally/security/advisories/new>.

Include the affected version, device/Android version, reproduction steps, and
the impact you believe it has. Do not include real network credentials.

Signally has no server infrastructure and no network permission, so the most
relevant classes of issues are local: permission-gating bugs that access
location or phone state without consent, path traversal in import/export file
handling, exported components that should not be exported, or crashes from
malformed local files.

## Supported versions

Only the latest release receives security fixes.

| Version | Supported |
| --- | --- |
| 1.0.1 | Yes |
| 1.0.0 | No |

## Scope notes

- Signally is strictly passive. Reports asking for handshake capture, WPS PIN
  testing, deauthentication, or router probing are out of scope and will not be
  added.
- The app intentionally has no `INTERNET` permission. Changes that add network
  access or trackers are out of scope.
