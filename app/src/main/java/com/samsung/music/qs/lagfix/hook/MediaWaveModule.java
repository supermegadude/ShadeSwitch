/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.InstanceTracker;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.StepPolicy;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Media player progress wave: raises the renderers' {@code stepX} so each frame samples fewer
 * points. Constructors are matched by shape (all declared constructors) rather than an exact
 * signature; One UI builds have added and reordered constructor parameters before, but the
 * post-construction field write is the same. Original values are tracked by identity so the
 * module can be switched off live.
 */
final class MediaWaveModule extends HookModule {
    private static final int TRACKER_CAPACITY = 256;
    private static final int MAX_INSTANCE_LOGS = 20;

    private final ConcurrentHashMap<String, Integer> newInstanceLogs = new ConcurrentHashMap<>();
    private InstanceTracker legacyTracker;
    private InstanceTracker styleTracker;
    /** Per-frame draw methods, timed by {@link ProbeModule} while profiling. */
    Method legacyDraw;
    Method colorfulDraw;

    MediaWaveModule(XposedInterface module, HookRuntime runtime) {
        super(module, runtime, HookTargets.MOD_MEDIA_WAVE);
    }

    @Override
    void install(ClassLoader loader) {
        resolveClass(loader, HookTargets.LEGACY_WAVE, HookTargets.LEGACY_RENDERER, HookTargets.CONTRACT_LEGACY_RENDERER,
                renderer -> guarded(HookTargets.LEGACY_WAVE, () -> installLegacy(loader, renderer)),
                () -> runtime.missing(HookTargets.LEGACY_DRAW, "renderer class not found"));
        // The renderer hook re-applies the style's stepX, so it is resolved after the style.
        resolveClass(loader, HookTargets.COLORFUL_STYLE, HookTargets.COLORFUL_WAVE_STYLE, HookTargets.CONTRACT_WAVE_STYLE,
                style -> {
                    Class<?>[] hooked = new Class<?>[1];
                    guarded(HookTargets.COLORFUL_STYLE, () -> hooked[0] = installColorfulStyle(style));
                    resolveClass(loader, HookTargets.COLORFUL_UPDATES, HookTargets.COLORFUL_RENDERER,
                            HookTargets.CONTRACT_COLORFUL_RENDERER,
                            renderer -> guarded(HookTargets.COLORFUL_UPDATES, () -> installColorfulUpdates(renderer, hooked[0])),
                            () -> runtime.missing(HookTargets.COLORFUL_DRAW, "renderer class not found"));
                },
                () -> {
                    runtime.missing(HookTargets.COLORFUL_UPDATES, "WaveStyle class not found");
                    runtime.missing(HookTargets.COLORFUL_DRAW, "WaveStyle class not found");
                });
    }

