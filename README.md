# Camera Island

**English** | [한국어](README.ko.md) | [日本語](README.ja.md) | [中文](README.zh.md)

An Android app that puts an iPhone-style Dynamic Island around the camera hole of a Pixel phone.
Notifications from the apps you choose, the song that's playing, and ongoing tasks such as timers show up on the island.
Made for the Pixel 8 Pro (Android 17). The app is available in English, Korean, Japanese and Chinese.

## What it shows
- New notifications from the apps you choose (for chat apps like KakaoTalk, the sender and the latest message)
- Music that's playing: album art, title and a waveform. Expanded: playback position and controls
- Ongoing tasks: timers, downloads, navigation and calls (including Android 17 timers)
- Silent / vibrate / sound, earphones connected
- When two things are going on, the second one appears as a small circle next to the island
- With **Turn off pop-up notifications**, notifications no longer drop down from the top of the screen while the island is on (they stay in the shade). Incoming calls, alarms and timers that go off appear on the island with Answer / Decline and other buttons. The pop-ups come back automatically during full-screen apps, in landscape, or when the island is turned off. This changes a system setting, so it needs the adb permission described under Install.

Notifications blocked by Do Not Disturb, silent notifications, and notifications that arrive while the screen is off are not shown.
The island hides during full-screen video and games, and in landscape.

## Install
Installing an APK downloaded in the browser is blocked by Play Protect because the app asks for notification access, so install it from a PC with **adb**.

1. **Prepare the PC**: download [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) and unzip it.
2. **Get the APK**: download `PixelIsland.apk` from this repository's [Releases](https://github.com/kikicrew/PixelIsland/releases) into the same folder.
3. **Turn on USB debugging** (only while installing):
   Settings → About phone → tap Build number 7 times → Settings → System → Developer options → USB debugging
4. **Connect over USB** and allow "Allow USB debugging?" on the phone.
5. **Run in a terminal on the PC** (inside the platform-tools folder):
   ```
   adb install -r PixelIsland.apk
   ```
   On Windows, type `.\adb` instead of `adb`.
   To turn off the system's own pop-up notifications while the island is on (optional, once):
   ```
   adb shell pm grant com.my.island android.permission.WRITE_SECURE_SETTINGS
   ```
   If you uninstall or force-stop the app while pop-ups are off, they can stay off. Turn them back on with `adb shell settings put global heads_up_notifications_enabled 1`.
   Before uninstalling, switch **Turn off pop-up notifications** off in the app.
6. When it's done, you can turn USB debugging and developer options off again.

## First setup
1. Open the app, tap **Allow** next to **Notification access**, and turn on Camera Island.
2. Tap **Allow** next to **Display over other apps** and turn it on.
3. Under **Apps to show**, turn on the apps you want.
4. Tap **Send a test notification**, go to the home screen, and the card appears on the island 3 seconds later.

## Gestures
The island sits inside the status bar, and Android gives touches there to the status bar.
So while the island is showing something, **touch just below it**.

- Tap / pull down: expand (long-press a notification card to read all of it)
- Buttons in the card: open the app, answer or decline a call, pause a timer and more
- Swipe up / tap outside: collapse
- Swipe left or right: swap the two items

## Privacy
Notification content is used only on your phone while it is shown on the island. It is never stored or sent anywhere, and the app has no internet permission. See [PRIVACY.md](PRIVACY.md).

## Build
GitHub Actions builds the APK on every push and publishes it to Releases (`build-N`).
To build locally, open the project in Android Studio (AGP 8.10, Kotlin 2.0, compileSdk 36, minSdk 30, no AndroidX).
The Android build tools reject project paths that contain non-ASCII characters on Windows.

## License
[PolyForm Noncommercial 1.0.0](LICENSE): free for personal, study, research, and other noncommercial use.
Commercial use is not allowed.
