/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.os.Bundle;
import com.samsung.music.qs.lagfix.core.AnimationPolicy;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Shorter animations inside System UI only. WindowManagerGlobal calls the hidden static
 * {@code ValueAnimator.setDurationScale(float)} with the system "Animator duration scale" at start
 * and whenever it changes; the hook multiplies that value by the configured percentage. To apply a
 * new setting live, the module calls the same method again with the last system value (through the
 * hook), which also notifies Samsung's and androidx's duration-scale listeners. No field is written.
 * 0 (animations off) is passed through unchanged.
 */
final class AnimationModule extends HookModule implements HookRuntime.ReportSource {
    private volatile float systemScale = Float.NaN;
    private volatile float lastOut = Float.NaN;
    private Method setter;

    AnimationModule(XposedInterface module, HookRuntime runtime) {
        super(module, runtime, HookTargets.MOD_ANIMATION);
    }

    @Override
    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi"})
    void install(ClassLoader loader) {
        runtime.addReportSource(id, this);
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
                        ModuleConfig config = runtime.config();
                        float out = AnimationPolicy.scale(raw, config.animScale, config.animScaleActive());
                        lastOut = out;
                        if (Float.compare(out, raw) != 0) {
                            args = new Object[] {out};
                            state.applied.incrementAndGet();
                        }
                        if (runtime.verbose(id)) debug("duration scale " + raw + " → " + out);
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
            return;
        }
        if (runtime.config().animScaleActive()) runtime.mainHandler().post(this::reapply);
    }

    /** Main looper. Re-sends the last system value through the hook so the new percentage applies. */
    private void reapply() {
        Method method = setter;
        float raw = systemScale;
        if (method == null || Float.isNaN(raw)) return;
        try {
            method.invoke(null, raw);
        } catch (Throwable error) {
            runtime.log(LogBuffer.WARN, "Animation speed: could not re-apply the duration scale", error);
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
        if (previous.animScaleActive() != next.animScaleActive() || previous.animScale != next.animScale) {
            reapply();
            runtime.log(LogBuffer.INFO, "Animation speed: "
                    + (next.animScaleActive() ? next.animScale + "% of the system duration" : "stock")
                    + " (system scale " + systemScale + ", now " + currentScale() + ")", null);
        }
    }

    @Override
    public Bundle extras() {
        Bundle bundle = new Bundle();
        float system = systemScale;
        bundle.putDouble("system_scale", Float.isNaN(system) ? -1 : system);
        float effective = currentScale();
        bundle.putDouble("effective_scale", Float.isNaN(effective) ? -1 : effective);
        return bundle;
    }

    @Override
    public void reset() {
        // state, not counters
    }
}
