# Reframe

Android (Kotlin, Jetpack Compose) slideshow for Immich, for photo frames and as a screensaver, licensed GPL-3.0-or-later, package `net.vanviegen.reframe`. Build with `/opt/gradle/bin/gradle assembleDebug` (Gradle and the Android SDK come from Containerfile.dev; the `app` service serves the APK on port 8000). Pushing a `v*` tag has GitHub Actions attach the APK to a release.

- `Immich.kt`: settings (SharedPreferences) and the Immich REST client (`x-api-key` auth).
- `Slideshow.kt`: the full-screen player, shared by `MainActivity` and the screensaver (`SlideshowDream`).
- `Config.kt`: the settings screen.
- `ReturnButton.kt`, `PowerOff.kt`: for frames without home or back buttons, and without a way to shut down.
- `WakeReceiver.kt`: turns the screen back on when the schedule's hours start.

`app/debug.keystore` is committed on purpose: builds from any container must carry the same signature, or Android refuses them as updates (INSTALL_FAILED_UPDATE_INCOMPATIBLE).

Versions: bump `versionName` (semver) and `versionCode` in `app/build.gradle.kts` for user-visible changes, and add an entry to CHANGELOG.md.

## Adding support for a device

Reframe is tested on a Denver 10.1" Frameo frame, and is used on devices nobody here can test on. A change made for one device must not break any other, so:

- **Keep it to the device.** A pull request for device support changes what that device needs and nothing else: no new features, no changed defaults, no refactors or restyling along the way. Propose those separately.
- **Detect capabilities, not models.** Decide by what the device can or can't do (`PackageManager.hasSystemFeature`, an API level, whether a binary such as `su` exists, what a call returns), as the code already does for the cache size (telephony) and for powering off (`su`). Such a check also fixes the other devices with the same trait, and leaves those without it alone. Match on `Build.MANUFACTURER`/`MODEL` only where nothing observable tells the devices apart, and then in one place, with a comment saying which device needs it and why.
- **Find the cause before writing the fix.** Don't add delays, retries, swallowed exceptions or a second code path until it works on your device. Find out why it fails (logcat, `dumpsys`, the Android version's documented behavior) and fix that, so the fix holds on devices you can't try. Where the cause is a whole kind of device (no touch screen, no home button, a different Android version), handle that kind once and in general, rather than one device at a time; where several such cases pile up, a small place that says what the device can do is better than checks scattered through the code. Don't build that place before a second case needs it.
- **Leave the existing paths alone.** Where a device needs different behavior, add it beside what works, behind its check, so devices without the trait run exactly the code they ran before. Where an existing path has to change, say in the pull request why it is right for the devices it already serves.
- **Report what was tested.** The pull request says the device, its Android version, what was tried on it and how it went, and adds the device to the Devices section of README.md.
