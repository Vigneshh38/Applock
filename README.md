# AppLock

Android app lock for OnePlus / any Android 8+ phone. Kotlin, no ads, nothing leaves the phone.

## Features
- **4 lock types, chosen per app:** PIN, Pattern, Password, Fingerprint/Face
- **Own code per app** (optional) — e.g. WhatsApp has its own PIN, Gallery has its own pattern
- **Locks every time** the app opens, and again after the screen turns off
- **Intruder selfie** — silent front-camera photo after wrong tries (you pick 1/2/3/5)
- **Fake crash screen** — shows "App keeps stopping"; long-press the box to reach the real lock
- **Uninstall protection** — device admin + guard on Settings pages (uninstall, force stop, turn off Accessibility)
- **New app prompt** — notification with a "Lock it" button when you install an app
- **Main PIN backup** — "Forgot? Use main PIN" on every lock
- 30-second wait after every 5 wrong tries

## How detection works (why it doesn't miss)
1. **Accessibility service** — told instantly when any app opens (main way).
2. **Usage access checker** — backup, checks every 0.3 s if Accessibility is ever off.
3. **Foreground notification** — keeps OxygenOS from killing AppLock.
4. **Screen off** — every app relocks; the lock is put on top before you unlock the phone.

## Build
Every push to `main` builds a signed APK with GitHub Actions → see **Releases**.
Local: `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.

The signing key (`app/release.jks`) is kept in this private repo so updates install over the old version without losing settings. Keep the repo private.
