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

## What's new in 1.3.0
### Why pulling the shade down in landscape stutters
Measured on the S23 Ultra with a 4K60 YouTube video full screen. The stutter is **not** caused by the
video, the panel blur or the media player card. While the shade is hidden, Android doesn't give it
the new orientation, so System UI re-lays out the whole shade on your first swipe after each rotation:

- The status bar froze for about **75–340 ms** on the first swipe after a rotation.
- The first landscape pull after System UI starts drew its first frame after **0.35–0.65 s**.
- Every later pull in the same orientation was smooth (120 frames, none over 16.7 ms).

### QuickStar tile image cache
Part of that relayout was System UI decoding your QuickStar custom tile images again, on the main
thread, every time the tile grid was rebuilt. 1.3.0 keeps each decoded image and reuses it while the
image file is unchanged:

| Per custom tile image, per tile-grid rebuild | Stock | 1.3.0 |
| --- | --- | --- |
| Main-thread time (S23 Ultra, two images) | 25.6–27.3 ms | 3.6 ms |

That is about 44 ms less work on the first pull after each rotation with two images. It's on in
every preset except Stock / Safe Mode, and it does nothing if you don't use QuickStar tile images.
A changed image is decoded again; the cache holds at most 16 images / 24 MB and clears on low memory.

### Layer 8 · Landscape & video (Advanced)
A new audit section with the tile image cache switch and what was researched and left out, with
evidence:
- **Layout caching / throttling after a rotation:** the shade has to be laid out once for the new
  size; skipping it would show the wrong shape.
- **Pre-warming the hidden shade after a rotation:** built and tested on the phone. Android keeps the
  hidden window at its old size, so the swipe still did the work. Doing it for real would mean
  showing the shade over your video.
- **Swapping blur for a plain scrim during video:** the stall is on the CPU, not the GPU; blur wasn't
  among the samples. Lower the blur in Layer 2 if your GPU is the limit.
- **Isolating the media card:** it was 0.5% of the stall.

The Quick Health Check has an **L8** row, and the Hook Inspector shows how many images were reused
and Samsung's decode time next to the reuse time.

### Updating from 1.2.0
Your preset stays selected: the new cache is on by default, matching every preset except Stock.

## Honest expectations
1.3.0 removes repeated image decoding; most of the landscape relayout is Samsung's own layout work
that has to run once per rotation, so the first swipe after rotating can still hitch. Measure on your
own phone with the built-in benchmark.

## Install or update
Install `ShadeSwitch-v1.3.0.apk` (updates earlier versions in place), make sure it's enabled in your
LSPosed manager with scope **System UI**, then restart System UI. Open the app and run the
**Quick Health Check**.

## Verify the download
| | |
| --- | --- |
| File | `ShadeSwitch-v1.3.0.apk` (251,947 bytes) |
| SHA-256 | `64cfd0aa6e678844a165ee7780bd53129d895b3232a966d11cbe7bf42932e8e6` |
| Package | `com.samsung.music.qs.lagfix`, version 1.3.0 (code 9), targetSdk 37, minSdk 31 |
| Signing certificate | `CN=Android Debug` (same key as earlier releases), SHA-256 `f36774e766a1ee1780e3653c131295320a5002e857a7af5e4fb50d6783c3155e` |
| Build | Release variant: R8-minified, non-debuggable, APK signature scheme v3 (minSdk 31) |

Licensed under Apache 2.0. Not affiliated with Samsung.
