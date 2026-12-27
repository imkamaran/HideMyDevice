<div align="center">

# Hide My Device

**An open-source Xposed module that spoofs your device identifiers, so third-party apps that track users can't see your real ids.**

[![Build](https://github.com/imkamaran/HideMyDevice/actions/workflows/build.yml/badge.svg)](https://github.com/imkamaran/HideMyDevice/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
![Android 8.1+](https://img.shields.io/badge/Android-8.1%2B-3DDC84?logo=android&logoColor=white)
![LSPosed](https://img.shields.io/badge/Xposed-LSPosed-8A2BE2)
[![PRs welcome](https://img.shields.io/badge/PRs-welcome-brightgreen.svg)](CONTRIBUTING.md)

<img src="https://raw.githubusercontent.com/imkamaran/HideMyDevice/refs/heads/main/docs/screenshots/main.png" width="260" alt="Main screen" />
<img src="https://raw.githubusercontent.com/imkamaran/HideMyDevice/refs/heads/main/docs/screenshots/sim.png" width="260" alt="SIM section" />
<img src="https://raw.githubusercontent.com/imkamaran/HideMyDevice/refs/heads/main/docs/screenshots/about.png" width="260" alt="About screen" />

</div>

---

## Why

Many apps read hardware and SIM identifiers (IMEI, Android ID, MAC addresses, advertising ID and so on) to follow you across apps, reinstalls and factory resets. Hide My Device hooks the Android APIs those apps call and hands them values you choose, or realistic random ones, so your real identifiers stay private.

You decide which apps are affected: only the apps you tick in LSPosed see spoofed values. Everything else on the device keeps working normally.

## Features

- **Spoof 38 fields (31 identifiers + 7 config)** across eight groups: device, device model, Wi-Fi & Bluetooth, SIM & mobile, timezone/region/GPS, keyboard, system privacy, and proxy & accounts.
- **Edit or randomise** each value individually, or **randomise everything with one tap**.
- **Realistic random values**: IMEI and ICCID carry valid Luhn check digits; MAC addresses are valid unicast addresses; SIM values (operator code, name, country, IMSI prefix, phone country code) always belong to the same real operator; brand, manufacturer and model always match a real phone.
- **Named profiles**: keep several identities and switch between them; create, rename and delete.
- **New identity on every app start** (optional): each launch of a target app gets fresh random
  identifiers. Configuration (hide lists, keyboard id, proxy) is never re-rolled.
- **Coherent identities**: the SIM operator decides the timezone, region and GPS position too, so a
  randomised device does not claim a German carrier while sitting in Tokyo. The device model brings
  its real codename, board, SoC and build fingerprint with it, so nothing contradicts the model.
- **Hidden apps stay hidden** from direct lookups, not just from package listings: a hidden package
  reports itself as not installed to `getPackageInfo` and friends, which is what detection actually
  asks. The module conceals its own package the same way.
- **Privacy switches**: hide an active VPN, hide developer options and ADB, report Google Play as the
  installer, block private LAN scans, hide nearby Wi-Fi scan results, add realistic sensor noise.
- **Per-profile proxy**: route app traffic through an HTTP or SOCKS proxy, leaving loopback and LAN direct.
- **Update notifications** (optional): tells you when a newer release is published.
- **Master switch** to turn spoofing off without losing your values.
- **Export / import** your values as a JSON file.
- **Long-press a value to copy it.**
- **Zero cost for what you don't use**: hooks are installed only for identifiers that have a value.
- Material 3 interface with dynamic colours (Android 12+) and dark mode.

## Spoofed identifiers

| Group | Identifier | APIs hooked |
|---|---|---|
| Device | IMEI | `TelephonyManager.getImei`, `getDeviceId` |
| | Hardware ID (serial) | `Build.SERIAL`, `Build.getSerial`, `ro.serialno` / `ro.boot.serialno` |
| | Android ID | `Settings.Secure` `android_id` |
| | Advertising ID | `AdvertisingIdClient.Info.getId` (Google Play services library) |
| | MediaDrm ID | `MediaDrm.getPropertyByteArray("deviceUniqueId")` |
| Device model | Brand, manufacturer, model | `Build.BRAND`, `Build.MANUFACTURER`, `Build.MODEL` |
| | Codename, product, board, hardware | `Build.DEVICE`, `PRODUCT`, `BOARD`, `HARDWARE`, and the matching `ro.product.*` / `ro.board.platform` / `ro.hardware` properties |
| | Bootloader, build id, incremental | `Build.BOOTLOADER`, `Build.ID`, `Build.VERSION.INCREMENTAL` and their `ro.*` properties |
| | Security patch | `Build.VERSION.SECURITY_PATCH`, `ro.build.version.security_patch` |
| | Build fingerprint | `Build.FINGERPRINT` and every `ro.*.build.fingerprint` |
| Wi-Fi & Bluetooth | MAC address | `WifiInfo.getMacAddress`, `NetworkInterface.getHardwareAddress` (`wlan0`) |
| | BSSID | `WifiInfo.getBSSID` |
| | SSID | `WifiInfo.getSSID` |
| | Bluetooth MAC | `BluetoothAdapter.getAddress`, `Settings.Secure` `bluetooth_address` |
| SIM & mobile | SIM serial (ICCID) | `TelephonyManager.getSimSerialNumber`, `SubscriptionInfo.getIccId` |
| | Subscriber ID (IMSI) | `TelephonyManager.getSubscriberId` |
| | Mobile number | `getLine1Number`, `SubscriptionInfo.getNumber`, `SubscriptionManager.getPhoneNumber` |
| | Operator (MCC+MNC) | `getSimOperator`, `getNetworkOperator` |
| | Operator name | `getSimOperatorName`, `getNetworkOperatorName`, carrier-ID names, `SubscriptionInfo.getCarrierName` |
| | SIM country | `getSimCountryIso`, `getNetworkCountryIso`, `SubscriptionInfo.getCountryIso` |
| Timezone, region & GPS | Timezone | `TimeZone.getDefault` |
| | Region / country | `Locale.getDefault`, `Configuration.getLocales` (country only; the device language is kept) |
| | Latitude, longitude | `Location.getLatitude`, `getLongitude`, `LocationManager.getLastKnownLocation` |
| Keyboard & IME | Default keyboard | `Settings.Secure` `default_input_method` |
| | Hidden keyboards | `InputMethodManager.getInputMethodList`, `getEnabledInputMethodList` |
| System privacy | Hidden apps | `PackageManager.getInstalledPackages`, `getInstalledApplications`, `getPackageInfo`, `getApplicationInfo`, `getPackageUid`, `getPackageGids`, `getLaunchIntentForPackage`, `queryIntent*`, `resolve*`, `getPackagesForUid` |
| Proxy & accounts | Virtual Gmail accounts | `AccountManager.getAccounts`, `getAccountsByType` |
| | Proxy host, port, type | `ProxySelector.getDefault` |

Leave a field empty and the app sees the real value.

## Requirements

- Android **8.1 (API 27)** or newer
- A **rooted** device (Magisk, KernelSU, APatch, …)
- **LSPosed v2.x** or **Vector** (supporting `libxposed` API 101/102) installed and active

## Installation

1. Install it from the **LSPosed module repository** (LSPosed → Repository → search "Hide My Device", or [modules.lsposed.org](https://modules.lsposed.org/module/io.github.imkamaran.hidemydevice)). You can also download the latest `HideMyDevice-*-release.apk` from [Releases](https://github.com/imkamaran/HideMyDevice/releases), or a build from the [Actions](https://github.com/imkamaran/HideMyDevice/actions) tab.
2. Install it.
3. Open **LSPosed → Modules → Hide My Device**, switch **Enable module** on, and tick the apps you want to spoof.
4. Open **Hide My Device** and set values (or tap **Random all**).
5. **Force-stop** the target apps (or reboot). Values are read when an app starts.

The banner at the top of the app shows whether LSPosed has picked up the module.

## Usage

| Action | How |
|---|---|
| Edit a value | Tap the card or the pencil icon. Leave it empty to stop spoofing that id. |
| Random value for one id | Tap the shuffle icon on its card. |
| Randomise everything | **Random all** button. |
| Copy a value | Long-press its card. |
| New values per launch | Turn on **New random values every time an app starts**. |
| Pause spoofing | Turn off **Enable spoofing**. |
| Backup / restore | Overflow menu → **Export to file** / **Import from file**. |
| Remove all values | Bin icon → **Clear all**. |

Changes apply the next time a target app starts.

## Building from source

Requirements: **JDK 17+** (21 recommended) and the **Android SDK** with platform 37.

```bash
git clone https://github.com/imkamaran/HideMyDevice.git
cd HideMyDevice
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease    # app/build/outputs/apk/release/app-release.apk (minified)
```

On Windows use `gradlew.bat`. Opening the project in Android Studio also works.

Without signing variables the release APK is signed with your local debug key.

### Continuous integration

[`.github/workflows/build.yml`](.github/workflows/build.yml) builds debug and release APKs on every push to `main`, every pull request, and on manual runs. The APKs are attached to each run as artifacts.

Pushing a tag that starts with `v` (for example `v1.0.0`) also publishes a **GitHub Release** with the release APK attached:

```bash
git tag v1.0.0
git push origin v1.0.0
```

### Release signing (optional, for maintainers)

So that updates install over older versions, sign releases with a fixed key. Add these **repository secrets** (Settings → Secrets and variables → Actions):

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | Your `.jks` keystore, base64-encoded |
| `SIGNING_STORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_ALIAS` | Key alias |
| `SIGNING_KEY_PASSWORD` | Key password |

Create a keystore and encode it:

```bash
keytool -genkeypair -v -keystore release.jks -alias hidemydevice -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.jks > release.jks.b64        # Linux
# PowerShell: [Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) > release.jks.b64
```

Without these secrets CI still builds, but each run uses a throwaway debug key, so users can't update in place between CI builds.

## How it works

```
app/src/main/java/com/hidemydevice/app/
├── App.java             Application entry point; binds libxposed XposedService
├── Hook.java            libxposed XposedModule entry point (META-INF/xposed/java_init.list)
├── Field.java           The spoofable identifiers & config fields: key, label, validation, UI group
├── Category.java        UI sections
├── Randomizer.java      Realistic random values (Luhn digits, consistent operator/device data)
├── Prefs.java           Shared preference file names and keys
├── Profile.java         Named identity model serialized to JSON
├── ProfileManager.java  Profile persistence and active-profile mirroring
├── UpdateChecker.java   Daily GitHub releases check and notification
├── MainActivity.java    Main screen: profiles, edit, randomise, switches, export/import
└── AboutActivity.java   About screen
```

1. On startup, `App` binds to `XposedService` via `libxposed:service`. The app stores spoofing values in framework-managed **remote preferences** (`getRemotePreferences`), with no world-readable files.
2. When a target app starts, the framework loads `Hook` (`XposedModule`) and calls `onPackageReady`. It reads the remote preferences once.
3. For every identifier that has a value, `Hook` intercepts the matching framework methods so they return that value. Identifiers without a value get no hook at all.
4. The app detects that it's active from the live `XposedService` binding.

## Network access

The app asks GitHub once a day whether a newer release exists, and that is the only network request
the project makes. It sends no query, no body and no identifying header, and the hooks themselves
never touch the network. Turn off **Check for new versions** and nothing is sent at all.

## Known limitations

These are good places to start contributing:

- **The IMEI's TAC** (the model prefix) is random rather than matching the chosen device.
- **The OS version is not spoofed.** `Build.VERSION.RELEASE` and `SDK_INT` stay real, and the build
  fingerprint is composed around them, so a spoofed build id can still imply a different release
  than the one actually running.
- **Every scoped app sees the same identity**, so apps can still correlate with each other.
- **"New values per launch" is per process.** Apps with several processes may see different values in
  each one, and an app that sees a new IMEI on every start can tell something is spoofing it.
- **The "active" banner** shows that LSPosed recognises the module, not that a given target app is in
  scope.
- **Only `wlan0`** is covered for MAC addresses. Wi-Fi scan results are hidden (an empty list), not
  replaced with plausible ones.
- **Dual-SIM**: every slot gets the same IMEI; MEID isn't spoofed.
- **Advertising ID** is only spoofed if the app ships Google's unobfuscated `AdvertisingIdClient`.
- **VPN hiding** removes tunnel interfaces and clears the VPN transport, but an app that inspects
  routing tables directly may still notice.
- **Native code** (JNI, direct syscalls, reading `/sys` or `/proc` files) bypasses Java hooks.

## Roadmap

Ideas we'd love help with:

- [ ] **IMEI TAC matching the chosen model** (the rest of the device profile is now consistent)
- [ ] **Stable per-app randomisation** (seeded per app, consistent across processes)
- [x] **Spoof region for `Configuration.getLocales()`**, not just `Locale.getDefault`
- [ ] **Pin a value** so "Random all" leaves it alone
- [ ] Spoof Wi-Fi / Bluetooth **scan results** with plausible networks rather than hiding them
- [ ] **WebView fingerprint** (user agent, canvas, navigator)
- [ ] In-app **verification screen** showing what a scoped app actually sees
- [x] Unit tests for `Randomizer` and validation
- [ ] Translations

## Contributing

**Hide My Device is open source and contributions are very welcome.** Fork it, improve it, and send a pull request. No contribution is too small: bug reports, device test results, docs, translations, UI polish and new hooks all help.

- 🐛 **Found a bug?** [Open an issue](https://github.com/imkamaran/HideMyDevice/issues/new/choose) with your device, Android version and LSPosed version.
- 💡 **Have an idea?** Open a feature request or pick something from the [roadmap](#roadmap).
- 🔧 **Want to code?** Read [CONTRIBUTING.md](CONTRIBUTING.md), fork the repo, and open a pull request.
- ⭐ **Like the project?** Star it so others can find it.

## Responsible use

This module is meant to **protect your own privacy** on **your own device** against tracking by third-party apps. Use it lawfully and in line with the terms of the services you use. Don't use it for fraud, to impersonate other people or devices, or to get around security measures that protect other people. The authors aren't responsible for misuse.

Spoofing identifiers can break apps that rely on them (banking, DRM-protected streaming, carrier apps). Only enable it for the apps you mean to.

## License

[MIT](LICENSE) © 2026 Kamaran Raheem

## Author

**Kamaran Raheem**

[![LinkedIn](https://img.shields.io/badge/LinkedIn-kamaran-0A66C2?logo=linkedin&logoColor=white)](https://www.linkedin.com/in/kamaran/)
[![GitHub](https://img.shields.io/badge/GitHub-imkamaran-181717?logo=github&logoColor=white)](https://github.com/imkamaran/)
