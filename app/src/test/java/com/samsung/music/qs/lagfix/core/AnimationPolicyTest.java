/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AnimationPolicyTest {
    private static ModuleConfig fixed(int percent) {
        return new ModuleConfig.Builder().enabled(true).animFixed(percent).build();
    }

    private static ModuleConfig relative(int percent) {
        return new ModuleConfig.Builder().enabled(true).animMode(ModuleConfig.ANIM_RELATIVE).animScale(percent).build();
    }

    @Test
    public void fixedModeIgnoresThePhoneWideScale() {
        // A phone at 0.5x gets Samsung's full-length System UI animations back with Native.
        assertEquals(1f, AnimationPolicy.scale(0.5f, fixed(100)), 1e-6);
        assertEquals(1f, AnimationPolicy.scale(1f, fixed(100)), 1e-6);
        assertEquals(1f, AnimationPolicy.scale(2f, fixed(100)), 1e-6);
        assertEquals(0.35f, AnimationPolicy.scale(1f, fixed(35)), 1e-6);
        assertEquals(0.75f, AnimationPolicy.scale(1f, fixed(75)), 1e-6);
        assertEquals(0.75f, AnimationPolicy.scale(1.5f, fixed(75)), 1e-6);
    }

    @Test
    public void speedUpStylesNeverSlowAQuickerPhoneDown() {
        // 1.3.1: Snappy on a 0.5x phone stayed at 0.75, making the panel switch slower than stock.
        assertEquals(0.5f, AnimationPolicy.scale(0.5f, fixed(75)), 1e-6);
        assertEquals(0.35f, AnimationPolicy.scale(0.5f, fixed(35)), 1e-6);
        assertEquals(0.25f, AnimationPolicy.scale(0.25f, fixed(50)), 1e-6);
        assertEquals(0.5f, AnimationPolicy.scale(0.5f, fixed(95)), 1e-6);
        // Native still restores the full length.
        assertEquals(1f, AnimationPolicy.scale(0.5f, fixed(100)), 1e-6);
    }

    @Test
    public void relativeModeKeeps110Behaviour() {
        assertEquals(0.75f, AnimationPolicy.scale(1f, relative(75)), 1e-6);
        assertEquals(0.25f, AnimationPolicy.scale(0.5f, relative(50)), 1e-6);
        assertEquals(1.5f, AnimationPolicy.scale(1.5f, relative(100)), 1e-6);
    }

    @Test
    public void systemModeAndOffPassThrough() {
        ModuleConfig system = new ModuleConfig.Builder().enabled(true).animSystem().build();
        assertEquals(0.5f, AnimationPolicy.scale(0.5f, system), 0);
        ModuleConfig disabled = fixed(100).toBuilder().enabled(false).build();
        assertEquals(0.5f, AnimationPolicy.scale(0.5f, disabled), 0);
        assertEquals(0.5f, AnimationPolicy.scale(0.5f, null), 0);
    }

    @Test
    public void animationsOffAndInvalidValuesAreNeverChanged() {
        for (ModuleConfig config : new ModuleConfig[] {fixed(100), fixed(35), relative(50)}) {
            assertEquals(0f, AnimationPolicy.scale(0f, config), 0); // "Remove animations" stays off
            assertEquals(-1f, AnimationPolicy.scale(-1f, config), 0);
            assertEquals(Float.NaN, AnimationPolicy.scale(Float.NaN, config), 0);
            assertEquals(Float.POSITIVE_INFINITY, AnimationPolicy.scale(Float.POSITIVE_INFINITY, config), 0);
        }
    }

    @Test
    public void outOfRangeValuesAreClamped() {
        ModuleConfig tooShort = new ModuleConfig.Builder().enabled(true).animMode(ModuleConfig.ANIM_FIXED).animDuration(5).build();
        assertEquals(ModuleConfig.MIN_ANIM_DURATION / 100f, AnimationPolicy.scale(1f, tooShort), 1e-6);
        assertEquals(ModuleConfig.MIN_ANIM_SCALE / 100f, AnimationPolicy.scale(1f, relative(10)), 1e-6);
        assertEquals(1f, AnimationPolicy.scale(1f, relative(400)), 1e-6);
    }

    @Test
    public void stylesAndLabels() {
        assertEquals(AnimationPolicy.Style.NATIVE, AnimationPolicy.style(fixed(100)));
        assertEquals(AnimationPolicy.Style.SNAPPY, AnimationPolicy.style(fixed(75)));
        assertEquals(AnimationPolicy.Style.FAST, AnimationPolicy.style(fixed(35)));
        assertEquals(AnimationPolicy.Style.FAST, AnimationPolicy.style(fixed(25)));
        assertEquals(AnimationPolicy.Style.CUSTOM, AnimationPolicy.style(fixed(60)));
        assertEquals(AnimationPolicy.Style.CUSTOM, AnimationPolicy.style(relative(80)));
        assertEquals(AnimationPolicy.Style.SYSTEM, AnimationPolicy.style(relative(100)));
        assertEquals(AnimationPolicy.Style.SYSTEM, AnimationPolicy.style(ModuleConfig.DEFAULTS.toBuilder().animSystem().build()));
        assertEquals("1.0x", AnimationPolicy.multiplier(100));
        assertEquals("0.75x", AnimationPolicy.multiplier(75));
        assertEquals("0.35x", AnimationPolicy.multiplier(35));
        assertEquals("1.0x of Samsung's design", AnimationPolicy.describe(fixed(100)));
        assertEquals("80% of the system setting", AnimationPolicy.describe(relative(80)));
        assertEquals("system setting", AnimationPolicy.describe(relative(100)));
    }
}
