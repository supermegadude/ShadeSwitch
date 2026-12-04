/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SystemUI members the module hooks, grouped into independently switchable modules, with
 * candidate names per One UI build. Only add names that were actually seen in a SystemUI dex and
 * record the source APK in docs/. The hook side resolves the first candidate present and reports
 * which one, so a new One UI build that moves a class shows up as "missing" in the Hook Inspector
 * instead of crashing anything.
 *
 * <p>All class/method names below were verified in the S23 Ultra One UI 9 SystemUI dex
 * (S918U1UEU8GZIF, SystemUI 17, see docs/ONEUI9-ANALYSIS.md).
 */
public final class HookTargets {
    private HookTargets() {}

    // ---------------------------------------------------------------- modules

    public static final String MOD_MEDIA_WAVE = "media_wave";
    public static final String MOD_BLUR = "window_blur";
    public static final String MOD_MEDIA_COLORS = "media_colors";
    public static final String MOD_WAVE_RATE = "wave_rate";
    public static final String MOD_ANIMATION = "animation";
    public static final String MOD_LANDSCAPE = "landscape";
    public static final String MOD_PROBES = "probes";
    public static final String MOD_CORE = "core";

    /** Modules whose debug lines can be switched on individually (verbose_modules). */
    public static final List<String> LOGGABLE_MODULES = List.of(
            MOD_MEDIA_WAVE, MOD_WAVE_RATE, MOD_BLUR, MOD_MEDIA_COLORS, MOD_ANIMATION, MOD_LANDSCAPE, MOD_PROBES, MOD_CORE);

    // ---------------------------------------------------------------- hook ids

    public static final String LEGACY_WAVE = "legacy-wave-sampling";
    public static final String COLORFUL_STYLE = "colorful-wave-sampling";
    public static final String COLORFUL_UPDATES = "colorful-wave-style-updates";
    public static final String BLUR_RADIUS = "window-blur-radius";
    public static final String MEDIA_COLOR_CACHE = "media-color-cache";
    public static final String WAVE_RATE_VIEW = "wave-frame-rate-view";
    public static final String WAVE_RATE_SEEKBAR = "wave-frame-rate-seekbar";
    public static final String ANIM_SCALE = "animator-duration-scale";
    /** Compose's animation clock: reads the global setting through Settings.Global.getFloat. */
    public static final String ANIM_COMPOSE = "compose-duration-scale";
    /** QuickStar custom tile images: decoded on the main thread whenever the tile grid re-composes. */
    public static final String TILE_IMAGE_CACHE = "qs-tile-image-cache";
    public static final String LEGACY_DRAW = "legacy-wave-draw-profiler";
    public static final String COLORFUL_DRAW = "colorful-wave-draw-profiler";
    public static final String PROBE_SHADE_FRAMES = "probe-shade-frames";
    public static final String PROBE_LAYOUT_REQUESTS = "probe-shade-layout-requests";
    public static final String PROBE_NSSL_APPLY = "probe-nssl-apply-state";
    public static final String PROBE_NSSL_MEASURE = "probe-nssl-measure";
    public static final String PROBE_WINDOW_MEASURE = "probe-shade-window-measure";
    public static final String PROBE_QP_BLUR = "probe-qp-blur";
    public static final String PROBE_QS_EXPANSION = "probe-qs-expansion";
    public static final String PROBE_TILE_REFRESH = "probe-tile-refresh";
    public static final String PROBE_TILE_BIND = "probe-tile-service-bind";
    public static final String PROBE_WAVE_SEEKBAR_DRAW = "probe-wave-seekbar-draw";
    /** Timing key (not a separate hook): colour extraction measured inside the cache hook. */
    public static final String TIMING_COLOR_EXTRACT = "media-color-extract";
    public static final String CONTEXT_CAPTURE = "systemui-context-capture";

    /** Hooks whose attachment means the media-wave optimisation can take effect. */
    public static final List<String> WAVE_HOOKS = List.of(LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES);
    /** Hooks that change System UI behaviour (as opposed to measuring it). */
    public static final List<String> OPTIMIZATION_HOOKS = List.of(
            LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES, WAVE_RATE_VIEW, WAVE_RATE_SEEKBAR,
            BLUR_RADIUS, MEDIA_COLOR_CACHE, ANIM_SCALE, ANIM_COMPOSE, TILE_IMAGE_CACHE);
    /** Hooks of the landscape & video module. */
    public static final List<String> LANDSCAPE_HOOKS = List.of(TILE_IMAGE_CACHE);
    /** Hooks whose attachment means the animation timing can take effect. */
    public static final List<String> ANIM_HOOKS = List.of(ANIM_SCALE, ANIM_COMPOSE);
    /** Hooks whose attachment means the wave frame-rate cap can take effect. */
    public static final List<String> WAVE_RATE_HOOKS = List.of(WAVE_RATE_VIEW, WAVE_RATE_SEEKBAR);

