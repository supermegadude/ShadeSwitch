/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

/**
 * Animator duration scale inside System UI. Pure; unit-tested.
 *
 * <p>The system setting (Developer options → Animator duration scale, 1.0 by default) is multiplied
 * by the chosen percentage. 0 (animations off) and invalid values are passed through, so the module
 * never turns animations back on or produces a nonsensical scale.
 */
public final class AnimationPolicy {
    private AnimationPolicy() {}

    public static float scale(float systemScale, int percent, boolean active) {
        if (!active || !(systemScale > 0f) || Float.isInfinite(systemScale)) return systemScale;
        int p = Math.max(ModuleConfig.MIN_ANIM_SCALE, Math.min(ModuleConfig.MAX_ANIM_SCALE, percent));
        return systemScale * (p / 100f);
    }
}
