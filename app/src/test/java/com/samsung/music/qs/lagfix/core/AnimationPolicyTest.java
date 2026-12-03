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
    @Test
    public void scalesTheSystemValue() {
        assertEquals(0.75f, AnimationPolicy.scale(1f, 75, true), 1e-6);
        assertEquals(0.25f, AnimationPolicy.scale(0.5f, 50, true), 1e-6);
        assertEquals(1.5f, AnimationPolicy.scale(1.5f, 100, true), 1e-6);
    }

    @Test
    public void inactiveOrOffIsUntouched() {
        assertEquals(1f, AnimationPolicy.scale(1f, 50, false), 0);
        assertEquals(0f, AnimationPolicy.scale(0f, 50, true), 0); // animations off stay off
        assertEquals(-1f, AnimationPolicy.scale(-1f, 50, true), 0);
        assertEquals(Float.NaN, AnimationPolicy.scale(Float.NaN, 50, true), 0);
    }

    @Test
    public void percentIsClamped() {
        assertEquals(0.5f, AnimationPolicy.scale(1f, 10, true), 1e-6);
        assertEquals(1f, AnimationPolicy.scale(1f, 400, true), 1e-6);
    }
}
