/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

/**
 * Redraw cap for the media wave's per-frame loop. Pure; unit-tested.
 *
 * <p>The loop runs once per display frame. A frame redraws when at least one cap interval has passed
 * since the last redraw, with half a vsync of slack so frame-time jitter doesn't drop a frame that is
 * due: at 120 Hz a 60 fps cap redraws every second frame, 40 every third, 30 every fourth; at 60 Hz a
 * 60 fps cap redraws every frame. A late (janky) frame always redraws.
 */
public final class WaveRatePolicy {
    private WaveRatePolicy() {}

    /** Slack used when the display's frame interval is unknown (≈ half a 120 Hz vsync). */
    static final long DEFAULT_SLACK_NANOS = 4_000_000L;

    /**
     * @param frameTimeNanos  Choreographer frame time of the current frame
     * @param lastRedrawNanos frame time of the last redraw, or ≤ 0 if none yet
     * @param fpsCap          redraws per second at most; ≤ 0 = no cap (stock)
     * @param vsyncNanos      display frame interval, or ≤ 0 if unknown
     */
    public static boolean shouldRedraw(long frameTimeNanos, long lastRedrawNanos, int fpsCap, long vsyncNanos) {
        if (fpsCap <= 0 || lastRedrawNanos <= 0) return true;
        long elapsed = frameTimeNanos - lastRedrawNanos;
        if (elapsed < 0) return true; // clock confusion: never get stuck
        long interval = 1_000_000_000L / fpsCap;
        long slack = vsyncNanos > 0 ? vsyncNanos / 2 : DEFAULT_SLACK_NANOS;
        return elapsed >= interval - slack;
    }
}
