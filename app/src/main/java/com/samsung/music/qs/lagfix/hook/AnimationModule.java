/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;
import com.samsung.music.qs.lagfix.core.AnimationPolicy;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * System UI animation timing ({@link AnimationPolicy}): native 1.0x, snappy, fast, or the 1.1.0
 * relative percentage. Nothing outside System UI changes; the global setting is never written.
 *
 * <p>System UI has two animation clocks, and both are covered:
 * <ul>
 *   <li><b>Views</b> ({@code ValueAnimator}, AnimatorSet, Lottie views): WindowManagerGlobal calls the
 *       hidden static {@code ValueAnimator.setDurationScale(float)} with the global setting at start
 *       and on every change; the hook replaces the argument. Live changes re-invoke the setter with the
 *       last system value (through the hook), which also notifies duration-scale listeners.</li>
 *   <li><b>Compose</b> (One UI 9's Quick Settings panel, tiles, the long-press detail scene): androidx
 *       reads {@code Settings.Global.getFloat(resolver, "animator_duration_scale", 1f)} and observes the
 *       setting's URI; it never looks at ValueAnimator. The hook replaces the value returned for that
 *       one key. Live changes call {@code notifyChange} on the setting's URI so Compose re-reads it.</li>
 * </ul>
 * The Compose hook returns a value other than {@code chain.proceed()}'s result on purpose (like the
 * colour cache); it still calls proceed first, so the real setting is always read.
 */
final class AnimationModule extends HookModule implements HookRuntime.ReportSource {
    private volatile float systemScale = Float.NaN;
    private volatile float composeSystem = Float.NaN;
    private volatile float composeOut = Float.NaN;
    private Method setter;

    AnimationModule(XposedInterface module, HookRuntime runtime) {
        super(module, runtime, HookTargets.MOD_ANIMATION);
    }

    @Override
    void install(ClassLoader loader) {
        runtime.addReportSource(id, this);
        installViewClock();
        installComposeClock();
        if (runtime.config().animScaleActive()) runtime.mainHandler().post(this::reapply);
    }

    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi"})
    private void installViewClock() {
        String hookId = HookTargets.ANIM_SCALE;
        try {
            Method method = ValueAnimator.class.getDeclaredMethod(HookTargets.SET_DURATION_SCALE, float.class);
            if (!Modifier.isStatic(method.getModifiers())) {
                runtime.missing(hookId, "setDurationScale(float) is not static on this build");
                return;
            }
            method.setAccessible(true);
            setter = method;
        } catch (Throwable error) {
            runtime.missing(hookId, "ValueAnimator.setDurationScale(float) not found");
            return;
        }
        // Before hooking: the value WindowManagerGlobal set (or the 1.0 default if it hasn't yet).
        systemScale = currentScale();
        HookRuntime.HookState state = runtime.state(hookId);
        try {
            module.hook(setter).setId(hookId).intercept(chain -> {
                Object[] args = null;
                try {
                    if (chain.getArg(0) instanceof Float raw) {
                        state.hits.incrementAndGet();
                        systemScale = raw;
                        float out = AnimationPolicy.scale(raw, runtime.config());
                        if (Float.compare(out, raw) != 0) {
                            args = new Object[] {out};
                            state.applied.incrementAndGet();
                        }
                        if (runtime.verbose(id)) debug("view duration scale " + raw + " → " + out);
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                    args = null;
                }
                return args == null ? chain.proceed() : chain.proceed(args);
            });
            runtime.attached(hookId, "ValueAnimator.setDurationScale(float)");
        } catch (Throwable error) {
            runtime.failed(hookId, error);
            setter = null;
        }
    }

    private void installComposeClock() {
        String hookId = HookTargets.ANIM_COMPOSE;
        Method getFloat;
        try {
            getFloat = Settings.Global.class.getDeclaredMethod("getFloat",
                    ContentResolver.class, String.class, float.class);
        } catch (Throwable error) {
            runtime.missing(hookId, "Settings.Global.getFloat(ContentResolver, String, float) not found");
            return;
        }
        HookRuntime.HookState state = runtime.state(hookId);
        try {
            module.hook(getFloat).setId(hookId).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    if (result instanceof Float raw
                            && HookTargets.ANIMATOR_DURATION_SETTING.equals(chain.getArg(1))) {
                        state.hits.incrementAndGet();
                        composeSystem = raw;
                        float out = AnimationPolicy.scale(raw, runtime.config());
                        composeOut = out;
                        if (Float.compare(out, raw) != 0) {
                            state.applied.incrementAndGet();
                            if (runtime.verbose(id)) debug("compose duration scale " + raw + " → " + out);
                            return out;
                        }
                    }
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                }
                return result;
            });
            runtime.attached(hookId, "Settings.Global.getFloat(\"" + HookTargets.ANIMATOR_DURATION_SETTING + "\")");
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    /** Main looper. Pushes the current mode to both clocks. */
    private void reapply() {
        Method method = setter;
        float raw = systemScale;
        if (method != null && !Float.isNaN(raw)) {
            try {
                method.invoke(null, raw);
            } catch (Throwable error) {
                runtime.log(LogBuffer.WARN, "Animation speed: could not re-apply the view duration scale", error);
            }
        }
        Context context = runtime.context();
        if (context == null) return;
        try {
            // Compose observes this URI and re-reads the value through the hook. Nothing is written.
            context.getContentResolver().notifyChange(
                    Settings.Global.getUriFor(HookTargets.ANIMATOR_DURATION_SETTING), null);
        } catch (Throwable error) {
            runtime.log(LogBuffer.WARN, "Animation speed: Compose panels pick up the change after a System UI restart", error);
        }
    }

    /** {@code ValueAnimator.getDurationScale()}: public from API 33, hidden (but present) before. */
    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi"})
    private static float currentScale() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) return ValueAnimator.getDurationScale();
            Method getter = ValueAnimator.class.getDeclaredMethod("getDurationScale");
            getter.setAccessible(true);
            Object value = getter.invoke(null);
            return value instanceof Float f ? f : Float.NaN;
        } catch (Throwable unavailable) {
            return Float.NaN;
        }
    }

    @Override
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {
        if (previous.animScaleActive() != next.animScaleActive() || previous.animScale != next.animScale
                || !previous.animMode.equals(next.animMode) || previous.animDuration != next.animDuration) {
            reapply();
            runtime.log(LogBuffer.INFO, "Animation timing: " + AnimationPolicy.describe(next)
                    + " (system scale " + systemScale + ", views now " + currentScale() + ")", null);
        }
    }

    @Override
    public Bundle extras() {
        Bundle bundle = new Bundle();
        float system = systemScale;
        bundle.putDouble("system_scale", Float.isNaN(system) ? -1 : system);
        float effective = currentScale();
        bundle.putDouble("effective_scale", Float.isNaN(effective) ? -1 : effective);
        float cs = composeSystem, co = composeOut;
        bundle.putDouble("compose_system_scale", Float.isNaN(cs) ? -1 : cs);
        bundle.putDouble("compose_scale", Float.isNaN(co) ? -1 : co);
        return bundle;
    }

    @Override
    public void reset() {
        // state, not counters
    }
}
