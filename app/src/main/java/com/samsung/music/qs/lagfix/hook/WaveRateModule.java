/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.core.ModuleConfig;
import com.samsung.music.qs.lagfix.core.WaveRatePolicy;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Caps how often One UI 9's colourful media wave is computed. Samsung redraws the wave on every
 * display frame while music plays (its renderer even re-invalidates itself from {@code onDraw}),
 * spending ~215 µs of UI-thread time per frame building the wave paths.
 *
 * <p>The hook sits on the wave's draw entry point. On frames the cap allows it records Samsung's
 * real drawing into a {@link RenderNode} owned by the module and draws that node; on the frames
 * in between it draws the same node again, without running Samsung's path code. The view is still
 * drawn every frame, so nothing can stall or go blank: the in-between frames show the last wave,
 * at most one cap interval old. Because Samsung's own code isn't run on those frames, its
 * self-invalidation doesn't happen either, so the module asks for the next frame itself
 * ({@code postInvalidateOnAnimation}), exactly as Samsung's renderer would have.
 *
 * <p>Never cached: while the wave isn't playing (pause / resume transitions), while the seekbar is
 * touched, on a software canvas, or when the size changes. The wave's phase comes from
 * {@code System.nanoTime()}, so it keeps its speed. Main thread only (draw).
 */
final class WaveRateModule extends HookModule implements HookRuntime.ReportSource {
    /** Per drawable / view (by identity). Main thread only. */
    private static final class Slot {
        final WeakReference<Object> owner;
        RenderNode node;
        long lastRedraw;
        int width;
        int height;

        Slot(Object owner) {
            this.owner = new WeakReference<>(owner);
        }
    }

    private final Slot[] slots = new Slot[8];
    /** isWavePlaying per host class (null = the class has none). Main thread only. */
    private final Map<Class<?>, Field> playingFields = new HashMap<>();
    private final AtomicLong redraws = new AtomicLong();
    private final AtomicLong replays = new AtomicLong();
    private volatile long lastVsync = -1;

    WaveRateModule(XposedInterface module, HookRuntime runtime) {
        super(module, runtime, HookTargets.MOD_WAVE_RATE);
    }

    @Override
    void install(ClassLoader loader) {
        runtime.addReportSource(id, this);
        resolveClass(loader, HookTargets.WAVE_RATE_SEEKBAR, HookTargets.WAVE_SEEKBAR_DRAWABLE,
                HookTargets.CONTRACT_WAVE_DRAWABLE, type -> hookDraw(HookTargets.WAVE_RATE_SEEKBAR, type, true), null);
        resolveClass(loader, HookTargets.WAVE_RATE_VIEW, HookTargets.WAVE_VIEW,
                HookTargets.CONTRACT_WAVE_VIEW, type -> hookDraw(HookTargets.WAVE_RATE_VIEW, type, false), null);
    }

