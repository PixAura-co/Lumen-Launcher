# Lumen Launcher (Android 4.4.4 KitKat edition)

Pure Java home launcher, `minSdkVersion 19`, `compileSdkVersion 33`, no AndroidX, no Kotlin, no third-party libraries.
Built for a Vivo Y621 / Y627 on Funtouch OS (Android 4.4.4), no root, Shizuku, Brevent or PC.

## Build

GitHub Actions builds on every push to `main` (`.github/workflows/build-apk.yml`) and publishes
`LumenLauncher-v1.0-kitkat.apk` as a workflow artifact and a GitHub Release. The APK is signed with the debug key, so
it installs directly (enable "Unknown sources" on the phone).

Local build: JDK 17 and the Android SDK (platform 33, build-tools 33.0.2), then `./gradlew assembleDebug`.

## What is in it

| Area | Files |
| --- | --- |
| Home, dock, drawer, both themes | `MainActivity`, `PagerLayout`, `GridPage`, `DotsView`, `IconLoader`, `HomeStore` |
| Lock screen | `LockScreenActivity`, `ScreenStateReceiver`, `LockState`, `LumenNotificationListener` |
| Clarity Mode | `ClarityView`, `ClarityController`, `ClarityFirewallVpnService` |
| Process reaper, bloat disabler | `DeepPurgeEngine`, `SystemNeutralizerService`, `BloatDatabase` |
| Lumen Store | `AppStoreActivity`, `StoreIndex` |
| Hidden screens | `HiddenActivityExplorer` |
| Network | `OnlineResourceManager`, `Tls12SocketFactory` |
| Settings, device admin | `LauncherSettingsActivity`, `LauncherDeviceAdminReceiver` |

## First-run setup on the phone

1. Install the APK, press Home, choose **Lumen Launcher** as the default.
2. **Lock screen** (Settings > Lock screen): set Android's own screen lock to **None** first, then switch on
   the custom lock screen. Optional: 4-digit PIN, device admin (enables the 8-second auto-sleep), notification access
   (iOS summary bar).
3. **Neutralizer**: Settings > System Neutralizer > open Accessibility and enable "Lumen System Neutralizer".
4. **Firewall**: switch on "Network firewall" and accept Android's VPN dialog.
5. **Online**: paste your raw GitHub URLs under "Online sync". Nothing is fetched until you tap a button.

## Honest limits (read these)

* **Not compiled in the authoring environment.** It has no Android SDK, so only a syntax pass was run. The first
  Actions run is the real compile; fix anything it reports.
* **Firewall on KitKat is all-or-nothing.** Per-app VPN exemptions need API 21. On 4.4.4, opening *Internet* or
  *Hotspot* in Clarity pauses the firewall and returning to the launcher resumes it. On Android 5.0+ the allowed apps
  bypass it.
* **Force stop through reflection needs system privileges.** `forceStopPackage` / `removeTask` throw
  `SecurityException` for a normal app; Deep Purge falls back to `killBackgroundProcesses`. The accessibility
  Neutralizer is what actually force-stops and disables apps.
* **Core apps cannot be disabled** from App Info; the Neutralizer falls back to Force stop for those.
* **Vivo package names are best effort.** The scan lists only packages that exist on your phone. Unknown
  `com.vivo.*`, `com.bbk.*`, `com.iqoo.*` packages show as unselected `[vendor]`. Telephony, launcher, settings,
  Wi-Fi, input method, default browser/dialer/SMS and anything in your "never purge" list are protected in code.
* **Disabling system apps can break features.** Start with the `[safe]` tier. Restore from Settings > Restore.
* **TLS**: KitKat's trust store predates Let's Encrypt, so ISRG Root X1/X2 are bundled as additional anchors next to the
  system store (`res/raw`). Hostname checks stay on.
* **Lock screen**: this is a launcher-level lock. It cannot block the notification shade, the recents key, or a
  power-button reboot, and a 4-digit PIN is a privacy screen, not strong security.
* **Animation scales** cannot be changed without `WRITE_SECURE_SETTINGS`; Clarity strips the launcher's own window
  animations instead. Brightness uses `WRITE_SETTINGS` (grant it on Android 6+).

## Online file formats

Bloat list (`catalog-samples/bloat_vivo.json`): `{"safe":[...],"caution":[...],"never":[...]}`

Theme presets (`catalog-samples/presets.json`): `{"presets":[{"name","mode":"stock|ios","accent":"#RRGGBB","wallpaper":"https://...","iconpack":"https://...zip"}]}`

Icon pack: a ZIP of `<package.name>.png` files in the root (max 256 KB each, 8 MB total).

Store catalog (`catalog-samples/catalog.json`):
`{"apps":[{"package","name","summary","version","versionCode","url","sha256","minSdk","size"}]}`
Entries with `minSdk` above 19 are ignored. Without `sha256` the app warns before installing.

OTA manifest: `{"versionCode":2,"versionName":"1.1","url":"https://.../LumenLauncher.apk","sha256":"<hex>"}`
