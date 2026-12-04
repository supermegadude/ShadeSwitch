/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import com.samsung.music.qs.lagfix.core.OptimizationModule.Impact;
import com.samsung.music.qs.lagfix.core.OptimizationModule.Kind;
import com.samsung.music.qs.lagfix.core.OptimizationModule.Layer;
import com.samsung.music.qs.lagfix.core.OptimizationModule.Tradeoff;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every item of the eight-layer Quick Settings audit, researched on a Galaxy S23 Ultra (One UI 9.0,
 * Android 17, System UI 17): what ShadeSwitch changes, what it only measures, the root tools, and
 * what was looked at and deliberately left alone, each with its reason. Numbers are from that phone.
 */
public final class OptimizationCatalog {
    private OptimizationCatalog() {}

    private static final String TILE_IMAGE_EVIDENCE = "S23U with two QuickStar tile images (3.6 MB each decoded): "
            + "Samsung's open + decode took 25.6–27.3 ms per image on the main thread; reusing it takes 3.6 ms (the "
            + "provider open and fstat that check the file). That is about 44 ms less per rebuild of the tile grid, which "
            + "happens on the first pull-down after every rotation.";

    public static final List<OptimizationModule> ALL = List.of(
            // ------------------------------------------------------------ Layer 1: media
            new OptimizationModule("media_wave_sampling", Layer.MEDIA, Kind.OPTIMIZATION,
                    "Lighter wave sampling",
                    "The playback wave is drawn with one point every 8–10 px instead of every 2 px. Same shape, fewer points to draw.",
                    "Raises stepX on MultiWaveAreaTrackRenderer (legacy) and MultiWaveAreaTrackRenderer$WaveStyle (colourful, "
                            + "One UI 9), re-applied after setWaveStyles(List). Instance fields only; tracked by identity; switching "
                            + "off restores Samsung's values on live objects. The colourful renderer clamps stepX to 1..8.",
                    "S23U, Spotify: colourful wave onDraw mean −34…−43%, p95 −39…−64% (stepX 2 → 8). The media card was 5.4% "
                            + "of System UI main-thread samples while the shade moved.",
                    Impact.MEDIUM, Tradeoff.NONE, false,
                    List.of(ModuleConfig.KEY_MEDIA_WAVE, ModuleConfig.KEY_LEGACY_STEP, ModuleConfig.KEY_COLORFUL_STEP),
                    HookTargets.WAVE_HOOKS),
            new OptimizationModule("wave_frame_rate", Layer.MEDIA, Kind.OPTIMIZATION,
                    "Wave frame-rate cap",
                    "The playback wave redraws at most 60, 40, 30 or 20 times a second instead of on every display frame. "
                            + "The panel itself, scrolling and touch still run at the full refresh rate.",
                    "One UI 9's wave redraws itself every frame: WaveSeekbar's frameCallback.doFrame invalidates while "
                            + "isWavePlaying, and MultiWaveAreaTrackRenderer.onDraw invalidates again while the spring is "
                            + "moving. The hook wraps WaveSeekbarProgressDrawable.draw and WaveView.onDraw: on a due frame it "
                            + "records Samsung's real draw into a module-owned RenderNode; on the frames in between it replays "
                            + "that node and asks for the next frame, so Samsung's path code doesn't run. It never caches when "
                            + "playback stopped, the bar is pressed, the canvas is software or the size changed. A late frame "
                            + "always redraws. At 120 Hz: 60 fps = every 2nd frame, 30 = every 4th. The legacy (One UI 6-8) "
                            + "wave is not affected.",
                    "S23 Ultra, 8 s with Quick Settings open: renderer onDraw calls 1228 (stock) -> 611 at 60 fps (-50%) "
                            + "-> 300 at 30 fps (-75%); each real wave draw costs about 130-250 us of main-thread time. "
                            + "Screenshots at 30 fps show the wave intact and moving.",
                    Impact.MEDIUM, Tradeoff.MINIMAL, false,
                    List.of(ModuleConfig.KEY_WAVE_FPS), HookTargets.WAVE_RATE_HOOKS),
            new OptimizationModule("album_art_colors", Layer.MEDIA, Kind.OPTIMIZATION,
                    "Album-art colour cache",
                    "The media card's colours are worked out once per cover instead of every time the card rebinds.",
                    "MediaShaderColorExtractor.extractColorsFromDrawable(Drawable) returns the cached immutable ExtractedColors "
                            + "while the artwork bitmap (identity + generationId) is unchanged. Weak keys, small LRU.",
                    "Colour extraction was 0.4% of main-thread samples; the cache turns repeat extractions into a lookup.",
                    Impact.SUBTLE, Tradeoff.NONE, false,
                    List.of(ModuleConfig.KEY_MEDIA_COLORS), List.of(HookTargets.MEDIA_COLOR_CACHE)),
            new OptimizationModule("album_art_decode", Layer.MEDIA, Kind.NOT_OFFERED,
                    "Album-art decode / Palette throttling",
                    "Not offered: artwork decoding didn't show up on System UI's main thread, so there is nothing to win on the frame path.",
                    "Artwork is loaded and scaled by the media data pipeline on background executors; the main thread only "
                            + "binds the finished bitmap. Throttling it would only delay new artwork after a track change.",
                    "Not present among main-thread samples in the S23U trace while pulling the shade with media playing.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),

            // ------------------------------------------------------------ Layer 2: blur
            new OptimizationModule("blur_radius", Layer.BLUR, Kind.OPTIMIZATION,
                    "Lighter panel blur",
                    "Scales the background blur behind Quick Settings. 100% is Samsung's look; lower is less work for the GPU and "
                            + "shows more of the wallpaper. 0% gives a plain dimmed background (no blur).",
                    "Scales the radius passed to SecPanelWindowBlurInteractor.getSemBlurInfoBuilder(int) → SemBlurInfo.Builder"
                            + ".setRadius. SurfaceFlinger's blur cost grows with radius (more downsample passes). A radius of 0 "
                            + "(blur blocked, e.g. power saving) is left alone. Applies from the next pull-down.",
                    "Radius 250 → 125 at 50%, confirmed through the hook's report. CPU share of blur was 0.6%; the GPU / "
                            + "SurfaceFlinger cost is not in that number, so the gain is larger on weaker GPUs.",
                    Impact.MEDIUM, Tradeoff.NOTICEABLE, false,
                    List.of(ModuleConfig.KEY_BLUR, ModuleConfig.KEY_BLUR_SCALE), List.of(HookTargets.BLUR_RADIUS)),
            new OptimizationModule("blur_downsampling", Layer.BLUR, Kind.NOT_OFFERED,
                    "Blur downsampling",
                    "Not offered: Samsung's panel blur gives System UI no downsampling setting to change.",
                    "SemBlurInfo.Builder.setCanvasScale(int) (default 8) only applies to BLUR_MODE_CANVAS; System UI builds the "
                            + "panel blur with Builder(0), the window blur mode, where SurfaceFlinger picks its own downsampling. "
                            + "Lowering the radius (above) is the lever that reaches SurfaceFlinger.",
                    "Read from the S23U framework.jar (SemBlurInfo$Builder) and System UI's getSemBlurInfoBuilder bytecode.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),
            new OptimizationModule("blur_static_scrim", Layer.BLUR, Kind.NOT_OFFERED,
                    "Static scrim only while dragging",
                    "Not offered as a separate switch: freezing the blur mid-drag makes it jump when you let go. Use 0% blur for a plain scrim all the time.",
                    "SecQpBlurController.doBlur(float, BlurType) animates the blur with the expansion fraction. Skipping those "
                            + "updates during a drag would show a sudden change at the end of the gesture.",
                    "doBlur is timed by the 'Quick panel blur animation' probe, so its cost on your phone is visible.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of(HookTargets.PROBE_QP_BLUR)),

            // ------------------------------------------------------------ Layer 3: tiles
            new OptimizationModule("tile_refresh_probe", Layer.TILES, Kind.MEASUREMENT,
                    "Tile state refresh timing",
                    "Measures how often tiles refresh their state and how long each refresh takes. Changes nothing.",
                    "Times QSTileImpl.handleRefreshState(Object) (runs on the tiles' background looper, not the UI thread) "
                            + "while profiling is on.",
                    "Tile state work was 0.2% of System UI main-thread samples on the S23U.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of(HookTargets.PROBE_TILE_REFRESH)),
            new OptimizationModule("tile_bind_probe", Layer.TILES, Kind.MEASUREMENT,
                    "Custom tile service binding",
                    "Counts and times third-party tile bind/unbind calls (binder IPC to other apps). Changes nothing.",
                    "Times TileLifecycleManager.executeSetBindService(boolean) while profiling is on. A tile that binds on "
                            + "every pull-down shows up here.",
                    "Binder on the main thread was 2.8% overall on the S23U, spread across many callers.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of(HookTargets.PROBE_TILE_BIND)),
            new OptimizationModule("tile_cache_ttl", Layer.TILES, Kind.NOT_OFFERED,
                    "Tile state cache / debounce",
                    "Not offered: caching tile state would show Wi-Fi, Bluetooth and other toggles in an old state, for a 0.2% saving.",
                    "A TTL cache or debounce on QSTileImpl.refreshState / handleUpdateState delays state changes by design. "
                            + "TileServices already bind lazily and unbind on a timer.",
                    "0.2% of main-thread samples; the failure mode (a toggle that shows the wrong state) is worse than the gain.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),

            // ------------------------------------------------------------ Layer 4: views
            new OptimizationModule("layout_tracing", Layer.VIEWS, Kind.MEASUREMENT,
                    "Layout cascade tracing",
                    "Finds what keeps re-laying out the shade, including while it's closed, and names the app or module responsible.",
                    "ViewRootImpl.requestLayout / doTraversal for the NotificationShade window only, with a sampled stack origin; "
                            + "plus NotificationStackScrollLayout.applyCurrentState / onMeasure and the shade window's onMeasure. "
                            + "Non-Samsung origins are prefixed with their package.",
                    "Found the biggest single cost on the S23U: the OneUIX module re-laid out the whole shade ~1.2×/s "
                            + "(~18 ms each) with the shade closed.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(),
                    List.of(HookTargets.PROBE_LAYOUT_REQUESTS, HookTargets.PROBE_SHADE_FRAMES, HookTargets.PROBE_NSSL_APPLY,
                            HookTargets.PROBE_NSSL_MEASURE, HookTargets.PROBE_WINDOW_MEASURE)),
            new OptimizationModule("hardware_layers", Layer.VIEWS, Kind.NOT_OFFERED,
                    "Hardware layers on tiles and media card",
                    "Not offered: the panel is already cached by the GPU, and the media card redraws every frame, so a layer would add work.",
                    "On One UI 9 the shade moves through RenderNode properties (2 panel draws measured over 6 pull-downs), so "
                            + "display lists are reused already. A LAYER_TYPE_HARDWARE on the media card would be re-rendered on every "
                            + "wave frame and then composited: extra memory and an extra pass.",
                    "Measured draw counts on the S23U; see the README's Quick Settings audit.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),
            new OptimizationModule("skip_passes", Layer.VIEWS, Kind.NOT_OFFERED,
                    "Skipping measure / layout passes",
                    "Not offered: skipping layout passes leaves half-drawn or stuck panels.",
                    "Shade expansion and panel layout were 14.2% and the notification stack 13.3% of main-thread samples, but "
                            + "both are needed for a correct frame. The probes measure them instead.",
                    "Earlier testing: negligible measured gain; the failure mode is a stuck or half-drawn panel.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),
            new OptimizationModule("hide_footer", Layer.VIEWS, Kind.NOT_OFFERED,
                    "Hiding heavy panel elements",
                    "Not offered: hiding parts of the panel changes what it does. QuickStar (Good Lock) can hide elements safely.",
                    "Removing views from Samsung's QS Compose hierarchy from a hook risks state mismatches across One UI updates.",
                    "Out of scope for a performance module.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),

            // ------------------------------------------------------------ Layer 5: animation
            new OptimizationModule("animation_speed", Layer.ANIMATION, Kind.OPTIMIZATION,
                    "Animation style",
                    "Choose how long System UI's animations last: Native (Samsung's full 1.0x length, even if Developer options "
                            + "speeds the phone up), Snappy (0.75x), Fast (0.25–0.5x) or System default. Snappy and Fast never run slower "
                            + "than your phone-wide setting. Apps keep the phone-wide setting.",
                    "Two clocks in the System UI process only. Views: ValueAnimator.setDurationScale(float) (hidden static) is "
                            + "hooked and its argument replaced. Compose (One UI 9's Quick Settings panel, tiles, the long-press "
                            + "Wi-Fi/Bluetooth detail scene): androidx reads Settings.Global.getFloat(resolver, \"animator_duration_scale\", 1f) "
                            + "and observes that URI, so the value returned for that key is replaced. Live changes re-send the view "
                            + "scale and notifyChange the setting URI; nothing is written. 0 (animations removed) stays 0. "
                            + "Before 1.2.0 only the view clock was changed, so the Compose panel ignored this setting.",
                    "S23U with the phone-wide scale at 0.5: Wi-Fi detail transition 207 ms and Bluetooth 235 ms (half of "
                            + "Samsung's design); the auto-rotate tile's Lottie morph plays in full. Native restores 1.0x inside System UI.",
                    Impact.MEDIUM, Tradeoff.NOTICEABLE, false,
                    List.of(ModuleConfig.KEY_ANIM_MODE, ModuleConfig.KEY_ANIM_DURATION, ModuleConfig.KEY_ANIM_SCALE),
                    HookTargets.ANIM_HOOKS),
            new OptimizationModule("expansion_probe", Layer.ANIMATION, Kind.MEASUREMENT,
                    "Shade frame pacing",
                    "Measures missed frames and frame intervals while the shade moves. Changes nothing.",
                    "Choreographer callback every vsync while QSImpl.setQsExpansion changes; also times setQsExpansion itself.",
                    "S23U: missed vsyncs 13.9% → 10.1–11.1% and frame interval p95 18.9 → 16.7 ms (Stock vs the 1.0 Smooth preset, 16 pulls each).",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of(HookTargets.PROBE_QS_EXPANSION)),

            // ------------------------------------------------------------ Layer 6: Samsung / Good Lock
            new OptimizationModule("goodlock_detection", Layer.SAMSUNG, Kind.STATUS,
                    "Good Lock / QuickStar detection",
                    "Tells you if QuickStar or Theme Park is installed, since they change the panel too. Useful when comparing results.",
                    "Package check for com.samsung.android.qstuner (QuickStar), com.samsung.android.themedesigner (Theme Park) "
                            + "and com.samsung.android.goodlock. With root, also counts enabled overlays that target System UI.",
                    "Shown in the Quick Health Check as information.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),
            new OptimizationModule("dynamic_colour", Layer.SAMSUNG, Kind.NOT_OFFERED,
                    "Dynamic colour (Monet) caching",
                    "Not offered: the colour palette is computed when the wallpaper or theme changes, not while you pull the shade.",
                    "Theme colours are resolved into resources once per change; no per-frame palette work showed up in the trace.",
                    "Not present among main-thread samples while pulling the shade.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),

            // ------------------------------------------------------------ Layer 7: process (root)
            new OptimizationModule("aot_speed", Layer.SYSTEM, Kind.ROOT_TOOL,
                    "Compile System UI ahead of time (speed)",
                    "Compiles all of System UI's code to machine code instead of only the parts Android has seen used. "
                            + "Can make rarely used paths start faster. Revert returns to Samsung's default.",
                    "cmd package compile -m speed -f com.android.systemui; revert with -m speed-profile -f. Stock is speed-profile "
                            + "(reason bg-dexopt). Takes effect after a System UI restart. More code is compiled, so storage "
                            + "and memory use rise slightly. Root (su) only: Shizuku isn't needed because every LSPosed / Vector "
                            + "install already has root, and Shizuku's shell identity can't read System UI's process files.",
                    "Hot paths are already compiled under speed-profile, so expect little or no change on the shade's main path; "
                            + "measure with the benchmark before and after.",
                    Impact.SUBTLE, Tradeoff.NONE, true, List.of(), List.of()),
            new OptimizationModule("memory_protection", Layer.SYSTEM, Kind.STATUS,
                    "Low-memory protection",
                    "Shows whether Android protects System UI from being killed when memory is low. It is persistent by design.",
                    "Reads /proc/<pid>/oom_score_adj (−800 = persistent system process) and the cpuset / cpu cgroup.",
                    "S23U: oom_score_adj −800, cpu cgroup top-app. Nothing to improve; shown so you can confirm it.",
                    Impact.NONE, Tradeoff.NONE, true, List.of(), List.of()),
            new OptimizationModule("process_priority", Layer.SYSTEM, Kind.NOT_OFFERED,
                    "Raising System UI's priority / cgroup",
                    "Not offered: Android and Samsung's scheduler already manage System UI's priority and would overwrite changes.",
                    "ActivityManager moves System UI between cpusets (e.g. restricted 0–2 while the screen is off, top-app when "
                            + "in use) and the main thread / RenderThread already get boosted scheduling. Writing cgroups or "
                            + "real-time priorities by hand fights that and can starve other threads.",
                    "Observed on the S23U: cpuset restricted (cores 0–2) while dozing; top-app cpu cgroup.",
                    Impact.NONE, Tradeoff.NONE, true, List.of(), List.of()),
            new OptimizationModule("hwui_props", Layer.SYSTEM, Kind.STATUS,
                    "HWUI renderer properties",
                    "Shows which renderer System UI's drawing uses. Not changed: these are read at startup and wrong values can break drawing.",
                    "Reads debug.hwui.renderer (skiavk = Skia on Vulkan on the S23U) and ro.hwui.* cache sizes.",
                    "Informational.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),

            // ------------------------------------------------------------ Layer 8: landscape & video
            new OptimizationModule("tile_image_cache", Layer.LANDSCAPE, Kind.OPTIMIZATION,
                    "QuickStar tile image cache",
                    "Custom tile images set in QuickStar are decoded once and reused, instead of being read and decoded again "
                            + "every time the panel is rebuilt (after every rotation, for example). A changed image is decoded again.",
                    "QuickSettingSceneViewModel.openDrawableFromUri(Uri) opens the image through QuickStar's content provider and "
                            + "runs BitmapFactory.decodeStream on the main thread. The hook keeps the decoded Bitmap per URI, checked "
                            + "against the file's device, inode, size and modification time (fstat through the same provider), and "
                            + "returns a new BitmapDrawable each call. At most 16 images / 24 MB; cleared when switched off or on "
                            + "low memory. Only for the main user. Without custom tile images it does nothing.",
                    TILE_IMAGE_EVIDENCE,
                    Impact.SUBTLE, Tradeoff.NONE, false,
                    List.of(ModuleConfig.KEY_TILE_IMAGES), List.of(HookTargets.TILE_IMAGE_CACHE)),
            new OptimizationModule("landscape_prewarm", Layer.LANDSCAPE, Kind.NOT_OFFERED,
                    "Pre-warming the shade after a rotation",
                    "Not offered: it was built and tested, and Android doesn't let System UI lay out the hidden shade for "
                            + "the new orientation before you open it, so the first swipe still did the work.",
                    "While the shade window is hidden it keeps its old size and configuration; Samsung logs \"Orientation is "
                            + "changed while Shade window was hidden\" and applies it on the next touch. The experiment re-applied "
                            + "the hidden window's own layout params (WindowManager.updateViewLayout) about 0.5 s after a rotation, "
                            + "detected through DisplayManager. System UI ran a layout pass, but the window stayed at its old size "
                            + "(1080x2316 after turning to landscape) and Samsung's postponed path still ran on the swipe. Doing "
                            + "it for real would mean showing the shade window while you watch, which isn't acceptable.",
                    "S23U, YouTube full screen, rotate then swipe: status bar stall 125 / 76 ms without it, 74 / 337 ms with "
                            + "it; Samsung's postponed path ran every time either way.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),
            new OptimizationModule("landscape_layout_cache", Layer.LANDSCAPE, Kind.NOT_OFFERED,
                    "Landscape layout caching / layout throttling",
                    "Not offered: System UI has to lay the panel out for the new size once; skipping or caching that would "
                            + "show a panel with the wrong shape.",
                    "The stall is one measure/layout of the whole shade window for the new orientation (performTraversals 35% "
                            + "of the stall, Compose grid measure 9%, QSContainerImpl.onLayout 10%). It happens once per rotation; "
                            + "every later pull-down in the same orientation was smooth (120 frames, none over 16.7 ms).",
                    "S23U, YouTube 4K60 full screen: first swipe after a rotation stalled the status bar 75–340 ms; the first "
                            + "landscape pull after a System UI restart took 0.5–1 s (first frame 513 ms, worst 679 ms). Other modules hooking System UI "
                            + "(Dress Room Advanced) were on the stack for a part of it.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),
            new OptimizationModule("video_blur_scrim", Layer.LANDSCAPE, Kind.NOT_OFFERED,
                    "Swapping blur for a scrim during video",
                    "Not offered: the blur isn't what makes landscape pull-downs stutter. Lower the blur (Layer 2) if your GPU is the limit.",
                    "With video playing, RenderThread had about a seventh of the main thread's samples during the stall: the "
                            + "frame is late because the main thread is busy, not because the GPU is. SecQpBlurController.doBlur "
                            + "was not among the stall's samples.",
                    "simpleperf of System UI on the S23U, YouTube 4K60 full screen.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()),
            new OptimizationModule("media_isolation", Layer.LANDSCAPE, Kind.NOT_OFFERED,
                    "Isolating the media card while video plays",
                    "Not offered: the media card was 0.5% of the stall. Deferring it would make the player appear late.",
                    "The media card (wave, artwork, colours) is already covered by Layer 1. In the landscape stall it was "
                            + "0.5% of main-thread samples.",
                    "simpleperf of System UI on the S23U, YouTube 4K60 full screen.",
                    Impact.NONE, Tradeoff.NONE, false, List.of(), List.of()));

    /** Items of {@code layer}, in catalogue order. */
    public static List<OptimizationModule> inLayer(Layer layer) {
        List<OptimizationModule> out = new ArrayList<>();
        for (OptimizationModule m : ALL) if (m.layer == layer) out.add(m);
        return out;
    }

    public static OptimizationModule byId(String id) {
        for (OptimizationModule m : ALL) if (m.id.equals(id)) return m;
        return null;
    }

    /** Config keys owned by {@code layer}'s items. */
    public static List<String> keys(Layer layer) {
        List<String> keys = new ArrayList<>();
        for (OptimizationModule m : inLayer(layer)) keys.addAll(m.configKeys);
        return keys;
    }

    /** {@code config} with {@code layer}'s settings back to the default preset (Flagship Silk). */
    public static ModuleConfig resetLayer(Layer layer, ModuleConfig config) {
        Map<String, Object> current = new LinkedHashMap<>(config.toMap());
        Map<String, Object> defaults = Presets.apply(Presets.DEFAULT, config).toMap();
        for (String key : keys(layer)) current.put(key, defaults.get(key));
        return ModuleConfig.from(current);
    }
}
