# CLAUDE.md — ShadeSwitch / One UI QS Lag Fix

LSPosed module (modern **libxposed API 102**) that reduces Quick Settings lag on Samsung
One UI. It is built from independent hook modules, each switchable live from the companion
app: media-wave sampling, media-wave frame-rate cap, panel blur radius, album-art colour caching,
QuickStar tile image caching and System UI animation style (views and Compose), plus profiling probes that only measure. The app has
Simple (animation style, six presets, animation & lag check, health check) and Advanced (the eight-layer audit as collapsible sections with search and per-layer
reset, Layer 7 root tools, Hook Inspector, benchmark, logs) modes.

Only `com.android.systemui` is hooked (`META-INF/xposed/scope.list`, `staticScope=true`).

**Fork:** a modified fork of [cybr47/ShadeSwitch](https://github.com/cybr47/ShadeSwitch), which is
based on Samsung QS Lag Fix ([Xposed-Modules-Repo/com.samsung.music.qs.lagfix](https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix)).
Upstream's NOTICE requires crediting the original `stepX` tweak in docs, NOTICE or an About section:
keep the upstream NOTICE text verbatim, the README credits, the app's "About and credits" card and
the Apache headers on Java files (`SamsungMusicWavesHook.java` is the one upstream file, marked modified).

## One UI 9 / Android 17 (API 37) compatibility
- **Static final fields are unmodifiable** for apps targeting API 37 (reflection → IllegalAccessException,
  JNI → crash). System UI targets 37, so this applies to code running inside it. The module writes only
  instance `int` fields (`HookModule.intField` rejects statics). The legacy renderer's `stepX` is an
  *instance* final (`0x0011 PUBLIC FINAL` in the dex) and stays writable on Android 17. The colourful
  `WaveStyle.stepX` (the renderer One UI 9 actually uses) is not final. If a future release refuses a write,
  `InstanceTracker` stops writing for that target and the error shows once in the Hook Inspector.
- **Lock-free MessageQueue** (API 37): don't reflect on MessageQueue internals. The module doesn't.
- **Large screens** ignore orientation/resizability limits at API 37: the app is a single scrolling
  column with no orientation lock, so tablets and Fold inner screens are fine.
- The companion app targets **API 37** (lint clean) and was checked on the S23U: UI, health check, export.
- **Quick Panel:** One UI 9 lets users resize tiles, sliders and the media player and splits Sound/Display
  modes out of the sliders ([9to5Google](https://9to5google.com/2026/05/13/samsung-one-ui-9-android-17-changelog/),
  [SamMobile](https://www.sammobile.com/news/samsung-galaxy-one-ui-9-features/)). None of the hooked classes
  are tile or slider classes; the media wave classes are the same whatever size the player is.
- Platform detection: `ro.build.version.oneui` (90000 = 9.0), else `Build.VERSION.SEM_PLATFORM_INT`
  (One UI = (value − 90000)/10000; the S23U reports 180000). `core/Platform` turns it into the health
  check's first row. It is informational: per-hook resolution decides what works.

## Hook resolution across One UI 9 devices
1. **Known names** (`HookTargets` candidate lists), synchronous, as before. All Galaxy models on a
   One UI 9 release share System UI's class names; this is the normal path.
2. **Structural fallback** (`hook/DexScanner`, `core/ClassContract`, `core/DexClassNames`,
   `core/ResolverCache`), only when no known name exists (e.g. a build that moved a class):
   - On a background thread, reads System UI's own APK dex files, keeps classes under
     `com/android/systemui/` whose simple name matches, loads them without initialising, and keeps the
     single class that has *every* member of the contract (fields and exact method signatures the hook
     uses). Two matches means none is used. Contracts contain only names seen in the S23U dex.
   - The result is cached in System UI's device-protected cache keyed by APK path, size and mtime, so the
     scan runs once per firmware. Measured on the S23U: 6 dex files, 40,010 classes, 192 ms.
   - Hooks for a scanned class attach on the main looper a moment after start; the Inspector says
     "found by structure: <class>".
   - Testing: `adb shell setprop debug.shadeswitch.dexscan force` (skip names, use cache) or `rescan`
     (skip names and cache), then restart System UI; `off` disables the fallback; empty = normal.
3. Not found either way → reported as "not on this build" and skipped.

## Bottleneck research (S23 Ultra, One UI 9.0, SystemUI 17, 2026-12-02)
Method: simpleperf/stack samples of System UI's main thread while pulling the shade
repeatedly with media playing, dexdump of the device's SystemUI.apk and framework.jar,
then on-device A/B with the module's own probes. Shares below are of System UI main-thread
samples (inclusive, so they overlap).

| Factor | Share | Classes / methods (verified in the device dex) | What ShadeSwitch does | Fallback |
| --- | --- | --- | --- | --- |
| Shade expansion / panel layout | 14.2% | `shade.NotificationShadeWindowView.onMeasure`, `android.view.ViewRootImpl.doTraversal(long)` (Android 17; `doTraversal()` before) | **Measures only** (probes). Skipping measure/layout passes leaves half-drawn panels. | Probe missing → not shown |
| Notification stack | 13.3% | `statusbar.notification.stack.NotificationStackScrollLayout.applyCurrentState()`, `onMeasure(int,int)` | Measures only | — |
| Kotlin flows / coroutines | 10.0% | many | Nothing (no safe single target) | — |
| Samsung QS Compose | 9.8% | `com.android.systemui.qs.QSImpl.setQsExpansion(float,float,float,float)` | Measures only; also starts the frame-pacing probe | — |
| Media card (all) | 5.4% | wave renderers 4.9%, colour extraction 0.4% | **media_wave**, **wave_rate** and **media_colors** modules | Class/field missing → hook not attached, stock behaviour |
| Status bar icons | 5.4% | (third-party: see below) | Measures who requests layout | — |
| Binder on main thread | 2.8% | various | Nothing | — |
| Blur | 0.6% CPU (GPU cost not in this number) | `blur.domain.interactor.SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)` → `SemBlurInfo.Builder.setRadius`; animation `blur.SecQpBlurController.doBlur(float, SecPanelBlurBinding$BlurType)` | **window_blur** scales the radius (stock 250 on this phone) | Radius 0 (blur blocked) is left alone; method missing → not attached |
| QS tile state / binder refresh | 0.2% | `QSTileImpl.handleRefreshState(Object)`, `TileLifecycleManager.executeSetBindService(boolean)` | Measures only (probes: 132 refreshes in 3 pulls, mean 0.46 ms, p95 1.3 ms, background looper; 2 binds ~8 µs). A debounce/TTL would only make tiles show stale state. | — |
| Resource inflation (cold start) | 0.3% | — | Nothing | — |

**Biggest single finding:** hidden shade relayouts. With the shade *closed*, System UI
re-laid out the whole NotificationShadeWindowView about 1.2 times a second (~18 ms each,
16–23 ms of main-thread time per second). The layout-request probe traced them to the
third-party **OneUIX** module (`io.github.soclear.oneuix`): its `NetWorkSpeed.render` calls
`SwitchableDoubleShadowTextView.setText` on every network-speed tick, and the text change
propagates `requestLayout` up to the shade root. That is outside this module's scope; the app
reports it in the Hook Inspector (origins are prefixed with `[package root]` for non-Samsung code).
Other modules seen hooking System UI on this phone: Dynamic Island (~15% self CPU in one trace),
Dress Room Advanced (hooks View drawing).

**Measured results on the S23 Ultra** (Spotify playing):
- Colourful wave `onDraw`: mean −34…−43%, p95 −39…−64% (stepX 2 → 8).
- Blur: radius 250 → 125 under the Smooth preset, confirmed through the hook's report.
- UI-thread frame pacing while the shade moves (Choreographer, alternating Stock/Smooth blocks,
  16 pulls each): missed vsyncs 13.9% → 10.1–11.1%, frame interval p95 18.9 → 16.7 ms.
- Whole-pipeline gfxinfo (`scripts/qs-bench.sh compare 15`, profiling off): 14.48% stock vs 14.75%
  on, janky. **No measurable overall difference.** GPU/RenderThread and other modules dominate.
- Wave frame-rate cap (v1.1.0, RenderNode replay), 8 s with QS open at 120 Hz: renderer `onDraw`
  1228 (stock) → 611 at 60 fps (−50%) → 300 at 30 fps (−75%); a real wave draw is ~130–250 µs.
  Screenshots at 30 fps: wave intact and moving, no clipping.
- Animation style (v1.2.0), phone-wide scale 0.5, Wi-Fi / Bluetooth long-press detail transition
  (`SceneTransitionLayoutState` start → finish in System UI's log, 3 runs each): System default ~205 ms /
  ~21 steps; Native 1.0x ~405 ms / ~46 steps; Snappy ~305 ms; Ultra Speed (0.35) ~145 ms. Applied live
  over adb with no restart (Compose re-read through `notifyChange`), and back to 0.50 live. Global setting
  untouched. The ~25–30 ms frame at the start is Samsung composing `SecPopupDetailScene`: not offered.
- QuickStar tile image cache (v1.3.0), two custom tile images: Samsung's open + decode 25.6–27.3 ms per
  image on the main thread → 3.6 ms reuse, on every tile-grid rebuild (first pull after each rotation).
- Panel switch (split panels, Notifications ↔ Quick Settings, v1.3.1), phone-wide 0.5x: Snappy forced
  0.75 before 1.3.1 (408–425 ms per switch); with min(fixed, phone-wide) 350–370 ms. Every switch drops
  ~4–10 frames in its first ~100 ms with the module on or off: Samsung's `updateConstraints` → full shade
  measure, Compose tile-grid recomposition, `SecPanelSplitHelper.slide` (Java streams per touch event),
  notification-row blur. Other modules' hook machinery ~6% of that window. Then 120 fps. Not offered.
  To swipe between panels over adb, swipe left in the empty area under the notifications (e.g. y=1800)
  and right across the Quick Settings header (y=320): swiping across a notification dismisses it.
Claim reduced work, not "fixes lag". Gains must be measured per device.

### Landscape / full-screen video (S23 Ultra, YouTube 4K60, 2026-12-03)
The landscape stutter is **not** video, blur or the media card. The hidden shade window keeps its old
size and configuration after a rotation; System UI applies the new one on the first touch
(`SecQuickStatusBarHeaderView: Orientation is changed while Shade window was hidden`). Per rotation the
status bar freezes ~75–340 ms on that swipe; the first landscape pull after a System UI start draws its
first shade frame after 0.35–0.65 s. Later pulls in the same orientation are smooth (120 frames, 0 over
16.7 ms). Breakdown in docs/ONEUI9-ANALYSIS.md. Tested and **not** shipped: a pre-warm that re-applies the
hidden window's own params (`WindowManager.updateViewLayout`) right after the rotation. It forces a
layout pass, but WM keeps a hidden window at its old size, so nothing moved off the swipe (74 / 337 ms
with, 125 / 76 ms without). System UI's process/window configuration callbacks also don't fire while the
shade is hidden; rotation is only visible through DisplayManager. Measuring this: a swipe that starts
at the top centre hits the Dynamic Island module, so open the shade in portrait with
`cmd statusbar expand-settings`, then rotate and swipe.

### Eight-layer audit (v1.1.0; Layer 8 in v1.3.0)
Every item is an entry in `core/OptimizationCatalog` (`core/OptimizationModule`: id, layer, kind,
title, plainDescription, technicalDetails, evidence, impactRating, visualTradeoff,
requiresRootOrShizuku, config keys, hook ids). Kinds: OPTIMIZATION, MEASUREMENT, ROOT_TOOL, STATUS,
NOT_OFFERED. The README has the full matrix. Decisions worth keeping:
- **L1 media:** the colourful wave redraws itself from two places, `WaveSeekbar$frameCallback$1.doFrame`
  (invalidate + re-post while `isWavePlaying`) and `MultiWaveAreaTrackRenderer.onDraw`
  (`if (motionActivity > 0) view.invalidate()`). Gating the callback alone changed nothing, so
  `WaveRateModule` wraps `WaveSeekbarProgressDrawable.draw(Canvas)` and `WaveView.onDraw(Canvas)`:
  due frame → record the real draw into a module-owned `RenderNode` and draw it; other frames →
  replay the node and `postInvalidateOnAnimation()`. Never cached when not playing, pressed,
  software canvas or size changed. Phase is `System.nanoTime()`-based, so speed is kept.
  Album-art decode runs on background executors: not offered.
- **L2 blur:** `SemBlurInfo.Builder.setCanvasScale` only affects BLUR_MODE_CANVAS; the panel uses
  `Builder(0)` (window blur), so downsampling isn't reachable. Radius is the lever. Static scrim
  mid-drag isn't offered (the blur jumps at release).
- **L3 tiles / L4 views:** measured only. No TTL cache, no hardware layers (the media card redraws
  every frame), no skipped passes, no hidden footer (QuickStar does that).
- **L5 animation:** System UI has **two clocks**. Views: `AnimationModule` hooks
  `ValueAnimator.setDurationScale(float)` (public static, hidden) and replaces the value; live changes
  re-invoke the setter with the last system value (no field write). `getDurationScale` is public only
  from API 33 (reflection below). Compose (One UI 9's QS panel, tiles, the long-press detail scene) reads
  `Settings.Global.getFloat(cr, "animator_duration_scale", 1f)` and observes the URI, never ValueAnimator:
  the module hooks that `getFloat` overload, calls `proceed()` and returns the policy value for that one
  key only; live changes call `notifyChange` on the setting's URI (nothing is written). 1.1.0 only had the
  view clock, so it never touched Compose. Modes (`core/AnimationPolicy`): `system`, `fixed`
  (`anim_duration`% of Samsung's design: 100 native whatever the phone-wide value; below 100 (75 snappy,
  25–50 fast) it is min(fixed, phone-wide) since v1.3.1, so a speed-up never slows a 0.5x phone down)
  and `relative` (1.1.0's `anim_scale`% of the phone-wide value). 0 and invalid values pass through.
  Tile icons: Compose `QuickTile` plays `Icon.getDrawable` (animated) only when the tile state changed and
  `expansionFraction >= 1` (QS fully open, always true for taps with split panels); Auto rotate's Lottie
  morph was verified (~600 ms). The Bluetooth tile icon is a static vector in this firmware: no morph exists.
  Bluetooth list/scan work already runs off the main thread: nothing to defer.
- **L6 Samsung:** QuickStar / Theme Park / Good Lock are detected (`<queries>` in the manifest); no
  overlays targeted System UI on the S23U. Monet colours are computed per theme change: not offered.
- **L7 system (root only, `app/SystemTools`):** one `su` script reads pid, `oom_score_adj` (−800),
  cpuset / cpu cgroup, compiler filter (stock `speed-profile`, reason bg-dexopt), overlays and
  `debug.hwui.renderer` (`skiavk`). `cmd package compile -m speed -f com.android.systemui` (~5 s) and
  revert with `-m speed-profile -f`, then restart System UI: all hooks still attach and fire under
  `speed` (checked). Priority / cgroup writes are not offered: ActivityManager overwrites them
  (System UI sits in cpuset `restricted`, cores 0–2, while dozing). Shizuku isn't used: every
  LSPosed install has root, and Shizuku's shell identity can't read System UI's process files.
- **L8 landscape & video:** `LandscapeModule` caches QuickStar tile images
  (`QuickSettingSceneViewModel.openDrawableFromUri(Uri)`): Bitmap per URI, validated by fstat of the
  provider fd (dev/ino/size/mtime), user 0 only, LRU 16 images / 24 MB, cleared when off or on low memory,
  new `BitmapDrawable` per call. Not offered (with evidence): layout caching/throttling, the pre-warm
  above, a blur → scrim swap during video (RenderThread ~1/7 of main-thread samples in the stall), media
  card isolation (0.5% of the stall).
- Other costs seen: `SecSeekBarObserver.onChanged` ~12/s at ~0.7 ms (seek position; left alone).
  System UI makes up to ~2,200 invalidations/s under load, so never hook invalidation globally.

## Hook modules
| Module id (`HookTargets.MOD_*`) | Config keys | Hook(s) | Effect |
| --- | --- | --- | --- |
| `media_wave` | `opt_media_wave`, `legacy_step` (2–32, default 10), `colorful_step` (1–8, default 8) | legacy `MultiWaveAreaTrackRenderer` constructors; colourful `MultiWaveAreaTrackRenderer$WaveStyle` constructors; colourful `setWaveStyles(List)` | `stepX` raised to ≥ step; switching off restores originals on live instances |
| `wave_rate` | `wave_fps` (0 = stock, else 20–60; default 60) | `WaveSeekbarProgressDrawable.draw(Canvas)`, `WaveView.onDraw(Canvas)` (colourful wave, One UI 9) | redraw at most `wave_fps`; in-between frames replay a recorded `RenderNode` (`core/WaveRatePolicy`) |
| `window_blur` | `opt_window_blur`, `blur_scale` (0–100 %) | `SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)` | radius × scale; applies from the next panel expansion |
| `animation` | `anim_mode` (`system`/`fixed`/`relative`, default `fixed`), `anim_duration` (25–100 %, default 100), `anim_scale` (50–100 %, relative mode; 1.1.0 key) | `ValueAnimator.setDurationScale(float)` (views), `Settings.Global.getFloat(ContentResolver,String,float)` for `animator_duration_scale` (Compose) | System UI only: fixed % of Samsung's design, or % of the phone-wide scale (`core/AnimationPolicy`); 0 stays 0. A 1.1.0 config without `anim_mode` migrates to `relative` if `anim_scale` < 100, else `system` |
| `media_colors` | `opt_media_colors` | `MediaShaderColorExtractor.extractColorsFromDrawable(Drawable)` | returns cached immutable `ExtractedColors` while the artwork bitmap (identity + generationId) is unchanged |
| `landscape` | `opt_tile_images` | `QuickSettingSceneViewModel.openDrawableFromUri(Uri)` | returns a new `BitmapDrawable` over the cached Bitmap while the QuickStar image file is unchanged |
| `probes` | `profiling` | `ViewRootImpl.doTraversal` / `requestLayout` (shade window only), NSSL `applyCurrentState` / `onMeasure`, shade window `onMeasure`, `SecQpBlurController.doBlur`, `QSImpl.setQsExpansion`, wave draw methods, `QSTileImpl.handleRefreshState`, `TileLifecycleManager.executeSetBindService` | timing, frame pacing, layout-request origins. Hooked only while profiling is on, unhooked after |
| `core` | `enabled`, `verbose_logging`, `verbose_modules` (CSV) | `Instrumentation.callApplicationOnCreate` (context capture) | master switch, logging |

Presets (`core/Presets`, v1.2.0; each has icon, title, summary, bestFor, three badges, changes, trade-offs):
**Flagship Silk** (id `silk`, the default and `Presets.DEFAULT`: wave 10/8, 60 fps, colour cache, blur stock,
animations native 1.0x), **Snappy & Smooth** (`snappy`: Silk + blur 75%, animations 0.75x), **Ultra Speed**
(`smooth`: legacy 16, blur 25%, animations 0.35x), **Zero Visual Loss** (`zero_loss`: wave 10/8, colour
cache, animations system), **Battery Saver Smooth** (`battery`: legacy 20, 30 fps, blur 25%, animations
0.75x), **Stock / Safe Mode** (`stock`: enabled=false). `balanced` (1.1.0's default) is an alias that
applies Silk and has no card. A 1.1.0 Balanced config (animations at system) now matches **Custom**.
No preset promises a Bluetooth icon morph or scan deferral: the firmware has neither. `Presets.match` maps any config to a preset or **Custom**; diagnostics keys
(verbose, profiling) never affect the match. Since v1.3.0 every enabled preset also turns on the tile image
cache (`opt_tile_images`, default true, so a 1.2.0 config keeps matching its preset).

## Layout
```
app/src/main/java/com/samsung/music/qs/lagfix/
  SamsungMusicWavesHook.java   libxposed entry (META-INF/xposed/java_init.list); keep name
  core/      pure Java, no Android imports, unit-tested: ModuleConfig, Presets, Platform, ClassContract,
             DexClassNames, ResolverCache, StepPolicy, WaveRatePolicy, AnimationPolicy,
             OptimizationModule, OptimizationCatalog (eight-layer audit),
             BlurPolicy, WeakKeyCache, InstanceTracker, LatencyStats, ShadeTiming, LayoutOrigins,
             LogBuffer, OneUiVersion, DeviceNames, HookTargets, StatusEvaluator, Contract
  hook/      runs inside SystemUI: HookRuntime (config, state, logs, reporter), HookModule (base:
             guarded install, resolveClass, defensive lookups), DexScanner (structural fallback),
             Modules (install order), ContextCapture,
             MediaWaveModule, BlurModule, MediaColorsModule, WaveRateModule, AnimationModule, LandscapeModule,
             ProbeModule, Frames (Choreographer frame interval)
  app/       companion app: ModuleApp (XposedService binding), ConfigStore, StatusProvider,
             StatusStore, Diagnostics, RootShell (optional System UI restart), SystemTools (Layer 6/7:
             customiser detection, root check, AOT compile/revert), Ui, MainActivity
app/src/main/res/drawable/ic_launcher_{background,foreground,monochrome}.xml   adaptive vector icon
app/src/test/java/...          JUnit 4 tests for core/ (fixture dex in app/src/test/resources/dex/)
scripts/qs-bench.sh            adb CLI: status, presets, config, gfxinfo A/B benchmark
scripts/verify-apks.py         APK packaging checks used by CI
```

## IPC
- **App → SystemUI (config):** libxposed remote preferences, group `Contract.PREFS_GROUP`.
  The app writes through `io.github.libxposed:service`. SystemUI reads them read-only via
  `XposedInterface.getRemotePreferences` and listens for changes; `HookRuntime` notifies each
  module's `onConfigChanged(previous, next)`. `ping_nonce` / `reset_nonce` are commands
  ("report now", "reset counters"), not settings.
- **SystemUI → App (status):** `ContentResolver.call(content://<appId>.status, "report", bundle)`
  from the `ShadeSwitch-report` HandlerThread. `Contract.REPORT_PROTOCOL` = 2 (full config,
  per-hook module, timings, shade pacing, module extras). `StatusProvider` accepts `report` only
  from the `com.android.systemui` UID. `status` / `logs` / `ping` / `set` / `preset` / `reset` are
  allowed for shell (adb), root and the app itself.
- **Framework facts** (enabled, scope, SystemUI loaded/stale): `XposedService.getScope()` /
  `getRunningTargets()`. A stale target or a version mismatch → banner "System UI restart required".

## Conventions / rules
- Hook code must never throw into SystemUI: resolve everything in try/catch, hook only after the
  whole contract for a target resolves, catch inside interceptors. `module.prop` keeps
  `exceptionMode=protective` as a backstop.
- Interceptors return `chain.proceed()`'s result. Deliberate exceptions: the colour cache, which
  returns a cached immutable result instead of calling Samsung's extractor, the tile image cache (a new
  BitmapDrawable over a validated cached Bitmap), and the Compose animation
  clock, which calls `proceed()` first and replaces the float only for `animator_duration_scale`.
- `HookModule.findDeclared` refuses ambiguous overloads: a new One UI that adds an overload shows
  as "not on this build" rather than hooking the wrong method.
- No blocking IPC on SystemUI's main thread. Field writes to renderer objects happen on the main looper.
- Track instances by **identity** (`InstanceTracker`, `WeakKeyCache`). `WaveStyle` may be a Kotlin
  data class whose `hashCode` changes with `stepX`: never put renderer/style objects in a `HashMap`.
- Don't add class names you haven't seen in a real SystemUI dex. New One UI builds get new
  candidates in `core/HookTargets.java`, plus a line in docs/ about which APK they came from.
  Structural contracts follow the same rule: only members seen in a real dex, and every member must match.
- The dex scan must never run on the startup path or the main thread, and only on a name miss.
- Never write static fields, and never write a field through JNI.
- Don't add hooks that skip panel frames, layout passes or tile refreshes: measured gain was negligible
  and the failure mode is a stuck or stale panel. The one allowed kind of throttling is a decorative
  animation's own draw (the media wave), and only by replaying its last recorded drawing so the view
  still draws every frame.
- `core/` stays free of Android imports so `./gradlew :app:testDebugUnitTest` runs on the JVM.
- The xposed API dependency is `compileOnly` (never bundle it). The service library is `implementation`.
- Same applicationId for every branch/variant. Don't rename the package.

## Build / test
JDK 17+ (CI uses 21), SDK platform 37 + build-tools 37.0.0. AGP 9.5.3, Gradle 9.9.3 (checksum-pinned).
```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleRelease
python3 scripts/verify-apks.py <debug.apk> <release.apk>   # needs ANDROID_HOME and JAVA_HOME (apkanalyzer)
```
targetSdk is 37 (checked on the S23U, One UI 9.0 / Android 17); lint reports no issues.
Locally on this Mac: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`.

## Not verified here
Physical testing: Galaxy S23 Ultra only. Class contracts were verified against One UI 9 SystemUI 17
(two S23U region builds, see docs/ONEUI9-ANALYSIS.md); no other model's System UI APK was available.
Other One UI 9 phones and tablets are expected to resolve by name, and otherwise by structure. The
in-app Hook Inspector reports per target which path worked; ask users for the exported log.
