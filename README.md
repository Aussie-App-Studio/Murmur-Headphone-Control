# Murmur — Headphone Control

A fast, clean, **100% offline** Android companion app for your wireless headphones — no accounts, no ads, no tracking, and zero internet permission.

> **Welcome & Easy APK Download Page:** [aussie-app-studio.github.io/Murmur-Headphone-Control](https://aussie-app-studio.github.io/Murmur-Headphone-Control/)  
> **Direct APK Download (v1.0.0):** [`Murmur-v1.0.0.apk`](https://github.com/Aussie-App-Studio/Murmur-Headphone-Control/releases/download/v1.0.0/Murmur-v1.0.0.apk)  
> **Privacy Policy (Google Play Compliant):** [aussie-app-studio.github.io/Murmur-Headphone-Control/privacy-policy.html](https://aussie-app-studio.github.io/Murmur-Headphone-Control/privacy-policy.html)

---

## How to Install on Your Android Phone

Requires **Android 12 or newer** and headphones already paired in your phone's Bluetooth settings.

1. **Download the APK**  
   On your Android phone, tap **[Murmur-v1.0.0.apk](https://github.com/Aussie-App-Studio/Murmur-Headphone-Control/releases/download/v1.0.0/Murmur-v1.0.0.apk)** (or visit the **[Welcome Page](https://aussie-app-studio.github.io/Murmur-Headphone-Control/)**).
2. **Allow the install (first time only)**  
   Open the downloaded file from your browser bar or the **Files** app. If Android says *"Your phone currently isn't allowed to install unknown apps from this source"*, tap **Settings**, turn on **Allow from this source**, and go back.
3. **Install & connect**  
   Tap **Install**, open **Murmur**, allow **Nearby devices** when prompted, and your connected headphones appear right away.

---

## What Murmur Does

- **Noise Control & Ambient Scenes** — Switch between Noise Cancelling, Ambient Sound (20-step slider + *Focus on Voice*), and Off, plus quick presets (*Street*, *Office*, *Conversation*).
- **Studio Equalizer & Clear Bass** — Sculpt your sound with a 5-, 8-, or 10-band EQ (adapts to your model), Clear Bass, custom saved profiles, and DSEE Extreme toggle.
- **Honest Battery Estimates** — Live battery percentage (including Left, Right, and Charging Case for earbuds) plus remaining listening hours calibrated from real usage.
- **Settings Vault & Offline Queue** — Save your ideal headphone configuration, restore it in one tap (or export/import a local JSON backup), and queue tweaks even while your headphones are off.
- **Home Screen Widget & Quick Settings Tile** — Toggle Noise Cancelling directly from your Android home screen or Quick Settings shade.
- **Audio Source & Hardware Controls** — Multipoint switching, Speak-to-Chat, Wearing Detection, Touch Panel lock, NC/AMB button cycle, Auto Power-Off, and power off.

---

## Supported Headphones

Murmur automatically adapts available controls to what each headphone model supports:

- **Sony (Full Native Control):** WH-1000XM6, WH-1000XM5, WH-1000XM4, WH-1000XM3, WH-1000XM2, MDR-1000X, WF-1000XM5, WF-1000XM4, WF-1000XM3, ULT WEAR, LinkBuds S & Fit, WH-CH720N, WH-CH520, WH-XB910N, WH-XB900N, WH-H900N, WF-C700N / C710N, WF-C500 / C510, WI-1000X / XM2.
- **Bose:** QuietComfort Ultra / Earbuds, QuietComfort 45, QuietComfort 35, Noise Cancelling Headphones 700.
- **Anker Soundcore:** Space Q45, Space One, Life Q30 / Q35, Liberty 4, Space A40.
- **Samsung Galaxy Buds:** Buds2 Pro, Buds2, Buds Pro, Buds FE, Buds Live, Buds+.
- **Apple AirPods:** AirPods Max, AirPods Pro (1/2/3), AirPods (3/4).
- **Other Bluetooth Headphones:** Basic battery and connection support.

---

## Strictly Offline & Private

- `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are stripped at manifest merge (`tools:node="remove"`) — verified automatically by `OfflineManifestTest`.
- No Location permission required (`BLUETOOTH_CONNECT` only on Android 12+).
- No accounts, no analytics, no ads, and **no firmware flashing**.
- Read the full [Privacy Policy](PRIVACY_POLICY.md).

---

## Building from Source

```bash
# Run unit tests (including OfflineManifestTest & protocol suites)
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build minified release APK (unsigned unless keystore.properties is provided)
./gradlew assembleRelease
```

---

## Acknowledgments

Protocol research and open-source references used in Murmur:
- **Sony Device Center** (MIT License) — Copyright (c) 2020 Nir Harel, Mor Gal, Sem Visscher, jimzrt, guilhermealbm, and contributors.
- **open1000x** (MIT License) — Copyright (c) 2026 Gergő Gyulai.

*Murmur is an independent companion app by Aussie App Studio and is not affiliated with Sony, Bose, Anker/Soundcore, Samsung, or Apple.*
