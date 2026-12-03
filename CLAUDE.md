# CLAUDE.md — ShadeSwitch / One UI QS Lag Fix

LSPosed module (modern **libxposed API 102**) that reduces Quick Settings lag on Samsung
One UI. It is built from independent hook modules, each switchable live from the companion
app: media-wave sampling, panel blur radius and album-art colour caching, plus profiling
probes that only measure. The app has Basic (presets) and Advanced (per-module controls,
Hook Inspector, benchmark, logs) modes.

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
| Media card (all) | 5.4% | wave renderers 4.9%, colour extraction 0.4% | **media_wave** and **media_colors** modules | Class/field missing → hook not attached, stock behaviour |
| Status bar icons | 5.4% | (third-party: see below) | Measures who requests layout | — |
| Binder on main thread | 2.8% | various | Nothing | — |
| Blur | 0.6% CPU (GPU cost not in this number) | `blur.domain.interactor.SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)` → `SemBlurInfo.Builder.setRadius`; animation `blur.SecQpBlurController.doBlur(float, SecPanelBlurBinding$BlurType)` | **window_blur** scales the radius (stock 250 on this phone) | Radius 0 (blur blocked) is left alone; method missing → not attached |
| QS tile state / binder refresh | 0.2% | `QSTileImpl.refreshState` / `handleUpdateState` | Nothing. A debounce would only make tiles show stale state. | — |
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
Claim reduced work, not "fixes lag". Gains must be measured per device.

## Hook modules
| Module id (`HookTargets.MOD_*`) | Config keys | Hook(s) | Effect |
| --- | --- | --- | --- |
| `media_wave` | `opt_media_wave`, `legacy_step` (2–32, default 10), `colorful_step` (1–8, default 8) | legacy `MultiWaveAreaTrackRenderer` constructors; colourful `MultiWaveAreaTrackRenderer$WaveStyle` constructors; colourful `setWaveStyles(List)` | `stepX` raised to ≥ step; switching off restores originals on live instances |
| `window_blur` | `opt_window_blur`, `blur_scale` (0–100 %) | `SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int)` | radius × scale; applies from the next panel expansion |
| `media_colors` | `opt_media_colors` | `MediaShaderColorExtractor.extractColorsFromDrawable(Drawable)` | returns cached immutable `ExtractedColors` while the artwork bitmap (identity + generationId) is unchanged |
| `probes` | `profiling` | `ViewRootImpl.doTraversal` / `requestLayout` (shade window only), NSSL `applyCurrentState` / `onMeasure`, shade window `onMeasure`, `SecQpBlurController.doBlur`, `QSImpl.setQsExpansion`, wave draw methods | timing, frame pacing, layout-request origins. Hooked only while profiling is on, unhooked after |
| `core` | `enabled`, `verbose_logging`, `verbose_modules` (CSV) | `Instrumentation.callApplicationOnCreate` (context capture) | master switch, logging |

Presets (`core/Presets`): **Stock / Off** (enabled=false), **Balanced** (wave 10/8, blur stock,
colour cache on; the default), **Maximum smoothness** (id `smooth`: legacy 16, blur 50%),
**Battery + performance** (id `battery`: legacy 20, blur 25%). `Presets.match` maps any config to a preset or **Custom**; diagnostics keys
(verbose, profiling) never affect the match.

## Layout
```
app/src/main/java/com/samsung/music/qs/lagfix/
  SamsungMusicWavesHook.java   libxposed entry (META-INF/xposed/java_init.list); keep name
  core/      pure Java, no Android imports, unit-tested: ModuleConfig, Presets, Platform, ClassContract,
             DexClassNames, ResolverCache, StepPolicy,
             BlurPolicy, WeakKeyCache, InstanceTracker, LatencyStats, ShadeTiming, LayoutOrigins,
             LogBuffer, OneUiVersion, DeviceNames, HookTargets, StatusEvaluator, Contract
  hook/      runs inside SystemUI: HookRuntime (config, state, logs, reporter), HookModule (base:
             guarded install, resolveClass, defensive lookups), DexScanner (structural fallback),
             Modules (install order), ContextCapture,
             MediaWaveModule, BlurModule, MediaColorsModule, ProbeModule
  app/       companion app: ModuleApp (XposedService binding), ConfigStore, StatusProvider,
             StatusStore, Diagnostics, RootShell (optional System UI restart), Ui, MainActivity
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
- Interceptors return `chain.proceed()`'s result. The one deliberate exception is the colour cache,
  which returns a cached immutable result instead of calling Samsung's extractor.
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
- Don't add hooks that skip frames, layout passes or tile refreshes: measured gain was negligible
  and the failure mode is a stuck or stale panel.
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