    // ---------------------------------------------------------------- classes and members

    public static final List<String> LEGACY_RENDERER = List.of(
            "com.android.systemui.media.audiovisseekbar.renderer.track.auto.MultiWaveAreaTrackRenderer");
    public static final List<String> COLORFUL_RENDERER = List.of(
            "com.android.systemui.media.colorfulwave.renderer.MultiWaveAreaTrackRenderer");
    public static final List<String> COLORFUL_WAVE_STYLE = List.of(
            "com.android.systemui.media.colorfulwave.renderer.MultiWaveAreaTrackRenderer$WaveStyle");
    /**
     * Where the legacy wave is sampled per frame on One UI 9: the renderer has no draw method; this
     * drawable's draw(Canvas) reads renderer.stepX. Tried after the renderer itself.
     */
    public static final List<String> LEGACY_DRAW_OWNER = List.of(
            "com.android.systemui.media.audiovisseekbar.AudioVisSeekBarProgressDrawable");
    public static final List<String> DRAW_METHODS = List.of("onDraw", "draw");
    public static final String STEP_FIELD = "stepX";
    public static final String WAVE_STYLES_FIELD = "waveStyles";
    public static final String SET_WAVE_STYLES = "setWaveStyles";

    /**
     * Colourful wave (One UI 9), S23U dex classes2. While music plays the wave redraws on every
     * display frame through three paths: the view's Choreographer loop
     * ({@code frameCallback.doFrame} → {@code invalidate()}), the drawable's spring and level changes
     * ({@code invalidateSelf()}), and {@code MultiWaveAreaTrackRenderer.onDraw}, which ends with
     * {@code if (motionActivity > 0) view.invalidate()}. Measured: about one draw per frame at
     * 120 Hz with the panel open, ~215 µs of UI-thread time each. The wave's phase comes from
     * {@code System.nanoTime()}, so drawing it less often keeps its speed.
     *
     * <p>The cap hooks the two draw entry points: the seekbar's progress drawable
     * {@code draw(Canvas)} and {@code WaveView.onDraw(Canvas)}.
     */
    public static final List<String> WAVE_SEEKBAR_DRAWABLE = List.of(
            "com.android.systemui.media.colorfulwave.WaveSeekbarProgressDrawable");
    public static final List<String> WAVE_VIEW = List.of(
            "com.android.systemui.media.colorfulwave.WaveView");
    public static final String INVALIDATE_SELF = "invalidateSelf";
    public static final String WAVE_PLAYING_FIELD = "isWavePlaying";

    /**
     * Animator duration scale for the System UI process: {@code ValueAnimator.setDurationScale(float)}
     * (framework, public static, hidden). WindowManagerGlobal calls it with the system setting at
     * start and on every change; the backing field {@code sDurationScale} is a plain (non-final) static.
     */
    public static final String VALUE_ANIMATOR = "android.animation.ValueAnimator";
    public static final String SET_DURATION_SCALE = "setDurationScale";
    /**
     * Settings.Global key that Compose (androidx MotionDurationScaleImpl / getAnimationScaleFlowFor)
     * reads with getFloat(ContentResolver, String, float) and observes. One UI 9's Quick Settings
     * panel, tiles and the long-press detail scene are Compose, so they never see ValueAnimator's scale.
     */
    public static final String ANIMATOR_DURATION_SETTING = "animator_duration_scale";

    /**
     * Quick panel window blur. {@code getSemBlurInfoBuilder(int radius)} builds the SemBlurInfo for
     * the panel window and calls {@code setRadius(radius)} (0 when blur is blocked).
     */
    public static final List<String> BLUR_INTERACTOR = List.of(
            "com.android.systemui.blur.domain.interactor.SecPanelWindowBlurInteractor");
    public static final String BLUR_BUILDER_METHOD = "getSemBlurInfoBuilder";

    /**
     * Album-art colour extraction for the media card. {@code extractColorsFromDrawable(Drawable)}
     * returns an immutable ExtractedColors (4 final ints) or null.
     */
    public static final List<String> MEDIA_COLOR_EXTRACTOR = List.of(
            "com.android.systemui.media.MediaShaderColorExtractor");
    public static final String EXTRACT_COLORS_METHOD = "extractColorsFromDrawable";

