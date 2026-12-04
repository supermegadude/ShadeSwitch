# Changelog

All notable changes to this fork. Versions follow [Semantic Versioning](https://semver.org/).
Internal `versionCode` keeps increasing across all builds (1.0.0 = 4, 1.0.1 = 5, 1.0.2 = 6, 1.1.0 = 7, 1.2.0 = 8, 1.3.0 = 9, 1.3.1 = 10)
so earlier test builds update in place.

## 1.3.1 — 2026-12-03
Internal `versionCode` 10. Bug fix: Snappy made the panel switch slower on phones already sped up.

### Fixed
- **Snappy and Fast no longer slow a quicker phone down.** The fixed animation lengths below Native
  (Snappy 0.75x, Fast 0.35x, any Advanced value under 100%) now use the phone-wide Animator
  duration scale when that is already quicker. Before, a phone at 0.5x ran System UI at 0.75x under
  Snappy, so switching between Notifications and Quick Settings took longer than stock. Native 1.0x
  is unchanged: it still restores Samsung's full length on purpose.
- S23 Ultra, phone-wide 0.5x, Snappy & Smooth, swiping between the split panels: ~408–425 ms →
  ~350–370 ms per switch.

### Measured, not changed
- Each switch drops about 4–10 frames in its first ~100 ms, with or without ShadeSwitch (Stock:
  first frames 36–44 ms; with the module: 34–47 ms). It is Samsung's own work on the main thread: a
  full shade measure/layout after `NotificationsQSContainerController.updateConstraints`, Compose
  recomposing the tile grid, `SecPanelSplitHelper.slide` on every touch event, and the notification
  rows' blur. After that the switch runs at 120 fps. Skipping any of it would leave a half-drawn panel.
- Hooks from other modules were ~6% of that window (Dress Room Advanced wraps every `View.draw`), and
  OneUIX's network-speed text re-lays out the open panel about once a second.

## 1.3.0 — 2026-12-03
Internal `versionCode` 9. Landscape and full-screen video: what makes the pull-down stutter, the part
that can be fixed, and an eighth audit layer that explains the rest.

### Why landscape pull-downs stutter (S23 Ultra, YouTube 4K60 full screen)
- Not the video, the blur or the media card. While the shade is hidden, Android doesn't give it the
  new orientation; System UI re-lays out the whole shade on the first swipe after each rotation.
  That froze the status bar ~75–340 ms per rotation, and the first landscape pull after a System UI
  start drew its first frame after 0.35–0.65 s. Later pulls in the same orientation were smooth.
- Media card 0.5% of the stall; RenderThread ~1/7 of the main thread's samples (CPU-bound, not GPU).

### QuickStar tile image cache (`landscape` module, key `opt_tile_images`)
- `QuickSettingSceneViewModel.openDrawableFromUri(Uri)` decoded custom tile images on the main thread
  on every tile-grid rebuild. The Bitmap is now kept per image file (checked by device, inode, size
  and modification time through QuickStar's provider) and reused.
- S23 Ultra, two custom images: 25.6–27.3 ms decode → 3.6 ms reuse per image. On in every preset
  except Stock; switch in Advanced → Layer 8. Does nothing without QuickStar tile images.

### Layer 8 · Landscape & video (Advanced)
- The tile image cache, plus researched and **not offered** items with their evidence: layout
  caching/throttling, pre-warming the hidden shade after a rotation (built and tested: Android keeps
  the hidden window at its old size, so the swipe still did the work), a blur → scrim swap during
  video and isolating the media card.
- Health check row "L8 QuickStar tile image cache"; the Hook Inspector shows reuse counts and
  Samsung's decode time vs the reuse time.

## 1.2.0 — 2026-12-03
Internal `versionCode` 8. Native-length Quick Settings animations, the Compose panel included, and a
beginner-friendly Simple mode.

### Why Wi-Fi and Bluetooth felt rushed
- Long-pressing Wi-Fi or Bluetooth on One UI 9 opens a Compose scene (`SecQuickPanelScene` →
  `SecPopupDetailScene`). With Developer options → Animator duration scale at 0.5x it ran in about
  205 ms instead of Samsung's ~405 ms: halved, not skipped.
- One UI 9's Compose panel reads `Settings.Global.animator_duration_scale` itself and never looks at
  `ValueAnimator`, so 1.1.0's animation speed setting never reached it.
- Tile icon morphs play when the panel is fully open (Auto rotate's Lottie morph checked, ~600 ms).
  The Bluetooth tile icon is static in this firmware, so there is no Bluetooth morph to restore.

### Animation style (`animation`)
- New keys `anim_mode` (`system`, `fixed`, `relative`) and `anim_duration` (25–100% of Samsung's design).
  **Native 1.0x** (fixed 100) gives System UI Samsung's full-length animations even on a 0.5x phone,
  **Snappy** is 0.75x, **Fast** 0.35x (any 25–100% in Advanced), **System default** leaves it alone.
  `relative` keeps 1.1.0's `anim_scale` (% of the phone-wide value).
- A second hook covers the Compose clock: `Settings.Global.getFloat(…, "animator_duration_scale", …)`
  inside System UI returns the chosen value. Live changes notify the setting's URI so Compose re-reads
  it; nothing is written and apps are not affected.
- S23 Ultra, phone-wide 0.5x, long-press detail transition: ~205 ms stock → **~405 ms Native**
  (~46 animation steps instead of ~21), ~305 ms Snappy, ~145 ms Ultra Speed. Applied live, no restart.
- Migration: a 1.1.0 config with `anim_scale` < 100 becomes `relative` at the same percentage;
  100 (untouched) becomes `system`, so nothing changes until you pick a style or preset.

### Presets
- Six presets: **Flagship Silk** (recommended, new default: 1.1.0 Balanced + Native 1.0x),
  **Snappy & Smooth** (new), **Ultra Speed** (was Ultra performance: 0.35x, blur 25%),
  **Zero Visual Loss**, **Battery Saver Smooth** (0.75x) and **Stock / Safe Mode**.
- `balanced` still works from adb and applies Flagship Silk. A 1.1.0 Balanced config shows as
  **Custom** until you pick a preset, because its animations were left at the system setting.

### App
- Basic mode is now **Simple**: an Animation style picker that shows your phone-wide setting,
  preset cards with icon, badges (animations, looks, battery), "best for" and a details list, and
  an **Animation & lag check** with steps, a live readout of the view and Compose timing, and
  **Compare with Stock / Restore my settings**.
- Advanced → Layer 5: System / Fixed length / % of system with a duration slider; the Hook Inspector
  and health check cover both animation hooks. Reset buttons go back to Flagship Silk.
- `scripts/qs-bench.sh` and the adb provider accept `preset silk|snappy|…` and `anim_mode` / `anim_duration`.

### Tests
- 124 JVM tests (new: animation modes and migration, the six presets, styles per preset).

## 1.1.0 — 2026-12-03
Internal `versionCode` 7. A seven-layer audit of what makes Quick Settings slow on One UI 9, with
everything safe and measurable implemented, and the rest documented with the reason.

### New optimisations
- **Wave frame-rate cap** (`wave_rate`, key `wave_fps`: Samsung's, 60, 40, 30 or 20 fps). One UI 9's
  colourful wave redraws itself every frame. On due frames the hook records Samsung's real draw into a
  `RenderNode`; on the frames in between it replays that recording, so Samsung's path code runs less.
  S23 Ultra, 8 s with Quick Settings open at 120 Hz: renderer draws 1228 → 611 at 60 fps (−50%) →
  300 at 30 fps (−75%). Touch, scrolling and the panel keep the full refresh rate; the cap never
  applies while the bar is pressed, playback is stopped or the size changes.
- **Animation speed** (`animation`, key `anim_scale`: 50–100%). Multiplies the animator duration scale
  inside System UI only; the global setting is untouched. 75% → 0.375 when the system setting is 0.5.

### New measurement
- Probes for tile state refresh (`QSTileImpl.handleRefreshState`) and third-party tile binding
  (`TileLifecycleManager.executeSetBindService`). S23 Ultra: 132 refreshes in 3 pulls, mean 0.46 ms,
  on the tiles' background looper; tile work is not worth caching.

### Layer 7 root tools (optional, `su` only)
- Check System UI's AOT compile state, `oom_score_adj`, cgroups, overlays and HWUI renderer.
- Compile System UI with `speed` and revert to `speed-profile`, each after a confirmation, then offer
  a System UI restart. All hooks keep working under `speed` (checked on the S23 Ultra).

### Presets
- New **Zero visual loss** (wave sampling + colour cache only).
- **Balanced** (the default) now also caps the wave at 60 fps.
- *Maximum smoothness* is now **Ultra performance** (adds the 60 fps cap and 75% animations) and
  *Battery + performance* is now **Battery + smooth** (30 fps wave, 85% animations). IDs are unchanged
  (`smooth`, `battery`).
- Settings saved from 1.0's *Maximum smoothness* now show as **Custom**. Pick a preset again to update.

### App
- Advanced mode is organised by the seven audit layers: collapsible sections (remembered), search,
  Expand / Collapse all, **Reset all to Balanced** and **Reset category to default**. Each item shows
  impact and visible-change badges, a plain description, and technical details with the evidence.
  Items that were researched and rejected (tile cache TTL, hardware layers, blur downsampling,
  skipped layout passes, priority / cgroup changes and others) are listed as *Not offered* with why.
- Quick Health Check rows are labelled by layer and add Good Lock / QuickStar / Theme Park detection,
  overlays on System UI, AOT state and low-memory protection.
- `scripts/qs-bench.sh` accepts `preset zero_loss`, `set wave_fps=…` and `set anim_scale=…`.

### Fixes
- The structural dex scan now rescans when its cache predates a new hook contract.

### Tests
- 115 JVM tests (new: wave-rate and animation policies, the optimisation catalogue, layer rows).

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