    /** {@code drawable}: hook {@code Drawable.draw(Canvas)} (host = its callback view); else {@code View.onDraw(Canvas)}. */
    private void hookDraw(String hookId, Class<?> type, boolean drawable) {
        Class<?> base = drawable ? Drawable.class : View.class;
        if (!base.isAssignableFrom(type)) {
            runtime.missing(hookId, type.getSimpleName() + " is not a " + base.getSimpleName());
            return;
        }
        Method draw = findDeclared(type, drawable ? "draw" : "onDraw", 1);
        if (draw == null || draw.getParameterTypes()[0] != Canvas.class) {
            runtime.missing(hookId, (drawable ? "draw" : "onDraw") + "(Canvas) not declared");
            return;
        }
        HookRuntime.HookState state = runtime.state(hookId);
        try {
            module.hook(draw).setId(hookId).intercept(chain -> {
                ModuleConfig config;
                Object self;
                View host;
                Canvas canvas;
                Slot slot;
                try {
                    state.hits.incrementAndGet();
                    config = runtime.config();
                    self = chain.getThisObject();
                    host = drawable ? (((Drawable) self).getCallback() instanceof View v ? v : null) : (View) self;
                    canvas = chain.getArg(0) instanceof Canvas c ? c : null;
                    if (!config.waveFpsActive() || host == null || canvas == null || !canvas.isHardwareAccelerated()
                            || host.isPressed() || !playing(host)) {
                        return chain.proceed();
                    }
                    slot = slot(self);
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                    return chain.proceed();
                }
                int width;
                int height;
                if (drawable) {
                    Rect bounds = ((Drawable) self).getBounds();
                    width = Math.max(Math.max(bounds.right, host.getWidth()), 1);
                    height = Math.max(Math.max(bounds.bottom, host.getHeight()), 1);
                } else {
                    width = Math.max(host.getWidth(), 1);
                    height = Math.max(host.getHeight(), 1);
                }
                long now = System.nanoTime();
                long vsync = Frames.intervalNanos();
                lastVsync = vsync;
                boolean replay = slot.node != null && slot.width == width && slot.height == height
                        && !WaveRatePolicy.shouldRedraw(now, slot.lastRedraw, config.waveFps, vsync);
                if (replay) {
                    try {
                        canvas.drawRenderNode(slot.node);
                        host.postInvalidateOnAnimation(); // what Samsung's onDraw would have asked for
                        state.applied.incrementAndGet();
                        replays.incrementAndGet();
                        return null;
                    } catch (Throwable error) {
                        runtime.interceptorError(hookId, error);
                        slot.node = null;
                        return chain.proceed();
                    }
                }
                // Due: record Samsung's real drawing into the module's node, then draw the node.
                RenderNode node = slot.node != null ? slot.node : new RenderNode("ShadeSwitch wave");
                RecordingCanvas recording;
                try {
                    node.setPosition(0, 0, width, height);
                    node.setClipToBounds(false);
                    recording = node.beginRecording(width, height);
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                    slot.node = null;
                    return chain.proceed();
                }
                Object result;
                try {
                    result = chain.proceed(new Object[] {recording});
                } finally {
                    node.endRecording();
                }
                try {
                    canvas.drawRenderNode(node);
                    slot.node = node;
                    slot.width = width;
                    slot.height = height;
                    slot.lastRedraw = now;
                    redraws.incrementAndGet();
                } catch (Throwable error) {
                    runtime.interceptorError(hookId, error);
                    slot.node = null;
                }
                return result;
            });
            runtime.attached(hookId, type.getSimpleName() + "." + draw.getName() + "(Canvas)");
        } catch (Throwable error) {
            runtime.failed(hookId, error);
        }
    }

    // ---------------------------------------------------------------- helpers (main thread)

    private boolean playing(View host) throws IllegalAccessException {
        Field field = playingField(host.getClass());
        return field != null && field.getBoolean(host);
    }

    private Field playingField(Class<?> type) {
        if (playingFields.containsKey(type)) return playingFields.get(type);
        Field field = null;
        for (Class<?> c = type; c != null && c != Object.class && field == null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(HookTargets.WAVE_PLAYING_FIELD);
                if (f.getType() == boolean.class && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    field = f;
                }
            } catch (NoSuchFieldException ignored) {
                // walk up
            }
        }
        playingFields.put(type, field);
        return field;
    }

    private Slot slot(Object owner) {
        int free = -1;
        for (int i = 0; i < slots.length; i++) {
            Slot s = slots[i];
            Object o = s == null ? null : s.owner.get();
            if (o == owner) return s;
            if (o == null && free < 0) free = i;
        }
        Slot created = new Slot(owner);
        slots[free >= 0 ? free : 0] = created;
        return created;
    }

    @Override
    void onConfigChanged(ModuleConfig previous, ModuleConfig next) {
        if (previous.waveFpsActive() != next.waveFpsActive() || previous.waveFps != next.waveFps) {
            runtime.log(LogBuffer.INFO, "Wave frame rate: "
                    + (next.waveFpsActive() ? "computed at most " + next.waveFps + " times a second" : "every display frame (stock)"), null);
        }
    }

    @Override
    public Bundle extras() {
        Bundle bundle = new Bundle();
        bundle.putLong("redraws", redraws.get());
        bundle.putLong("replays", replays.get());
        bundle.putLong("vsync_us", lastVsync > 0 ? lastVsync / 1000 : -1);
        return bundle;
    }

    @Override
    public void reset() {
        redraws.set(0);
        replays.set(0);
    }
}
