**ShadeSwitch is a modified fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch)** by cybr47,
which is based on [Samsung QS Lag Fix](https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
The original optimisation, raising the media wave's `stepX` in `MultiWaveAreaTrackRenderer`, comes from
those projects.

> **Tested on hardware: Samsung Galaxy S23 Ultra** (SM-S918U1, One UI 9.0, Android 17). Other One UI 9
> phones and tablets are supported through the same System UI classes and structure-based hooks, but
> have not been run yet. Reports from other models are welcome.

> **Disclaimer:** use at your own risk. Rooting, unlocking the bootloader and running Xposed
> modules already carry risk. I'm not responsible for bricked devices, boot loops, data loss,
> voided warranties, tripped Knox or any other damage. Back up before installing. ShadeSwitch is
> provided "as is", without warranty, under the Apache License 2.0.

## What's new in 1.2.0
### Native-length animations, Compose panel included
If you set Developer options → Animator duration scale to 0.5x, every Quick Settings animation runs at
half length. On One UI 9 that made the Wi-Fi and Bluetooth long-press pop-ups feel rushed: the
transition ran in about 205 ms instead of Samsung's ~405 ms.

1.2.0 adds **Animation style** for System UI only. Apps keep your phone-wide setting.

| Style | System UI animations | Long-press Wi-Fi / Bluetooth on a 0.5x S23 Ultra |
| --- | --- | --- |
| **Native 1.0x** | Samsung's full length | ~405 ms, ~46 animation steps |
| **Snappy 0.75x** | 75% of Samsung's length | ~305 ms |
| **Fast 0.35x** (25–100% in Advanced) | 35% | ~145 ms |
| **System default** | Your phone-wide setting | ~205 ms, ~21 steps |

One UI 9's Compose Quick Settings panel reads the animation setting itself, so 1.1.0's animation speed
never reached it. 1.2.0 covers both of System UI's animation clocks: views and Compose. Changes apply
live, with no restart.

What it doesn't change:
- The Bluetooth tile icon has no morph animation in One UI 9; it changes instantly, stock or not.
- The pop-ups have one slower frame (about 25–30 ms) while Samsung builds the panel. That frame is
  the same on stock.
- Bluetooth's device list and scanning already run off the main thread, so there was nothing safe
  to defer.

### Six presets
| Preset | Animations | Looks | Battery |
| --- | --- | --- | --- |
| ✨ **Flagship Silk** (recommended, default) | Native 1.0x | Unchanged | Normal |
| ⚡ **Snappy & Smooth** | 0.75x | Slightly lighter blur | Normal |
| 🚀 **Ultra Speed** | 0.35x | Light blur | Lower |
| 🛡 **Zero Visual Loss** | System default | Unchanged | Normal |
| 🔋 **Battery Saver Smooth** | 0.75x | Light blur, 30 fps wave | Lowest |
| ↩ **Stock / Safe Mode** | System default | Stock | Stock |

Every preset except Stock keeps the media-wave and album-art colour savings from 1.1.0.

### Simple mode
The Basic tab is now **Simple**:
- An animation style picker that shows your phone-wide setting.
- Preset cards with badges, "best for" and a details list of what changes and the trade-off.
- An **Animation & lag check**: steps to try, a live readout of the timing System UI is using, and
  **Compare with Stock / Restore my settings**.

### Updating from 1.1.0
Nothing changes on its own. If you never touched animation speed, animations stay on **System
default** and the app shows **Custom** until you pick a preset or a style. If you had set a
percentage, it's kept under Advanced → Animation style → *% of system*. `balanced` still works from
adb and now applies Flagship Silk.

## Honest expectations
These changes cut specific work System UI does and let you choose how long its animations take.
Whole-pipeline jank on the S23 Ultra is dominated by Samsung's own layout and GPU work and by other
modules, so measure on your own phone with the built-in benchmark rather than expecting "no lag".

## Install or update
Install `ShadeSwitch-v1.2.0.apk` (updates earlier versions in place), make sure it's enabled in your
LSPosed manager with scope **System UI**, then restart System UI. Open the app and run the
**Quick Health Check**.

## Verify the download
| | |
| --- | --- |
| File | `ShadeSwitch-v1.2.0.apk` (243,954 bytes) |
| SHA-256 | `0efc27517091a83dc8a75a602448e18f24ad527994058c070cbb6cb698012968` |
| Package | `com.samsung.music.qs.lagfix`, version 1.2.0 (code 8), targetSdk 37, minSdk 31 |
| Signing certificate | `CN=Android Debug` (same key as earlier releases), SHA-256 `f36774e766a1ee1780e3653c131295320a5002e857a7af5e4fb50d6783c3155e` |
| Build | Release variant: R8-minified, non-debuggable, APK signature scheme v3 (minSdk 31) |

Licensed under Apache 2.0. Not affiliated with Samsung.
