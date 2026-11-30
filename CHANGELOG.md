# Changelog

## 1.0.0
- Slideshow of Immich photos from selected albums, people or the whole library, with settings screen,
  Ken Burns effect, fades, photo info overlays, clock, home screen and screensaver support.
- Checks for new photos every few hours (4 by default, configurable or off).
- Optional schedule: show only during set hours on chosen weekdays; outside them the screen goes dark
  and turns off, and wakes again when the window starts.
- Sleep and Android settings buttons in the slideshow's controls; filter for albums and people.
- Framing: Smart (crop to fill unless that loses too much), Fill screen or Whole photo; crops keep the faces
  Immich found in view, and Ken Burns zooms in on cropped photos, drifting towards those faces.
- A floating return button over other apps (once "display over other apps" is allowed), so frames without
  home or back buttons can always get back from Android's settings or the home app chooser.
  Opening Android's own screens without it asks first.
- Pairs up photos in the wrong orientation for the screen (on by default): two portrait photos side by side
  on a landscape screen, or two landscape ones stacked on a portrait screen, without Ken Burns.
- Skips photos Immich has no previews for (still processing, or a broken upload).
- Caches photos on the device, up to a configurable share of free storage: 80% by default on photo frames,
  5% on phones.
- Keeps retrying at startup while Wi-Fi or the clock aren't ready yet.
- Power off button in the controls, on rooted devices: makes all storage read-only and says when
  the frame can be unplugged safely, for frames without a power button.
- Runs on Android 5.0 and up, including photo frames without back or home buttons.
