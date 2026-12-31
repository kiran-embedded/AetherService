# AetherService

Lightweight headless Android Quick Settings (QS) tile provider for **AETHER Kernel** on Xiaomi Redmi Note 10 (`mojito` / `sunny`, SM6150, Android 16/17).

## Quick Settings Tiles
| Tile | Description |
| :--- | :--- |
| **Bypass Charging** | Toggles charging bypass to reduce battery heat during heavy load |
| **DC Dimming** | Controls panel DC dimming / anti-flicker mode |
| **HBM** | Toggles High Brightness Mode for outdoor visibility |
| **Hi-Fi Audio** | Switches high-resolution audio path |
| **USB Shield** | Controls USB data/charging protection state |
| **FPS Meter** | Toggles the companion real-time FPS overlay |

## Design Highlights
- **No platform signature required:** avoids `sharedUserId="android.uid.system"` and signature-only permissions so it installs cleanly as a standard user/systemless APK.
- **Direct-boot aware:** uses `android:directBootAware="true"` and `RECEIVE_BOOT_COMPLETED` to restore tile registrations after reboot/OTA.
- **Zero recents footprint:** headless tile services plus a `noHistory` preferences activity (`AetherQsPreferencesActivity`).
- **Low overhead:** single background `HandlerThread` IPC worker (`AetherIpcHelper`) with `allowBackup="false"`.

## Project Layout
```
src/com/aether/service/
  AetherIpcHelper.java             Background sysfs/IPC worker & state cache
  AetherQsBootReceiver.java        Boot receiver for tile state restoration
  AetherQsPreferencesActivity.java Minimal preferences UI
  BypassChargingTileService.java   Bypass charging QS tile
  DcDimmingTileService.java        DC dimming QS tile
  FpsMeterTileService.java         FPS meter toggle QS tile
  HbmTileService.java              HBM QS tile
  HiFiAudioTileService.java        Hi-Fi audio QS tile
  UsbShieldTileService.java        USB shield QS tile
res/drawable/                      Vector QS tile icons
AndroidManifest.xml                App manifest (minSdk 26, targetSdk 34)
build_apk.sh                       AAPT2 + javac + D8 + apksigner build script
```

## Build
```bash
./build_apk.sh
```
Signing uses `AETHER_KEYSTORE` and `AETHER_KEYSTORE_PASS` environment variables if provided, or falls back to a local debug keystore (never included in this repository).

## Compatibility
- **Device:** Xiaomi Redmi Note 10 (`mojito` / `sunny`, SM6150)
- **Kernel:** AETHER Kernel (`v2.2.1`+)
- **Android:** 8.0+ (`minSdk 26`), tested on Android 16/17

## Author
[kiran-embedded](https://github.com/kiran-embedded)
