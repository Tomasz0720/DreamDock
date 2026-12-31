# Development

DreamDock is plain Java 8 and OpenGL ES 3, with no libraries apart from the bundled Shizuku API.

## Build with Android Studio

1. Open the repository's folder in Android Studio and let it sync. It uses Gradle 8.9 and Android Gradle plugin 8.7.3.
2. Install the Android 14 (API 34) SDK if it asks.
3. Connect a phone and press **Run**.

## Build without Gradle

`scripts/build-apk.sh` needs a JDK, `aapt`, `aidl`, `dalvik-exchange`, `zipalign` and `apksigner`. These are packages on Debian and Ubuntu.

```bash
ANDROID_JAR=/path/to/android-34/android.jar sh scripts/build-apk.sh
```

This writes `DreamDock.apk` in the main folder.

## Signing

Your own builds are signed with your own key, so Android won't install them over the APK in `release/`. Uninstall that one first. To sign with a particular key, set `KEYSTORE` and `KEYSTORE_PASS`. Never commit a key.

## Version number

It is in four places: `app/build.gradle`, `scripts/build-apk.sh`, `MainActivity` and `core/World.VERSION`.

## Code

Paths are inside `app/src/main/java/com/dreamdock/`, except the last.

- `core/`: everything drawn in VR. `World` (home, dock, windows, input), `Scenery` (places, time of day, blur for glass), `Glass` (panels), `Apps` (built-in panels), `Vnc`, `Lens`, `StereoView`.
- `WebContent`, `AppContent`, `MovieContent`: what runs inside windows.
- `Notices`: music and notifications. `Phone`: app list and 360° photos. `AppHost`: Shizuku connection.
- `HeadTracker`, `core/Fusion`: head rotation from the gyroscope; the phone's own reading only corrects tilt, so the view can't jump sideways.
- `HeadsetWatcher`, `StoreLinkActivity`: the headset's NFC tag. `ControllerLink`: Bluetooth.
- `rikka/`, `moe/`: Shizuku API, MIT licence, see `rikka/LICENSE-Shizuku-API.txt`; annotations and lambdas removed.

## Design notes

### Head tracking and spatial sound
Uses this app's own head tracking, not the earbuds'. Web players go through a level and treble control for each ear (`WebContent.SPATIAL`); videos on the phone get per-ear level and treble (`Spatial`, `EarShade`). Protected media is left alone.

### Browser
All tabs of a window share one display (`WebContent.Tab`). Holding on text starts Android's own selection with its menu hidden, and VR shows the buttons; they send Ctrl+C and so on. `WebSound` mutes a page through the interface WebView keeps for androidx.webkit.

### Controller calibration
Three clicks work out how the controller is held (`Pointer.grip`) and which way it turns.

### Both eyes
`StereoView` checks both eyes shortly after VR starts and switches to a simpler way of drawing if one is empty. *Copy display details* on the phone screen shows what it found.

### Phone apps
Without Shizuku, apps that have a website (the list is in `Phone.SITES`) open as that website in the browser. Shizuku needs developer options, which some banking apps object to.

Android only lets the shell user show other apps on a private display. `ShellService` runs as that user through [Shizuku](https://shizuku.rikka.app) and draws straight into the window. Nothing goes over the network. On Android 17 use a Shizuku build that supports it, such as github.com/thedjchi/Shizuku. App windows never change their display while it is in use, because a Pixel 11 Pro on Android 17 froze and restarted while a window was being resized: dragging an edge scales the picture, and the size button closes the app and opens it again. Protected video (Netflix and similar) stays black.

### Computers
`Vnc` is a VNC client (RFB 3.3 to 3.8; raw, copy, hextile, ZRLE; password sign-in). VNC is not encrypted: use it on networks you trust.
