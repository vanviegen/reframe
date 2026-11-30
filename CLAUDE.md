# Immich Frame

Android (Kotlin, Jetpack Compose) photo-frame slideshow for Immich. Build with `/opt/gradle/bin/gradle assembleDebug`
(Gradle and the Android SDK come from Containerfile.dev; the `app` service serves the APK on port 8000).

- `Immich.kt`: settings (SharedPreferences) and the Immich REST client (`x-api-key` auth).
- `Slideshow.kt`: the full-screen player, shared by `MainActivity` and the screensaver (`SlideshowDream`).
- `Config.kt`: the settings screen.

`app/debug.keystore` is committed on purpose: builds from any container must carry the same signature,
or Android refuses them as updates (INSTALL_FAILED_UPDATE_INCOMPATIBLE).

Versions: bump `versionName` (semver) and `versionCode` in `app/build.gradle.kts` for user-visible changes,
and add an entry to CHANGELOG.md.
