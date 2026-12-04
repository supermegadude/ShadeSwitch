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
 * <p>The input is the phone-wide setting (Developer options → Animator duration scale, 1.0 by
 * default; many people run 0.5). Modes:
 * <ul>
 *   <li>{@code system}: unchanged.</li>
 *   <li>{@code fixed}: {@code anim_duration}% of Samsung's designed length. 100 = native 1.0x, whatever
 *       the phone-wide value is (so a 0.5 phone gets full-length System UI animations back). Below 100
 *       (75 = snappy, 25–50 = fast) is a speed-up: it never runs slower than the phone-wide value, so on
 *       a 0.5 phone Snappy stays at 0.5. Before 1.3.1 Snappy forced 0.75 there, which made the panel
 *       switch ~50 ms longer than stock.</li>
 *   <li>{@code relative}: the 1.1.0 behaviour, {@code anim_scale}% of the phone-wide value.</li>
 * </ul>
 * 0 (animations off, also set by the accessibility "Remove animations" switch) and invalid values
 * are always passed through, so the module never turns animations back on.
 */
public final class AnimationPolicy {
    private AnimationPolicy() {}

    public static float scale(float systemScale, ModuleConfig config) {
        if (config == null || !config.animScaleActive()) return systemScale;
        if (!(systemScale > 0f) || Float.isInfinite(systemScale)) return systemScale;
        return switch (config.animMode) {
            case ModuleConfig.ANIM_FIXED -> {
                int percent = clamp(config.animDuration, ModuleConfig.MIN_ANIM_DURATION, ModuleConfig.MAX_ANIM_DURATION);
                float fixed = percent / 100f;
                yield percent >= ModuleConfig.NATIVE_ANIM_DURATION ? fixed : Math.min(fixed, systemScale);
            }
            case ModuleConfig.ANIM_RELATIVE -> systemScale * (clamp(config.animScale,
                    ModuleConfig.MIN_ANIM_SCALE, ModuleConfig.MAX_ANIM_SCALE) / 100f);
            default -> systemScale;
        };
    }

    /** Named style for the app: native, snappy, fast, system or custom. */
    public enum Style { SYSTEM, NATIVE, SNAPPY, FAST, CUSTOM }

    public static Style style(ModuleConfig config) {
        if (!config.animScaleActive()) return Style.SYSTEM;
        if (!ModuleConfig.ANIM_FIXED.equals(config.animMode)) return Style.CUSTOM;
        int d = config.animDuration;
        if (d == ModuleConfig.NATIVE_ANIM_DURATION) return Style.NATIVE;
        if (d == ModuleConfig.SNAPPY_ANIM_DURATION) return Style.SNAPPY;
        if (d <= 50) return Style.FAST;
        return Style.CUSTOM;
    }

    /** Plain description for logs and the app: "system setting", "1.0x of Samsung's design", "75% of the system setting". */
    public static String describe(ModuleConfig config) {
        if (!config.animScaleActive()) return "system setting";
        if (ModuleConfig.ANIM_FIXED.equals(config.animMode)) {
            return multiplier(config.animDuration) + " of Samsung's design"
                    + (config.animDuration < ModuleConfig.NATIVE_ANIM_DURATION ? " or the system setting if quicker" : "");
        }
        return config.animScale + "% of the system setting";
    }

    /** "1.0x", "0.75x", "0.35x". */
    public static String multiplier(int percent) {
        if (percent % 10 == 0) return String.format(java.util.Locale.ROOT, "%.1fx", percent / 100f);
        return String.format(java.util.Locale.ROOT, "%.2fx", percent / 100f);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
