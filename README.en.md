<p align="center">
  <img src="logo.svg" width="96" alt="MiBuds Control icon">
</p>

<h1 align="center">小米耳机控制 · MiBuds Control</h1>

<p align="center"><a href="README.md">简体中文</a> · <b>English</b></p>

An Android app for adjusting ambient sound, sound effects and device state on Redmi earbuds.
Once the earbuds are connected through system Bluetooth, the app takes over control.

- Supported devices: REDMI Buds 8 Pro (verified); other Xiaomi/Redmi earbuds (not tested on hardware)
- Minimum system: Android 8.0
- Permissions: Bluetooth, notifications, foreground service
- Prerequisite: the earbuds are paired with the phone and connected

<table>
<tr>
<td align="center"><img src="docs/screenshots/home-anc.png" width="230" alt="Home page in noise-cancelling mode, showing the level slider and smart ANC"><br/><sub>Home · ANC</sub></td>
<td align="center"><img src="docs/screenshots/home-transparency.png" width="230" alt="Home page in transparency mode, showing the three presets"><br/><sub>Home · Transparency</sub></td>
<td align="center"><img src="docs/screenshots/sound.png" width="230" alt="Sound page: adaptive sound, spatial audio, head tracking, sound preset and the ten-band equaliser"><br/><sub>Sound</sub></td>
<td align="center"><img src="docs/screenshots/gestures.png" width="230" alt="Touch settings: each gesture configured per earbud"><br/><sub>Touch</sub></td>
</tr>
</table>

## Features

### Ambient sound

- **Modes**: off, noise cancelling and transparency. Switching modes expands or collapses the level area.
- **Noise-cancelling level**: 20 steps from light to deep, with light / balanced / deep marked as reference points. The value is written when you release the slider.
- **Transparency presets**: standard, voice boost, ambient boost.
- **Smart ANC**: the earbuds adjust the level themselves and the manual slider is locked; the switch only appears in noise-cancelling mode.
- **Commuting scenes**: off, airplane, transit. Enabling a scene makes the earbuds turn noise cancelling off by themselves; disabling it restores whatever mode the earbuds had before. The interface follows what the earbuds report.

Taking one or both earbuds out makes the earbuds turn noise cancelling off, and it comes back when you wear them again. The app only displays the state the earbuds report and never forces it.

### Sound

- **Adaptive sound**: adjusted automatically from ear canal and fit.
- **Spatial audio**: Dolby spatial audio and Xiaomi spatial audio (provided by the earbuds).
- **Head tracking**: keeps the sound direction fixed as your head turns. Only available with Xiaomi spatial audio and turned off automatically when you switch to another mode.
- **Sound presets**: balanced, voice boost, bass boost, treble boost, custom.
- **Ten-band equaliser**: expands when "custom" is selected. Ten bands from 62 Hz to 16 kHz, each adjustable from −6 dB to +6 dB in 1 dB steps. Releasing a slider writes the curve to the earbuds; the whole curve can be reset with one tap.

### Device

- **Battery**: left earbud, right earbud and charging case shown separately, with a charging marker.
- **Wear state**: in case / off ear / worn for each earbud, plus the lid state.
- **Find my earbuds**: makes the earbuds ring; the stop button is only usable while they are ringing.
- **Device information**: model, product name, firmware version and the address of each earbud.

### Interface

- Three pages: home, sound, settings.
- Home holds the status card and ambient controls; sound holds adaptive sound, spatial audio, head tracking and the equaliser; settings holds appearance, find my earbuds and about.
- Built with Material 3 Expressive system components. Follows the system wallpaper colours; falls back to the brand colour when dynamic colour is unavailable.
- About shows the version, the open-source licence notice and a link to the project page.

## Usage

1. Connect the earbuds in the system Bluetooth settings.
2. Open the app and wait for the home page to show that it is connected.
3. Allow the Bluetooth and notification permissions on first launch.

The app does not pair, unpair or update firmware, and it never starts a connection itself: the system Bluetooth owns the link, and the app only takes over the control channel after the link is up, so it cannot fight with the system state or the stock app.

## Compatibility

| Item | Notes |
|---|---|
| Target device (verified; the only model I own) | REDMI Buds 8 Pro |
| System version | Android 8.0 and above |
| Connection | Bluetooth |
| Other models | Not verified one by one; some features may not work |

## Build

Requires JDK 21 and Android SDK Platform 37 (including Build-Tools 37.0.0).

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

113 unit tests cover frame encoding and decoding, the handshake algorithm, configuration parsing, the equaliser curve and the session state machine.

> When the project path contains non-ASCII characters, set `android.overridePathCheck=true` in `gradle.properties`.

## Known limitations

- Full verification covers REDMI Buds 8 Pro only; other models have not been tested one by one.
- Battery and wear state are pushed by the earbuds, so they may be briefly empty right after connecting.
- When the stock app is running at the same time, both compete for the same control channel. It is best to force-stop the official client before using this app — even though connection takeover is handled here.

## Roadmap

- [x] Three ambient modes and a 20-step noise-cancelling level
- [x] Three transparency presets, smart ANC, commuting scenes
- [x] Spatial audio and head tracking
- [x] Sound presets and the ten-band equaliser
- [x] Find my earbuds, three wear states, three battery readings
- [x] Material 3 Expressive interface with dynamic colour
- [x] Gesture customisation
- [ ] Verification on more Redmi and Xiaomi models
- [ ] Full regression under dark theme and large font sizes

## Contributing

Issues and pull requests are welcome and help the app keep improving. Changes that affect how the app talks to the earbuds should include reproducible steps and verification records. If you have some technical background, own another model and would like to help, support for more models is very welcome.

Please make sure the unit tests pass before submitting:

```bash
./gradlew :app:testDebugUnitTest
```

## Licence

Original code is released under the [MIT](LICENSE) licence; third-party components keep their own licences, see [NOTICE](NOTICE).
The bundled icons come from Material Symbols (Apache-2.0).

## Disclaimer

This is an independent project with no affiliation, partnership, authorisation or endorsement from Xiaomi or Redmi.
Names such as "REDMI Buds" belong to their respective owners. All connection logic here was reverse engineered by me from Bluetooth HCI captures; no official or community app was reverse engineered.

This README was first drafted by AI and may read like it. Apologies.
