/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WaveRatePolicyTest {
    private static final long HZ120 = 8_333_333L;
    private static final long HZ60 = 16_666_667L;

    /** Redraw pattern over {@code frames} consecutive frames, as the hook applies it. */
    private static String pattern(int fps, long vsync, int frames) {
        StringBuilder sb = new StringBuilder();
        long last = 0;
        for (int i = 0; i < frames; i++) {
            long t = 1_000_000_000L + i * vsync;
            boolean draw = WaveRatePolicy.shouldRedraw(t, last, fps, vsync);
            if (draw) last = t;
            sb.append(draw ? 'D' : '.');
        }
        return sb.toString();
    }

    @Test
    public void stockDrawsEveryFrame() {
        org.junit.Assert.assertEquals("DDDDDDDD", pattern(0, HZ120, 8));
    }

    @Test
    public void capsAt120Hz() {
        org.junit.Assert.assertEquals("D.D.D.D.", pattern(60, HZ120, 8));
        org.junit.Assert.assertEquals("D..D..D..", pattern(40, HZ120, 9));
        org.junit.Assert.assertEquals("D...D...", pattern(30, HZ120, 8));
        org.junit.Assert.assertEquals("D.....D.....", pattern(20, HZ120, 12));
    }

    @Test
    public void sixtyCapIsStockAt60Hz() {
        org.junit.Assert.assertEquals("DDDDDD", pattern(60, HZ60, 6));
        org.junit.Assert.assertEquals("D.D.D.", pattern(30, HZ60, 6));
    }

    @Test
    public void jitterDoesNotDropDueFrames() {
        long t0 = 1_000_000_000L;
        // second frame arrives 0.5 ms early: still within half a vsync of the 60 fps interval
        assertTrue(WaveRatePolicy.shouldRedraw(t0 + 16_166_667L, t0, 60, HZ120));
        assertFalse(WaveRatePolicy.shouldRedraw(t0 + HZ120, t0, 60, HZ120));
    }

    @Test
    public void lateFramesAndOddClocksAlwaysDraw() {
        long t0 = 1_000_000_000L;
        assertTrue(WaveRatePolicy.shouldRedraw(t0 + 50_000_000L, t0, 20, HZ120)); // a long hitch
        assertTrue(WaveRatePolicy.shouldRedraw(t0 - 1, t0, 30, HZ120)); // clock went backwards
        assertTrue(WaveRatePolicy.shouldRedraw(t0, 0, 30, HZ120)); // first frame
        assertTrue(WaveRatePolicy.shouldRedraw(t0 + 34_000_000L, t0, 30, -1)); // unknown vsync
        assertFalse(WaveRatePolicy.shouldRedraw(t0 + 20_000_000L, t0, 30, -1));
    }
}
