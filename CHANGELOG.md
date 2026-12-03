# Changelog

All notable changes to this fork. Versions follow [Semantic Versioning](https://semver.org/).
Internal `versionCode` keeps increasing across all builds (1.0.0 = 4, 1.0.1 = 5, 1.0.2 = 6) so earlier
test builds update in place.

## 1.0.2 — 2026-12-02
- The app's **About and credits** card now shows a use-at-your-own-risk disclaimer, matching the README.
  No hook changes.

## 1.0.1 — 2026-12-02
### One UI 9 / Android 17 hardening
- **Structural hook resolution** for One UI 9 builds that move a class: when no known name exists,
  a background scan of System UI's own dex files finds the one class with exactly the members the
  hook uses (`ClassContract`), refusing ambiguous matches. The result is cached per firmware in System
  UI's device-protected storage. Measured on the S23 Ultra: 6 dex files, 40,010 classes, 192 ms,
  all five optimisation targets found correctly. It never runs on the startup path.
- Android 17 static-final rule: the module never writes static fields, and only writes instance `stepX`.
  The legacy renderer's `stepX` is an instance final, which stays writable. If a future release
  refuses the write, the tracker stops writing and reports it once instead of failing every frame.
- The app now targets **API 37** (lint clean); checked on the S23 Ultra.
- Health check leads with a **platform row**: One UI 9 / Android 17 shows as verified; newer, older
  or non-Samsung builds are labelled. One UI is read from `ro.build.version.oneui`, else
  `SEM_PLATFORM_INT` (180000 = One UI 9.0 on the S23 Ultra).
- Hook Inspector notes *found by structure* and *instance final* per hook.
- `debug.shadeswitch.dexscan` system property (`force`, `rescan`, `off`) to test the fallback.

### Attribution
- This repository is now a GitHub fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch).
- Credits for cybr47/ShadeSwitch and Samsung QS Lag Fix in the README, NOTICE (upstream text kept
  verbatim, fork notice added), Apache headers on all Java sources, and a new **About and credits**
  card in the app.
- README states that physical testing was done on a Galaxy S23 Ultra.

### Tests
- 92 JVM tests (new: dex reader with a d8-built fixture, structural contracts, resolver cache,
  platform detection, blocked field writes).

## 1.0.0 — 2026-12-02
First release of this fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch)
(based on [Samsung QS Lag Fix](https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix)).

### Optimisations (independent hook modules, switchable live)
- **Media wave sampling:** raises `stepX` on the legacy (`audiovisseekbar…MultiWaveAreaTrackRenderer`)
  and colourful (`colorfulwave…MultiWaveAreaTrackRenderer$WaveStyle`) wave renderers, re-applied
  after `setWaveStyles`. Defaults 10 / 8 (stock 2). Switching off restores Samsung's values on
  live instances (identity-tracked, weak references).
- **Panel blur radius:** scales the radius passed to
  `SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)` (0–100%). A radius of 0 is left alone.
- **Album-art colour cache:** `MediaShaderColorExtractor.extractColorsFromDrawable` returns the
  cached immutable result while the artwork bitmap (identity + generationId) is unchanged.

### Measurement
- Profiling probes, attached only while profiling is on: shade window traversal
  (`ViewRootImpl.doTraversal(long)` on Android 17) with Choreographer frame pacing, shade layout
  requests with stack-sampled origins (third-party packages labelled), notification stack
  `applyCurrentState` / `onMeasure`, shade window `onMeasure`, `QSImpl.setQsExpansion`,
  `SecQpBlurController.doBlur`, wave draw time and colour extraction time.

### App
- Basic mode: status banner (Active / Partially active / System UI restart required / Not active)
  with an optional root restart, four presets (Balanced, Maximum smoothness, Battery + performance,
  Stock / Off) with plain-English changes and trade-offs, Quick Health Check, device info.
- Advanced mode: master switch, per-module switches and sliders synced with presets (any edit
  shows *Custom*), per-module verbose logging, guided before/after benchmark, method timings,
  Hook Inspector, log viewer with copy / export / reset.
- Adaptive vector launcher icon with a themed (monochrome) layer.

### Platform and safety
- libxposed API 102 entry (`java_init.list`), static System UI scope, protective exception mode.
  `api` is `compileOnly`; `io.github.libxposed:service` 102 for app ↔ framework.
- Defensive resolution: candidate class lists, whole-contract resolution before hooking, refusal
  of ambiguous overloads, guarded interceptors, no blocking IPC on System UI's main thread.
- App ↔ System UI: libxposed remote preferences for config; a caller-checked ContentProvider for
  status reports. adb access via `scripts/qs-bench.sh` (status, logs, ping, preset, set, reset,
  gfxinfo benchmark and OFF/ON compare).
- Toolchain: AGP 9.5.3, Gradle 9.9.3 (checksum-pinned), compileSdk 37, build-tools 37.0.0,
  targetSdk 36. 79 JVM unit tests. CI builds, tests and lints every push and signs when keystore
  secrets are configured.

### Research
- Main-thread profile of the S23 Ultra shade, the OneUIX relayout finding and on-device
  measurements are in the [README](README.md#what-actually-makes-quick-settings-lag) and
  [CLAUDE.md](CLAUDE.md). Hook target evidence is in [docs/ONEUI9-ANALYSIS.md](docs/ONEUI9-ANALYSIS.md).

### Credits
The original `stepX` optimisation comes from Samsung QS Lag Fix / OneUI-QSlagfix (UN1CA 3) and
the upstream ShadeSwitch project, including its earlier move to libxposed API 102 and One UI 9
colourful-wave support.
