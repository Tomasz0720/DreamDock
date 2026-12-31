# DreamDock 2

A VR home for the Google Daydream View: glass windows, places to be in, a browser, your phone's apps and your computer. Android 8 or later; phone apps in windows need Android 10.

## Install
Copy `DreamDock.apk` to the phone and open it. It installs over version 1 and keeps its settings.

## Controller
| Control | Does |
|---|---|
| Click touchpad | Choose, or tap inside a window |
| Slide on touchpad | Scroll; turn pages; skip 10 s in a film |
| Drag any edge or corner of a window | Resize it |
| Slide while dragging a window's bar | Pull it closer or push it away |
| App button | Back; right click on a computer |
| Home, tap / twice / hold | Home screen / open apps / re-centre |
| App + Volume down / up | Picture / start or stop a video |
| Hold App and Home together | The whole interface follows where you look until you let go |

Without a controller: look at something and tap the phone's screen. Hold the screen and turn your head to drag.

## Xbox controller
Left stick points, right stick scrolls, A clicks, B goes back, Menu is home, View centres, X is the keyboard, Y the volume, the shoulder buttons change page or window. Press both sticks to hand the controller to the page in front, and again to take it back.

## Remote calibration
Settings, Sound, Calibrate. Three clicks work out how the remote is held (`Pointer.grip`) and which way it turns.

## Open apps
Home twice, or Apps in the dock. Shows every DreamDock window live; click one to use it, its X or a swipe up closes it. It can't see or close apps running elsewhere on the phone: Android doesn't allow that.

## Guide and training
Guide on the home screen lists every shortcut. *Start training* practises them with a big remote in a dark room (`World.train`, `LESSONS`).

## Pictures and video
Dock, Capture. Both wait five seconds first; Cancel in the dock stops the countdown. *One view* is a flat 1920x1080 picture from the left eye; *Both eyes* is what the phone's screen shows. Saved to Pictures/DreamDock and Movies/DreamDock (Android 10 or later). Videos have no sound (`Recorder`).

## Websites
Sites are asked for their computer version. The button in the address bar switches one site, and Settings, Layout changes the default and the text size.

## Spatial sound
Uses this app's own head tracking, not the earbuds'. Web players go through the browser's HRTF panner (`WebContent.SPATIAL`); videos on the phone get per-ear level and treble (`Spatial`, `EarShade`). Protected media is left alone.

## If one eye is black
`StereoView` checks both eyes shortly after VR starts and switches to a simpler way of drawing if one is empty. *Copy display details* on the phone screen shows what it found.

## Phone apps
Without Shizuku, apps that have a website (the list is in `Phone.SITES`) open as that website in the browser. Shizuku needs developer options, which some banking apps object to.

Android only lets the shell user show other apps on a private display. `ShellService` runs as that user through [Shizuku](https://shizuku.rikka.app) and draws straight into the window. Nothing goes over the network. On Android 17 use a Shizuku build that supports it, such as github.com/thedjchi/Shizuku. App windows never change their display while it is in use, because a Pixel 11 Pro on Android 17 froze and restarted while a window was being resized: dragging an edge scales the picture, and the size button closes the app and opens it again. Protected video (Netflix and similar) stays black.

## Computer
`Vnc` is a VNC client (RFB 3.3 to 3.8; raw, copy, hextile, ZRLE; password sign-in). VNC is not encrypted: use it on networks you trust.

## Code
- `core/`: everything drawn in VR. `World` (home, dock, windows, input), `Scenery` (places, time of day, blur for glass), `Glass` (panels), `Apps` (built-in panels), `Vnc`, `Lens`, `StereoView`.
- `WebContent`, `AppContent`, `MovieContent`: what runs inside windows.
- `Notices`: music and notifications. `Phone`: app list and 360° photos. `AppHost`: Shizuku connection.
- `HeadTracker`, `core/Fusion`: head rotation from the gyroscope; the phone's own reading only corrects tilt, so the view can't jump sideways.
- `HeadsetWatcher`, `StoreLinkActivity`: the headset's NFC tag. `ControllerLink`: Bluetooth.
- `rikka/`, `moe/`: Shizuku API, MIT licence, see `rikka/LICENSE-Shizuku-API.txt`; annotations and lambdas removed.

`build-apk.sh` builds without Gradle. `dreamdock.keystore` is a throwaway key kept here so updates install over the old version.
