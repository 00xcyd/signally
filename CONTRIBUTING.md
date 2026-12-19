# Contributing to Signally

Thanks for considering a contribution! Signally is a small Kotlin + XML Android
app. Please keep it lightweight, offline, and private.

## Ground rules

- **No `INTERNET` permission, trackers, analytics, ads, or accounts.**
- **Strictly passive**: no handshake capture, password cracking, WPS PIN
  attacks, deauthentication, router probing, or credential recovery.
- Keep the app small and compatible with low-end devices (`minSdk 23`,
  `armeabi-v7a`, Android 8.1 tested).
- Use Kotlin + XML/AppCompat/RecyclerView (no Compose, no new heavy
  dependencies without discussion).
- Do not add runtime access to location or phone state without an in-app
  explanation and a user action first.

## Development setup

Requirements: JDK 17, Android SDK platform 34, build-tools 34.0.0.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools

./gradlew assembleDebug lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For clean screenshots and demos use the synthetic launch extra:

```sh
adb shell am start -n org.signalscout.app/.MainActivity --ez demo true
```

## Pull requests

1. Open an issue first for anything larger than a small fix.
2. Keep changes focused; update `CHANGELOG.md` for user-visible changes.
3. Run `./gradlew assembleDebug lintDebug` (zero lint errors) and describe how
   you tested on a device or emulator.
4. Update the docs (`README.md`, `docs/USER_GUIDE.md`, `docs/PRIVACY.md`) when
   behaviour, permissions, or screens change.
5. Verify no new permissions were added to `app/src/main/AndroidManifest.xml`.

## Style

- British/neutral English in user-facing text, sentence case, clear wording.
- Reuse existing colors, drawables, and strings instead of hard-coding.
- Keep user-visible strings in `app/src/main/res/values/strings.xml`.

## Reporting bugs

Use the issue templates in `.github/ISSUE_TEMPLATE/`. For security issues see
[SECURITY.md](SECURITY.md).
