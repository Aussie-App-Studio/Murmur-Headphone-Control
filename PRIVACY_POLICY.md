# Privacy Policy — Murmur - Headphone Control

**Effective Date:** November 26, 2026  
**Publisher / Developer:** Aussie App Studio  
**App Name:** Murmur - Headphone Control  
**Package Name:** `com.murmur.headphonecontrol`  
**Contact Email:** `aussieappstudio@gmail.com`  
**Public Policy URL:** https://aussie-app-studio.github.io/Murmur-Headphone-Control/privacy-policy.html

---

## 1. Summary & Zero Data Collection (Strictly Offline)

**Murmur - Headphone Control does not collect, store on external servers, transmit, sell, or share any personal or sensitive user data.**

Murmur is engineered as a **strictly offline** Android companion app:
- **Zero Network Permissions:** Both `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are explicitly removed at build time (`tools:node="remove"`). The app is technically incapable of making network requests or sending data off your device.
- **No Accounts or Telemetry:** Murmur requires no account or sign-in and contains no analytics SDKs, advertising identifiers, behavioural tracking, or crash telemetry.
- **No Firmware Flashing:** Murmur communicates strictly with standard headphone settings and status attributes over local Bluetooth and never flashes or modifies headphone firmware.

---

## 2. Google Play Data Safety Summary

For clarity under Google Play's Data Safety requirements:

- **Data collected:** None.
- **Data shared with third parties:** None.
- **Data processing:** 100% on-device only.

---

## 3. Permissions We Request & Why

Murmur requests only the minimum Android permissions needed to communicate with your already-paired Bluetooth headphones and display optional local calibration progress:

- **Nearby Bluetooth Devices (`BLUETOOTH_CONNECT`):** Required on Android 12+ to connect directly with your already-paired headphones or earbuds in order to display live status (battery, active codec, noise-control mode) and adjust supported settings (Noise Control, Ambient Sound, Equalizer, and hardware toggles).  
  Murmur does **not** request or access Location permissions (`ACCESS_FINE_LOCATION` or `ACCESS_COARSE_LOCATION`).
- **Foreground Service (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`):** Used **only** when you voluntarily start the optional **Fast Battery Calibration** session (typically 3–4 hours) to observe headphone discharge steps and improve remaining listening-time estimates. The service stops itself automatically as soon as calibration finishes, or immediately when you tap **Stop**.
- **Notifications (`POST_NOTIFICATIONS`):** Optional permission used strictly to display the local progress notification (including a **Stop** button) while an opt-in Fast Battery Calibration session is running.

---

## 4. Local On-Device Storage, Retention & Deletion

All settings and battery readings created while using Murmur remain exclusively on your phone:

- **App Preferences (`murmur_prefs` Jetpack DataStore):** Stores your UI theme choice, custom EQ profiles, ambient scenes, headphone age/finish preferences, Settings Vault snapshots, cached last-known headphone status, pending offline edits, and paired headphone Bluetooth names/MAC addresses locally so per-device settings stay separate.
- **Local Battery History (`murmur_telemetry.db` SQLite):** Stores timestamped battery percentages, charging state, ANC/DSP flags, and your headphone's Bluetooth address locally to estimate remaining listening time. Records older than **60 days** are automatically pruned.
- **Optional Settings Vault Backup Files:** If you choose **Export Backup File** or **Import Backup File** in Device settings, Android's system document picker saves or reads a local JSON file (`murmur-*-vault.json`) at a location you choose. Murmur never uploads or shares these files.
- **Android Auto Backup (`allowBackup`):** If Android System Backup is enabled in your phone's system settings, Android may include app preferences in your personal Google/Android device backup governed by Google's Privacy Policy.

### Your Controls & Data Deletion
You are in full control of your local data at all times:
- You can clear all locally stored preferences and battery history at any time via **Android Settings → Apps → Murmur → Storage & cache → Clear storage**.
- Uninstalling **Murmur** permanently removes all app preferences and local SQLite battery records from your device.

---

## 5. Third-Party Services & Trademarks

Murmur uses **no** third-party SDKs, cloud backends, analytics providers, or advertising networks.

Murmur is an independent companion app developed by Aussie App Studio and is not affiliated with, endorsed by, or sponsored by Sony Corporation, Bose Corporation, Anker/Soundcore, Samsung Electronics, or Apple Inc. All product names and trademarks belong to their respective owners.

---

## 6. Data Security

All communication with your headphones occurs directly over local Bluetooth between your phone and your paired audio device. Because the app has zero internet permissions, no information stored by Murmur can leave your phone through the app.

---

## 7. Children's Privacy

Murmur does not knowingly collect any personal information from anyone, including children under the age of 13 (or the applicable age in your jurisdiction), as the app collects no personal data at all.

---

## 8. Changes to This Policy

If this Privacy Policy is updated in the future, the revised policy and updated effective date will be posted on this page.

---

## 9. Contact

If you have any questions or requests regarding this Privacy Policy, please contact **Aussie App Studio**:

- **Email:** `aussieappstudio@gmail.com`
- **Privacy Policy Page:** https://aussie-app-studio.github.io/Murmur-Headphone-Control/privacy-policy.html
- **GitHub Repository:** https://github.com/Aussie-App-Studio/Murmur-Headphone-Control
