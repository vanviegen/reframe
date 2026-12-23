# Changelog

## 1.1.0

- On TVs without a screensaver picker, *Use as screensaver* becomes a switch once Reframe is allowed to set the screensaver (`adb shell pm grant net.vanviegen.reframe android.permission.WRITE_SECURE_SETTINGS`); on TVs the setting says so.
- The slideshow's controls can be used with a TV remote: opened with a key, they take focus, the arrow keys move between them with a ring around the focused one, and Back closes them.
- On devices without a touch screen, the arrow keys move over the settings' text fields without opening the keyboard, with a ring around the selected one; Center opens it.
- In the server settings, Enter in the address field moves on to the API key, and Enter in the API key field connects.

## 1.0.0

- First release as Reframe.