    /**
     * Compose Quick Settings view model (One UI 9, S23U dex classes). {@code openDrawableFromUri(Uri)}
     * opens a QuickStar custom tile image ({@code content://com.samsung.android.qstuner.imageprovider/images/…})
     * with {@code ContentResolver.openInputStream} and {@code BitmapFactory.decodeStream}, then wraps it in a
     * new BitmapDrawable. It runs from {@code QuickTile}'s LaunchedEffect on the main thread every time the
     * tile grid is composed again, e.g. on the first swipe after each rotation (measured ~8% of that stall).
     */
    public static final List<String> QS_SCENE_VIEW_MODEL = List.of(
            "com.android.systemui.samsung.quicksetting.ui.panel.QuickSettingSceneViewModel");
    public static final String OPEN_DRAWABLE_FROM_URI = "openDrawableFromUri";

    /**
     * Shade frame signal. The panel's own dispatchDraw is NOT per-frame on One UI 9 (the shade
     * animates through RenderNode properties; measured 2 draws over 6 pull-downs), but the shade
     * window's traversal is: System UI re-measures and lays out the shade on every animation frame.
     * Framework class (AOSP), filtered to the window whose root view is {@link #SHADE_WINDOW_VIEW}.
     * Android 17 (S23U framework.jar, S918U1UEU8GZIF) declares doTraversal(long); older releases
     * doTraversal(). Both shapes are tried.
     */
    public static final List<String> SHADE_FRAME_HOST = List.of("android.view.ViewRootImpl");
    public static final String SHADE_FRAME_METHOD = "doTraversal";
    public static final String LAYOUT_REQUEST_METHOD = "requestLayout";
    /** Verified: One UI 9 SystemUI 17 (classes3.dex). */
    public static final List<String> SHADE_WINDOW_VIEW = List.of("com.android.systemui.shade.NotificationShadeWindowView");

    // ---------------------------------------------------------------- structural contracts
    // Fallback when none of the class names above exists (a One UI 9 build that moved a class to
    // another package). Members are exactly those the hooks use, as seen in the S23U dex.

    public static final ClassContract CONTRACT_LEGACY_RENDERER = ClassContract
            .builder(LEGACY_WAVE, "MultiWaveAreaTrackRenderer")
            .intField(STEP_FIELD).noField(WAVE_STYLES_FIELD).build();
    public static final ClassContract CONTRACT_WAVE_STYLE = ClassContract
            .builder(COLORFUL_STYLE, "MultiWaveAreaTrackRenderer$WaveStyle")
            .intField(STEP_FIELD).build();
    public static final ClassContract CONTRACT_COLORFUL_RENDERER = ClassContract
            .builder(COLORFUL_UPDATES, "MultiWaveAreaTrackRenderer")
            .collectionField(WAVE_STYLES_FIELD).method(SET_WAVE_STYLES, "java.util.List").build();
    public static final ClassContract CONTRACT_BLUR_INTERACTOR = ClassContract
            .builder(BLUR_RADIUS, "SecPanelWindowBlurInteractor")
            .method(BLUR_BUILDER_METHOD, "int").build();
    public static final ClassContract CONTRACT_COLOR_EXTRACTOR = ClassContract
            .builder(MEDIA_COLOR_CACHE, "MediaShaderColorExtractor")
            .method(EXTRACT_COLORS_METHOD, "android.graphics.drawable.Drawable").build();

    public static final ClassContract CONTRACT_QS_SCENE_VIEW_MODEL = ClassContract
            .builder(TILE_IMAGE_CACHE, "QuickSettingSceneViewModel")
            .method(OPEN_DRAWABLE_FROM_URI, "android.net.Uri").build();

    public static final ClassContract CONTRACT_WAVE_VIEW = ClassContract
            .builder(WAVE_RATE_VIEW, "WaveView")
            .field(WAVE_PLAYING_FIELD).method("onDraw", "android.graphics.Canvas").build();
    public static final ClassContract CONTRACT_WAVE_DRAWABLE = ClassContract
            .builder(WAVE_RATE_SEEKBAR, "WaveSeekbarProgressDrawable")
            .method(INVALIDATE_SELF).method("draw", "android.graphics.Canvas").build();

