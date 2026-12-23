# Reframe

**A slideshow of your own [Immich](https://immich.app) library, for Android photo frames and as a screensaver.**

Reframe shows photos from your self-hosted Immich server, full-screen. You choose the albums and people to show, and new photos appear by themselves. It has two uses:

- **On a photo frame**, it replaces the stock software. Cheap Frameo frames become Immich frames, with no cloud account and no phone app to send photos to them.
- **As Android's screensaver** on your phone, tablet or Android TV, it shows your photos while the device is idle or charging.

It runs on Android 5.0 and up.

<p><img src="docs/overlay.jpg" width="67.6%" alt="The slideshow's controls, shown on a tap">&emsp;<img src="docs/slideshow.jpg" width="26.4%" alt="A portrait frame, with the clock"></p>

## What it does

<img src="docs/settings.png" align="right" width="240" alt="The settings screen">

- Shows photos from the albums and people you choose, or from your whole library.
- Crops photos to fill the screen while keeping faces in view, with optional slow zoom (Ken Burns) and fades between photos.
- Optionally pairs up photos that don't match the screen's orientation: on a landscape screen, two portrait photos are shown side by side.
- Optionally shows the date, place and caption of each photo, plus a clock.
- Can show photos only at set hours and turn the screen off outside them.
- Caches photos on the device. Saves bandwidth and the slideshow keeps going when the network doesn't.
- Works on frames without buttons: it can be the home screen, and a tap brings up its controls. On rooted frames (surprisingly that's often the case out-of-the-box!) it offers a safe shutdown, which the official Frameo software curiously lacks.

## Devices

Reframe has been tested on a **Denver 10.1" Frameo frame**. Many other Frameo-based frames should work too, as they are mostly the same hardware under different brands.

It also runs as the screensaver on a **Philips TPM191E** TV (Android 12). Its settings offer no screensaver choice, so allow Reframe to set it with adb, as under [Installing as a screensaver](#installing-as-a-screensaver).

**Tried it on your device? Please [open an issue](../../issues/new) and say how it went, even if everything worked.** Reports that it works are as useful as bug reports: they tell others which devices to get. If something doesn't work, you're welcome to point a coding agent at this project and your device to add proper support. [AGENTS.md](AGENTS.md) tells it how to do that without breaking other devices.

## Installing on a photo frame

You need [adb](https://developer.android.com/tools/releases/platform-tools) on a computer, with the frame connected over USB.

1. **Enable ADB.** Many Frameo frames have it on already. If `adb devices` doesn't list yours, go to the frame's *Settings → About*, join the *Beta program*, and switch on *ADB access* ([Frameo's instructions](https://support.frameo.com/hc/en-us/articles/6126183308434--How-to-Enable-ADB-on-Your-Frame)).
2. **Install** the APK from the [latest release](../../releases/latest):
   ```sh
   adb install -r reframe-v1.0.0.apk
   ```
3. **Launch** it. Frameo has no app drawer, so start it with adb:
   ```sh
   adb shell monkey -p net.vanviegen.reframe -c android.intent.category.LAUNCHER 1
   ```
4. **Connect to Immich**: enter your server's address and an API key. The settings screen tells you how to create the key and which permissions it needs. Then choose albums or people and press *Start slideshow*.
5. **Make it the home screen**, so the frame starts the slideshow when it's switched on: in Reframe's settings, under *Device*, switch on *Use as home screen*, then pick Reframe and *Always*. Switching it off again brings Frameo back.

## Installing as a screensaver

1. **Install** the APK from the [latest release](../../releases/latest): open it on the device (allowing installs from unknown sources when asked), or use `adb install` as above.
2. **Open Reframe** and connect to Immich, as in step 4 above.
3. **Pick it as the screensaver**: in Reframe's settings, under *Device*, tap *Use as screensaver* and choose Reframe. Android starts the screensaver when the device is idle, and on phones and tablets only while charging or docked, depending on the *When to start* setting.

   Some TVs (Google TV among them) don't let you choose a screensaver. There, allow Reframe to set it with adb, after which *Use as screensaver* becomes a switch:
   ```sh
   adb shell pm grant net.vanviegen.reframe android.permission.WRITE_SECURE_SETTINGS
   ```

## Building

```sh
gradle assembleDebug
```

This needs JDK 17, the Android SDK (platform 35) and Gradle 8.11. `Containerfile.dev` builds an image that has all of them.

## License

[GPL-3.0-or-later](LICENSE). You may use, change and share Reframe. If you distribute it, changed or not (for example on a frame you sell), you must offer its source under the same license and let your users install their own modified versions.
