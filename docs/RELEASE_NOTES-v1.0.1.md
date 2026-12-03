**ShadeSwitch is a modified fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch)** by cybr47,
which is based on [Samsung QS Lag Fix](https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
The original optimisation, raising the media wave's `stepX` in `MultiWaveAreaTrackRenderer`, comes from
those projects. This release hardens the fork for One UI 9 (Android 17 / API 37) across Galaxy devices.

> **Tested on hardware: Samsung Galaxy S23 Ultra** (SM-S918U1, One UI 9.0, Android 17).
> Other One UI 9 phones and tablets (S26 / S25 / S24 / S23, Z Fold / Z Flip, A series, Tab S) are
> supported through One UI 9 System UI analysis and defensive, structure-based hooks, but have not
> been run yet. Reports from other models are welcome; see the bug report template.

> **Disclaimer:** use at your own risk. Rooting, unlocking the bootloader and running Xposed
> modules already carry risk. I'm not responsible for bricked devices, boot loops, data loss,
> voided warranties, tripped Knox or any other damage. Back up before installing. ShadeSwitch is
> provided "as is", without warranty, under the Apache License 2.0.

## What's new in 1.0.1
### One UI 9 / Android 17 compatibility
- **Structural hook resolution.** Hooks still use the class names verified in the One UI 9 System UI
  dex first. If a device's build has moved a class, a one-time background scan of System UI's own dex
  files finds the single class with exactly the fields and method signatures the hook uses. Ambiguous
  matches are refused, and the result is cached until the next firmware update.
  - On the S23 Ultra, forced through the scan: 6 dex files, 40,010 classes, **192 ms**, all five
    targets found correctly.
  - It never runs on the startup path or the main thread.
- **Android 17 static-final rule:** the module never writes static fields. It writes only instance
  `stepX` values, which Android 17 still allows. If a future release blocks those writes, the module
  stops writing and reports it once.
- **App targets API 37**, lint clean, checked on the S23 Ultra.
- **Platform row in the Quick Health Check:** One UI 9 / Android 17 is marked as verified, and other
  versions are labelled clearly. One UI is detected from `ro.build.version.oneui` or `SEM_PLATFORM_INT`.
- The Hook Inspector shows whether each hook was found by name or by structure.

### Attribution and transparency
- The repository is now a **GitHub fork of cybr47/ShadeSwitch**.
- Credits in the README, NOTICE (upstream text kept verbatim, plus this fork's modification notice),
  Apache headers on all Java sources, and a new **About and credits** card in the app.

## Unchanged from 1.0.0
Presets (Balanced, Maximum smoothness, Battery + performance, Stock / Off), Advanced controls,
benchmark, Hook Inspector and logs work as before. The measured findings are in the
[README](https://github.com/supermegadude/ShadeSwitch#what-actually-makes-quick-settings-lag):
- The wave renderer draws 34–43% faster.
- System UI's UI thread misses fewer vsyncs while the shade moves.
- No measurable change in whole-pipeline `gfxinfo` jank.
- The biggest avoidable cost found was another module re-laying out the shade.

## Install or update
1. Root with an LSPosed implementation that supports **libxposed API 102**.
2. Install `ShadeSwitch-v1.0.1.apk` (it updates 1.0.0 in place), enable it in your LSPosed manager
   with scope **System UI**.
3. Restart System UI (reboot, or `adb shell su -c killall com.android.systemui`).
4. Open ShadeSwitch: the banner should say **Active**. Run the **Quick Health Check**.

## Verify the download
| | |
| --- | --- |
| File | `ShadeSwitch-v1.0.1.apk` (186,442 bytes) |
| SHA-256 | `253dfe85a1b17540d08ac8e6dbf9ab56774cecd53dbcc901e9d7825a2a42f4a0` |
| Package | `com.samsung.music.qs.lagfix`, version 1.0.1 (code 5), targetSdk 37, minSdk 31 |
| Signing certificate | `CN=Android Debug` (maintainer's own key, same as 1.0.0), SHA-256 `f36774e766a1ee1780e3653c131295320a5002e857a7af5e4fb50d6783c3155e` |
| Build | Release variant: R8-minified, non-debuggable, APK signature v2 + v3 |

Licensed under Apache 2.0. Not affiliated with Samsung.