    /** Every contract the dex scan looks for, in one pass. */
    public static final List<ClassContract> CONTRACTS = List.of(CONTRACT_LEGACY_RENDERER, CONTRACT_WAVE_STYLE,
            CONTRACT_COLORFUL_RENDERER, CONTRACT_BLUR_INTERACTOR, CONTRACT_COLOR_EXTRACTOR,
            CONTRACT_WAVE_VIEW, CONTRACT_WAVE_DRAWABLE, CONTRACT_QS_SCENE_VIEW_MODEL);
    /** Only classes under this descriptor prefix are considered by the scan. */
    public static final String SCAN_DESCRIPTOR_PREFIX = "Lcom/android/systemui/";

    /** A method timed while profiling is on. Matched by name and parameter count. */
    public static final class Probe {
        public final String id;
        public final List<String> classes;
        public final String method;
        public final int params;

        Probe(String id, List<String> classes, String method, int params) {
            this.id = id;
            this.classes = classes;
            this.method = method;
            this.params = params;
        }
    }

    public static final List<Probe> METHOD_PROBES = List.of(
            new Probe(PROBE_NSSL_APPLY,
                    List.of("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"),
                    "applyCurrentState", 0),
            new Probe(PROBE_NSSL_MEASURE,
                    List.of("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"),
                    "onMeasure", 2),
            new Probe(PROBE_WINDOW_MEASURE,
                    List.of("com.android.systemui.shade.NotificationShadeWindowView"), "onMeasure", 2),
            new Probe(PROBE_QP_BLUR, List.of("com.android.systemui.blur.SecQpBlurController"), "doBlur", 2),
            new Probe(PROBE_QS_EXPANSION, List.of("com.android.systemui.qs.QSImpl"), "setQsExpansion", 4),
            // Layer 3, measurement only: tile state refresh (tile background looper) and custom
            // TileService bind/unbind (binder). Verified in the S23U dex (classes3).
            new Probe(PROBE_TILE_REFRESH, List.of("com.android.systemui.qs.tileimpl.QSTileImpl"), "handleRefreshState", 1),
            new Probe(PROBE_TILE_BIND, List.of("com.android.systemui.qs.external.TileLifecycleManager"),
                    "executeSetBindService", 1),
            // Every real redraw of the One UI 9 seekbar wave, whatever invalidated it.
            new Probe(PROBE_WAVE_SEEKBAR_DRAW, WAVE_SEEKBAR_DRAWABLE, "draw", 1));

    // ---------------------------------------------------------------- catalogue

    /** Display order for the Hook Inspector. */
    public static final List<String> ALL;

    static {
        List<String> all = new ArrayList<>(List.of(
                LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES, WAVE_RATE_VIEW, WAVE_RATE_SEEKBAR,
                BLUR_RADIUS, MEDIA_COLOR_CACHE, ANIM_SCALE, ANIM_COMPOSE, TILE_IMAGE_CACHE, PROBE_SHADE_FRAMES, PROBE_LAYOUT_REQUESTS, LEGACY_DRAW, COLORFUL_DRAW));
        for (Probe probe : METHOD_PROBES) all.add(probe.id);
        all.add(CONTEXT_CAPTURE);
        ALL = Collections.unmodifiableList(all);
    }

    public static String moduleOf(String id) {
        return switch (id) {
            case LEGACY_WAVE, COLORFUL_STYLE, COLORFUL_UPDATES -> MOD_MEDIA_WAVE;
            case BLUR_RADIUS -> MOD_BLUR;
            case WAVE_RATE_VIEW, WAVE_RATE_SEEKBAR -> MOD_WAVE_RATE;
            case ANIM_SCALE, ANIM_COMPOSE -> MOD_ANIMATION;
            case TILE_IMAGE_CACHE -> MOD_LANDSCAPE;
            case MEDIA_COLOR_CACHE, TIMING_COLOR_EXTRACT -> MOD_MEDIA_COLORS;
            case CONTEXT_CAPTURE -> MOD_CORE;
            default -> MOD_PROBES;
        };
    }

    public static String moduleLabel(String module) {
        return switch (module) {
            case MOD_MEDIA_WAVE -> "Media wave sampling";
            case MOD_BLUR -> "Panel blur radius";
            case MOD_WAVE_RATE -> "Media wave frame rate";
            case MOD_ANIMATION -> "Animation style";
            case MOD_LANDSCAPE -> "Landscape & video";
            case MOD_MEDIA_COLORS -> "Album-art colour cache";
            case MOD_PROBES -> "Profiling probes";
            case MOD_CORE -> "Core (status reporting)";
            default -> module;
        };
    }

