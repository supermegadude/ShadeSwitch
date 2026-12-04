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

## What's fixed in 1.3.1
### Snappy made switching between Notifications and Quick Settings slower
If your phone's Developer options → Animator duration scale was already quicker than Snappy (for
example 0.5x), Snappy & Smooth still ran System UI at 0.75x. On a 0.5x phone that made every panel
animation about 50% longer than stock, most noticeably when you swipe between the Notifications and
Quick Settings panels.

Snappy and Fast (and any Advanced length under 100%) now never run slower than your phone-wide
setting. **Native 1.0x is unchanged**: it still restores Samsung's full-length animations on purpose.

| Swipe between the split panels (S23 Ultra, phone-wide 0.5x, Snappy & Smooth) | 1.3.0 | 1.3.1 |
| --- | --- | --- |
| Length of the switch | ~408–425 ms | ~350–370 ms |

### What this doesn't change
Each switch drops a few frames in its first ~100 ms, with or without ShadeSwitch. That's Samsung's own
work on the main thread when the switch starts: re-applying the panel's layout constraints and
measuring the whole shade, recomposing the tile grid, and per-touch slide work. After that the switch
runs at the full 120 fps. ShadeSwitch doesn't skip layout or frames, because that leaves half-drawn
panels. Other modules add to it on some phones: on the test phone, Dress Room Advanced's drawing hooks
were about 6% of that moment, and OneUIX's network-speed indicator re-lays out the open panel about
once a second.

## Install or update
Install `ShadeSwitch-v1.3.1.apk` (updates earlier versions in place), make sure it's enabled in your
LSPosed manager with scope **System UI**, then restart System UI. Your preset stays selected.

## Verify the download
| | |
| --- | --- |
| File | `ShadeSwitch-v1.3.1.apk` (251,947 bytes) |
| SHA-256 | `f032170b2509ff47b6a7b24213cc888d0ce808902bd75a8d8b2c5c26b88932b8` |
| Package | `com.samsung.music.qs.lagfix`, version 1.3.1 (code 10), targetSdk 37, minSdk 31 |
| Signing certificate | `CN=Android Debug` (same key as earlier releases), SHA-256 `f36774e766a1ee1780e3653c131295320a5002e857a7af5e4fb50d6783c3155e` |
| Build | Release variant: R8-minified, non-debuggable, APK signature scheme v3 (minSdk 31) |

Licensed under Apache 2.0. Not affiliated with Samsung.
