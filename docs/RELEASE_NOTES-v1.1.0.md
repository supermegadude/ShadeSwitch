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

## What's new in 1.1.0
This release comes from a seven-layer audit of what makes Quick Settings slow on One UI 9: media,
blur, tiles, the view hierarchy, animation, Samsung customisation and the System UI process. Anything
safe that measurably reduced work was implemented. Everything else is listed in the app as
*measured* or *not offered*, with the reason. The full matrix is in the
[README](https://github.com/supermegadude/ShadeSwitch#the-seven-layer-audit).

### New optimisations
- **Wave frame-rate cap** (Samsung's, 60, 40, 30 or 20 fps). One UI 9's playback wave redraws on every
  display frame (120 a second on the S23 Ultra). With the cap, Samsung's wave drawing runs at the
  chosen rate and the frames in between replay the last recorded drawing. Touch, scrolling and the
  panel itself keep the full refresh rate.
  - S23 Ultra, 8 s with Quick Settings open: Samsung's wave renderer ran 1228 times stock, **611 at
    60 fps (−50%)** and **300 at 30 fps (−75%)**. Each real draw costs about 0.13–0.25 ms.
- **Animation speed** (50–100%). System UI's animations run in a shorter time, inside System UI only.
  Your global animation setting is untouched. At 75% with the system at 0.5×, System UI uses 0.375×.

### New measurement
- Tile state refresh and third-party tile binding probes. On the S23 Ultra, tile refreshes ran on a
  background thread (mean 0.46 ms) and added nothing to the panel's frames, so caching tile state
  isn't offered: it would only show toggles in an old state.

### Optional root tools (Layer 7)
- Check System UI's AOT compile state, low-memory protection, cgroups, overlays and renderer.
- Compile System UI fully ahead of time (`speed`) or revert to Samsung's default (`speed-profile`),
  each after a confirmation. Expect little or no change: the hot paths are already compiled.

### Presets
| Preset | What it changes | Visible change |
| --- | --- | --- |
| **Zero visual loss** (new) | Lighter wave sampling, album-art colour cache | None |
| **Balanced** (default) | Zero visual loss + wave capped at 60 fps | Wave moves at 60 fps on a 120 Hz screen |
| **Ultra performance** (was Maximum smoothness) | Balanced + coarser legacy wave, blur 50%, animations 75% | Less blur, quicker animations |
| **Battery + smooth** (was Battery + performance) | Coarsest legacy wave, wave 30 fps, blur 25%, animations 85% | Wave less fluid, more wallpaper shows through |
| **Stock / Off** | Nothing | — |

If you used 1.0's *Maximum smoothness*, the app now shows **Custom**. Pick a preset again to get the
new values.

### App
- Advanced mode is grouped by audit layer, with collapsible sections, search, *Reset category to
  default* and *Reset all to Balanced*. Each item shows its impact, whether you can see the change,
  and technical details with what was measured.
- The Quick Health Check is labelled by layer and adds Good Lock / QuickStar / Theme Park detection,
  AOT state and low-memory protection.

## Honest expectations
These changes cut specific work System UI does. Whole-pipeline jank on the S23 Ultra is dominated by
Samsung's own layout and GPU work and by other modules, so measure on your own phone with the
built-in benchmark rather than expecting "no lag".

## Install or update
Install `ShadeSwitch-v1.1.0.apk` (updates earlier versions in place), make sure it's enabled in your
LSPosed manager with scope **System UI**, then restart System UI. Open the app and run the
**Quick Health Check**.

## Verify the download
| | |
| --- | --- |
| File | `ShadeSwitch-v1.1.0.apk` (227,402 bytes) |
| SHA-256 | `78fe76f7eca1a2d1163f6f8bd3a122ad24849f77c96cd12a908685ad37fd6200` |
| Package | `com.samsung.music.qs.lagfix`, version 1.1.0 (code 7), targetSdk 37, minSdk 31 |
| Signing certificate | `CN=Android Debug` (same key as earlier releases), SHA-256 `f36774e766a1ee1780e3653c131295320a5002e857a7af5e4fb50d6783c3155e` |
| Build | Release variant: R8-minified, non-debuggable, APK signature v2 + v3 |

Licensed under Apache 2.0. Not affiliated with Samsung.