    private void guarded(String hookId, Runnable step) {
        try {
            step.run();
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    // ---------------------------------------------------------------- legacy renderer

    private void installLegacy(ClassLoader loader, Class<?> renderer) {
        String hookId = HookTargets.LEGACY_WAVE;
        legacyDraw = findDraw(renderer);
        if (legacyDraw == null) {
            // One UI 9: the progress drawable samples the wave, reading renderer.stepX.
            Class<?> drawable = findClass(loader, HookTargets.LEGACY_DRAW_OWNER);
            if (drawable != null) legacyDraw = findDraw(drawable);
        }
        if (legacyDraw == null) runtime.missing(HookTargets.LEGACY_DRAW, "no onDraw/draw(Canvas) found");
        Field step;
        try {
            step = intField(renderer, HookTargets.STEP_FIELD);
        } catch (Throwable error) {
            runtime.missing(hookId, renderer.getSimpleName() + "." + HookTargets.STEP_FIELD + ": " + HookRuntime.describe(error));
            return;
        }
        Constructor<?>[] constructors = renderer.getDeclaredConstructors();
        if (constructors.length == 0) {
            runtime.missing(hookId, "no constructors");
            return;
        }
        legacyTracker = new InstanceTracker(step, TRACKER_CAPACITY);
        hookConstructors(hookId, constructors, legacyTracker, true);
    }

    // ---------------------------------------------------------------- colourful renderer

    private Class<?> installColorfulStyle(Class<?> style) {
        String hookId = HookTargets.COLORFUL_STYLE;
        Field step;
        try {
            step = intField(style, HookTargets.STEP_FIELD);
        } catch (Throwable error) {
            runtime.missing(hookId, style.getSimpleName() + "." + HookTargets.STEP_FIELD + ": " + HookRuntime.describe(error));
            return null;
        }
        Constructor<?>[] constructors = style.getDeclaredConstructors();
        if (constructors.length == 0) {
            runtime.missing(hookId, "no constructors");
            return null;
        }
        styleTracker = new InstanceTracker(step, TRACKER_CAPACITY);
        hookConstructors(hookId, constructors, styleTracker, false);
        return style;
    }

    private void installColorfulUpdates(Class<?> renderer, Class<?> style) {
        String hookId = HookTargets.COLORFUL_UPDATES;
        colorfulDraw = findDraw(renderer);
        if (colorfulDraw == null) runtime.missing(HookTargets.COLORFUL_DRAW, "no onDraw/draw(Canvas) declared");
        if (style == null || styleTracker == null) {
            runtime.missing(hookId, "WaveStyle contract unavailable");
            return;
        }
        Field styles;
        Method setter;
        try {
            styles = renderer.getDeclaredField(HookTargets.WAVE_STYLES_FIELD);
            if (!Collection.class.isAssignableFrom(styles.getType())) {
                throw new NoSuchFieldException(HookTargets.WAVE_STYLES_FIELD + " is " + styles.getType().getName());
            }
            styles.setAccessible(true);
            setter = findSingleArgMethod(renderer, HookTargets.SET_WAVE_STYLES, List.class);
            if (setter == null) throw new NoSuchMethodException(HookTargets.SET_WAVE_STYLES + "(List)");
        } catch (Throwable error) {
            runtime.missing(hookId, HookRuntime.describe(error));
            return;
        }
        HookRuntime.HookState state = runtime.state(hookId);
        try {
            module.hook(setter).setId(hookId).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    state.hits.incrementAndGet();
                    Object value = styles.get(chain.getThisObject());
                    if (value instanceof Collection<?> collection) {
                        ModuleConfig config = runtime.config();
                        boolean active = config.mediaWaveActive();
                        // Copy first: Samsung may mutate the list on another frame.
                        for (Object wave : new ArrayList<>(collection)) {
                            if (style.isInstance(wave)
                                    && (styleTracker.apply(wave, config.colorfulStep, active) & InstanceTracker.WROTE) != 0) {
                                state.applied.incrementAndGet();
                            }
                        }
                        runtime.state(HookTargets.COLORFUL_STYLE).tracked = styleTracker.liveCount();
                    }
                    runtime.markDirty();
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                }
                return result;
            });
            runtime.attached(hookId, renderer.getSimpleName() + "." + setter.getName() + "(List)");
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    // ---------------------------------------------------------------- shared

    private void hookConstructors(String hookId, Constructor<?>[] constructors, InstanceTracker tracker, boolean legacy) {
        HookRuntime.HookState state = runtime.state(hookId);
        int hooked = 0;
        Throwable lastError = null;
        for (int i = 0; i < constructors.length; i++) {
            try {
                module.hook(constructors[i]).setId(hookId + "#" + i).intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        state.hits.incrementAndGet();
                        ModuleConfig config = runtime.config();
                        boolean active = config.mediaWaveActive();
                        int minimum = legacy ? config.legacyStep : config.colorfulStep;
                        int flags = tracker.apply(chain.getThisObject(), minimum, active);
                        if ((flags & InstanceTracker.WROTE) != 0) state.applied.incrementAndGet();
                        if ((flags & InstanceTracker.NEW) != 0) {
                            state.tracked = tracker.liveCount();
                            // One UI 9 builds new WaveStyles many times a second while media animates,
                            // so log only the first few per counter reset.
                            int seen = runtime.verbose(id) ? newInstanceLogs.merge(hookId, 1, Integer::sum) : 0;
                            if (seen > 0 && seen <= MAX_INSTANCE_LOGS) {
                                debug(hookId + ": new instance, stepX " + stepLog(tracker, chain.getThisObject(), minimum, active)
                                        + (seen == MAX_INSTANCE_LOGS ? " (further new-instance lines suppressed)" : ""));
                            }
                        }
                        runtime.markDirty();
                    } catch (Throwable error) {
                        runtime.interceptorError(hookId, error);
                    }
                    return result;
                });
                hooked++;
            } catch (Throwable error) {
                lastError = error;
                runtime.log(LogBuffer.WARN, "Could not hook " + constructors[i], error);
            }
        }
        if (hooked > 0) {
            // Android 17 blocks reflective writes to static finals only; instance finals stay writable.
            // If a future release blocks them too, InstanceTracker stops writing and the error shows here.
            boolean finalField = java.lang.reflect.Modifier.isFinal(tracker.field().getModifiers());
            runtime.attached(hookId, constructors[0].getDeclaringClass().getSimpleName() + ": "
                    + hooked + "/" + constructors.length + " constructors"
                    + (finalField ? " · " + HookTargets.STEP_FIELD + " is an instance final" : ""));
        } else {
            runtime.failed(hookId, lastError == null ? new IllegalStateException("no constructor hooked") : lastError);
        }
    }

    @Override
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {
        if (previous.mediaWaveActive() == next.mediaWaveActive()
                && previous.legacyStep == next.legacyStep && previous.colorfulStep == next.colorfulStep) {
            return;
        }
        boolean active = next.mediaWaveActive();
        try {
            if (legacyTracker != null) {
                int written = legacyTracker.reapplyAll(next.legacyStep, active);
                runtime.state(HookTargets.LEGACY_WAVE).tracked = legacyTracker.liveCount();
                runtime.log(LogBuffer.INFO, "Legacy wave renderers updated: " + written + " written (active=" + active + ")", null);
            }
        } catch (Throwable error) {
            runtime.interceptorError(HookTargets.LEGACY_WAVE, error);
        }
        try {
            if (styleTracker != null) {
                int written = styleTracker.reapplyAll(next.colorfulStep, active);
                runtime.state(HookTargets.COLORFUL_STYLE).tracked = styleTracker.liveCount();
                runtime.log(LogBuffer.INFO, "Colourful wave styles updated: " + written + " written (active=" + active + ")", null);
            }
        } catch (Throwable error) {
            runtime.interceptorError(HookTargets.COLORFUL_STYLE, error);
        }
        newInstanceLogs.clear();
    }

    /** Verbose logs show "2 → 10". */
    private static String stepLog(InstanceTracker tracker, Object target, int minimum, boolean active) {
        Integer original = tracker.originalOf(target);
        if (original == null) return "?";
        return original + " → " + StepPolicy.target(original, minimum, active);
    }
}