    public static String label(String id) {
        return switch (id) {
            case LEGACY_WAVE -> "Legacy media wave (stepX)";
            case COLORFUL_STYLE -> "Colourful media wave (stepX)";
            case COLORFUL_UPDATES -> "Colourful style updates";
            case BLUR_RADIUS -> "Panel window blur radius";
            case WAVE_RATE_VIEW -> "Colourful wave frame-rate cap (WaveView)";
            case WAVE_RATE_SEEKBAR -> "Colourful wave frame-rate cap (seekbar)";
            case PROBE_WAVE_SEEKBAR_DRAW -> "Wave seekbar draw (every redraw)";
            case ANIM_SCALE -> "View animations (ValueAnimator duration scale)";
            case ANIM_COMPOSE -> "Compose Quick Settings animations (animator_duration_scale read)";
            case PROBE_TILE_REFRESH -> "Tile state refresh (handleRefreshState)";
            case PROBE_TILE_BIND -> "Custom tile service bind/unbind";
            case MEDIA_COLOR_CACHE -> "Album-art colour extraction cache";
            case TILE_IMAGE_CACHE -> "QuickStar custom tile image cache";
            case TIMING_COLOR_EXTRACT -> "Album-art colour extraction";
            case LEGACY_DRAW -> "Legacy wave draw";
            case COLORFUL_DRAW -> "Colourful wave draw";
            case PROBE_SHADE_FRAMES -> "Shade window traversal + frame pacing";
            case PROBE_LAYOUT_REQUESTS -> "Shade layout requests (who asks)";
            case PROBE_NSSL_APPLY -> "Notification stack applyCurrentState";
            case PROBE_NSSL_MEASURE -> "Notification stack onMeasure";
            case PROBE_WINDOW_MEASURE -> "Shade window onMeasure";
            case PROBE_QP_BLUR -> "Quick panel blur animation (doBlur)";
            case PROBE_QS_EXPANSION -> "QS expansion (setQsExpansion)";
            case CONTEXT_CAPTURE -> "System UI context capture";
            default -> id;
        };
    }

    /** Where the hook lives, for the Inspector ("Class.method"). */
    public static String target(String id) {
        for (Probe probe : METHOD_PROBES) {
            if (probe.id.equals(id)) return simple(probe.classes.get(0)) + "." + probe.method;
        }
        return switch (id) {
            case LEGACY_WAVE -> simple(LEGACY_RENDERER.get(0)) + ".<init>";
            case COLORFUL_STYLE -> simple(COLORFUL_WAVE_STYLE.get(0)) + ".<init>";
            case COLORFUL_UPDATES -> simple(COLORFUL_RENDERER.get(0)) + "." + SET_WAVE_STYLES;
            case BLUR_RADIUS -> simple(BLUR_INTERACTOR.get(0)) + "." + BLUR_BUILDER_METHOD;
            case WAVE_RATE_VIEW -> simple(WAVE_VIEW.get(0)) + ".onDraw";
            case WAVE_RATE_SEEKBAR -> simple(WAVE_SEEKBAR_DRAWABLE.get(0)) + ".draw";
            case ANIM_SCALE -> "ValueAnimator." + SET_DURATION_SCALE;
            case ANIM_COMPOSE -> "Settings.Global.getFloat(\"" + ANIMATOR_DURATION_SETTING + "\")";
            case MEDIA_COLOR_CACHE -> simple(MEDIA_COLOR_EXTRACTOR.get(0)) + "." + EXTRACT_COLORS_METHOD;
            case TILE_IMAGE_CACHE -> simple(QS_SCENE_VIEW_MODEL.get(0)) + "." + OPEN_DRAWABLE_FROM_URI;
            case LEGACY_DRAW -> simple(LEGACY_DRAW_OWNER.get(0)) + ".draw";
            case COLORFUL_DRAW -> simple(COLORFUL_RENDERER.get(0)) + ".onDraw";
            case PROBE_SHADE_FRAMES -> simple(SHADE_FRAME_HOST.get(0)) + "." + SHADE_FRAME_METHOD + " (shade window) + Choreographer";
            case PROBE_LAYOUT_REQUESTS -> simple(SHADE_FRAME_HOST.get(0)) + "." + LAYOUT_REQUEST_METHOD + " (shade window)";
            case CONTEXT_CAPTURE -> "Instrumentation.callApplicationOnCreate";
            default -> "";
        };
    }

    static String simple(String className) {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? className : className.substring(dot + 1);
    }
}
