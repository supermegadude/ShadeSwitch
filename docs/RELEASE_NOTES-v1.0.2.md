**ShadeSwitch is a modified fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch)** by cybr47,
based on [Samsung QS Lag Fix](https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
Tested on hardware: **Samsung Galaxy S23 Ultra** (One UI 9.0, Android 17).

> **Disclaimer:** use at your own risk. Rooting, unlocking the bootloader and running Xposed
> modules already carry risk. I'm not responsible for bricked devices, boot loops, data loss,
> voided warranties, tripped Knox or any other damage. Back up before installing. ShadeSwitch is
> provided "as is", without warranty, under the Apache License 2.0.

## What's new in 1.0.2
- The app's **About and credits** card now shows the same use-at-your-own-risk disclaimer as the README.
- No hook changes. Everything in [1.0.1](https://github.com/supermegadude/ShadeSwitch/releases/tag/v1.0.1)
  (One UI 9 / Android 17 hardening, structural hook resolution, API 37) is included.

Verified on the S23 Ultra:
- Loaded in System UI with all five optimisation hooks attached and 0 errors.
- Panel blur goes from 250 → 125 px under the Maximum smoothness preset.
- The health check shows One UI 9.0 / API 37 as a supported platform.

## Install or update
Install `ShadeSwitch-v1.0.2.apk` (updates earlier versions in place), make sure it's enabled in your
LSPosed manager with scope **System UI**, then restart System UI. Open the app and run the
**Quick Health Check**.

## Verify the download
| | |
| --- | --- |
| File | `ShadeSwitch-v1.0.2.apk` (186,442 bytes) |
| SHA-256 | `b695e0b70965b0883f1098c5ee1de13e2879d7be152722be8df0cc4fb1e3ef4e` |
| Package | `com.samsung.music.qs.lagfix`, version 1.0.2 (code 6), targetSdk 37 |
| Signing certificate | `CN=Android Debug` (same key as earlier releases), SHA-256 `f36774e766a1ee1780e3653c131295320a5002e857a7af5e4fb50d6783c3155e` |
