/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

/** Window-blur radius scaling. Pure; unit-tested. */
public final class BlurPolicy {
    private BlurPolicy() {}

    /**
     * @param radius  radius Samsung passes to SemBlurInfo.Builder (pixels)
     * @param percent 0..100 of the stock radius
     * @param active  whether the blur module is in effect
     * @return the radius to use. Unchanged when inactive or for non-positive radii (blocked blur).
     */
    public static int scale(int radius, int percent, boolean active) {
        if (!active || radius <= 0) return radius;
        int p = Math.max(0, Math.min(100, percent));
        return Math.round(radius * (p / 100f));
    }
}
