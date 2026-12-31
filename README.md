# DreamDock

<img src="assets/DreamDockBlack.png#gh-light-mode-only" alt="Light mode logo" width="650">
<img src="assets/DreamDockWhite.png#gh-dark-mode-only" alt="Dark mode logo" width="650">

## About

![Status](https://img.shields.io/badge/status-active-brightgreen)
![Last Commit](https://img.shields.io/github/last-commit/Tomasz0720/DreamDock)
![Issues](https://img.shields.io/github/issues/Tomasz0720/DreamDock)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Java](https://img.shields.io/badge/Java-8-orange)

### Description
DreamDock brings the Google Daydream View back to life. Put your phone in the headset and it opens a modern VR home, controlled with the original Daydream controller. It doesn't need Google's discontinued Daydream app.

- **Floating windows:** browse the web in tabs, watch videos (including 360° and 3D) and control your computer over VNC. Move and resize windows, and see everything open at once.
- **Places:** a lake, dunes, northern lights, orbit, a studio or your own 360° photo, most with an adjustable time of day.
- **Controllers:** the Daydream controller with calibration, or an Xbox controller over Bluetooth.
- **Pictures and video:** capture what you see in VR, as one flat view or both eyes.
- **Phone apps:** popular apps open as websites. With [Shizuku](https://shizuku.rikka.app), real Android apps can open in windows (optional and experimental).
- **Interactive training:** learn every button and shortcut in VR.

### What You Need
- A phone with Android 8.0 or later, a gyroscope and OpenGL ES 3.0. Pictures, video capture and phone apps in windows need Android 10.
- A Google Daydream View headset, 2016 or 2017 model.
- A Daydream controller (recommended) or an Xbox controller. You can also look at things and tap the screen.
- NFC, if you want VR to start when the phone goes into the headset.

DreamDock has been tried on a Pixel 11 Pro with Android 17. Reports from other phones are welcome in [Issues](https://github.com/Tomasz0720/DreamDock/issues).

### How to Install
1. On your phone, download [**DreamDock.apk**](https://github.com/Tomasz0720/DreamDock/raw/main/release/DreamDock.apk).

2. Open the downloaded file. If Android asks, allow your browser or file app to install unknown apps, then go back and tap **Install**.

   DreamDock isn't on the Play Store, so Android may warn you about it. In some countries, Android also asks for a one-time setup before it installs apps from [unverified developers](https://developer.android.com/developer-verification).

3. Open DreamDock. Next to **Controller**, tap **Allow**, then press the controller's Home button to wake it.

4. Under **Lenses**, turn on **My headset is the 2017 model** if yours is charcoal, fog or coral.

5. Tap **Start VR now**, or lay the phone on the headset's open flap with the screen facing up.

6. In VR, aim the controller straight ahead and hold **Home** for a second to centre it. Then open **Guide** and choose **Start training**.

**Optional setup** in DreamDock on your phone:
- **Start by itself** opens VR from any screen when the phone goes into the headset. If Google VR Services is installed, DreamDock helps you turn it off first.
- **Music and notifications** and **Videos and photos** show these in VR.
- **Voice typing** lets you dictate on the VR keyboard. Your phone's speech service may use the internet.
- **Add a computer** connects to a computer with screen sharing (VNC) turned on. VNC isn't encrypted, so use it only on networks you trust.
- **Phone apps** sets up Shizuku. It needs Android's developer options, and some banking apps won't open while those are on.

### How to Use
The most useful controls are below. [All controls](docs/CONTROLS.md) covers the rest, including the Xbox controller.

| Control | Does |
|---|---|
| Click the touchpad | Choose |
| App | Back |
| Home / Home twice | Home screen / open apps |
| Hold Home | Centre the controller |
| Hold App + Home | Bring everything to where you look |
| App + Volume down / up | Take a picture / start or stop a video |

**Something looks wrong?**
- **You see double:** move the **Picture spacing** slider under **Lenses**.
- **The beam doesn't match your hand:** in VR, open **Settings > Sound > Calibrate**.
- **One side is black:** start VR for a few seconds, tap **Copy display details** on the phone screen and paste it into a new [issue](https://github.com/Tomasz0720/DreamDock/issues).

### How to Build
1. Clone the repository:
   ```bash
   git clone https://github.com/Tomasz0720/DreamDock.git
   ```

2. Open the `DreamDock` folder in Android Studio and let it sync.

3. Connect your phone and press **Run**. If you installed the downloaded APK, uninstall it first, because your build has a different signature.

[Development](docs/DEVELOPMENT.md) explains the code and how to build without Gradle.

### Project Structure
```
app/        Android app source
assets/     Logos and screenshots
docs/       Controls and development notes
release/    The APK to install
scripts/    Build script that doesn't need Gradle
```

## Demo Screenshots
These come from DreamDock's desktop test simulator, with sample content.

| Home | Open apps |
|---|---|
| <img src="assets/screenshots/home.jpg" alt="Home screen by a lake with round app icons" width="400"> | <img src="assets/screenshots/open-apps.jpg" alt="Five open windows side by side" width="400"> |
| **Places** | **Cinema** |
| <img src="assets/screenshots/places.jpg" alt="Choosing a place and time of day" width="400"> | <img src="assets/screenshots/cinema.jpg" alt="Video library" width="400"> |
| **Training** | **Lanterns game** |
| <img src="assets/screenshots/training.jpg" alt="Large controller model with instructions" width="400"> | <img src="assets/screenshots/lanterns.jpg" alt="Glowing lanterns rising over a forest" width="400"> |

## Future Features
- [ ] Sound in recorded videos.
- [ ] Gemini assistant in VR.
- [ ] Testing on more phones.

## Credits
DreamDock includes the [Shizuku API](https://github.com/RikkaApps/Shizuku-API) by RikkaW, under the [MIT License](app/src/main/java/rikka/LICENSE-Shizuku-API.txt). The controller's data format comes from [daydream-controller.js](https://github.com/mrdoob/daydream-controller.js) by mrdoob.

DreamDock is an independent project and isn't affiliated with Google. Daydream is a trademark of Google LLC.
