/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.List;

/**
 * One-tap presets for Basic mode. Applying a preset rewrites the module keys; diagnostics keys
 * (verbose, profiling, nonces) are left alone. {@link #match} maps a config back to its preset,
 * or {@link #CUSTOM}.
 */
public final class Presets {
    private Presets() {}

    public static final String STOCK = "stock";
    public static final String ZERO_LOSS = "zero_loss";
    public static final String BALANCED = "balanced";
    /** Shown as "Ultra performance"; the id stays "smooth" so adb scripts from 1.0.x keep working. */
    public static final String SMOOTH = "smooth";
    public static final String BATTERY = "battery";
    public static final String CUSTOM = "custom";

    public static final class Preset {
        public final String id;
        public final String title;
        public final String summary;
        /** Plain-language bullets: what changes, then trade-offs. */
        public final List<String> changes;
        public final List<String> tradeoffs;

        Preset(String id, String title, String summary, List<String> changes, List<String> tradeoffs) {
            this.id = id;
            this.title = title;
            this.summary = summary;
            this.changes = changes;
            this.tradeoffs = tradeoffs;
        }
    }

    public static final List<Preset> ALL = List.of(
            new Preset(ZERO_LOSS, "Zero visual loss", "Only work nobody can see is removed.",
                    List.of("Media: the playback wave is drawn with fewer points (step 10 / 8 instead of 2)",
                            "Media: album-art colours are reused for the same cover instead of recalculated",
                            "Blur, animations and the wave's frame rate stay exactly as Samsung made them"),
                    List.of("None visible: the wave outline is a little less detailed if you look very closely")),
            new Preset(BALANCED, "Balanced", "Recommended. Zero visual loss, plus the wave animates at up to 60 fps.",
                    List.of("Everything in Zero visual loss",
                            "Media: the playback wave redraws at most 60 times a second instead of every display frame (120 on a 120 Hz screen)",
                            "Blur, animations and tiles stay stock"),
                    List.of("On a 120 Hz screen the wave's motion is 60 fps; the panel itself still runs at full rate")),
            new Preset(SMOOTH, "Ultra performance", "Least work per frame while keeping the panel usable.",
                    List.of("Everything in Balanced, with a coarser legacy wave (step 16)",
                            "Blur: background blur radius halved",
                            "Animation: System UI animations run in 75% of the time"),
                    List.of("Wallpaper behind the panel looks less blurred",
                            "Panel animations are visibly quicker",
                            "Shorter animations reduce time spent animating, not the cost of each frame")),
            new Preset(BATTERY, "Battery + smooth", "Lowest rendering work.",
                    List.of("Everything in Balanced, with the coarsest legacy wave (step 20)",
                            "Media: the wave redraws at most 30 times a second",
                            "Blur: cut to a quarter of Samsung's radius",
                            "Animation: System UI animations run in 85% of the time"),
                    List.of("The wave moves less fluidly; busy wallpapers show through the panel more")),
            new Preset(STOCK, "Stock / Off", "Turns every optimisation off and restores Samsung's values live.",
                    List.of("Wave, blur, colour handling and animation speed return to stock immediately",
                            "Hooks stay loaded, so you can switch back without restarting System UI"),
                    List.of("Stock performance")));

    public static Preset byId(String id) {
        for (Preset p : ALL) if (p.id.equals(id)) return p;
        return null;
    }

    /** Applies preset {@code id} on top of {@code base}, keeping diagnostics settings. */
    public static ModuleConfig apply(String id, ModuleConfig base) {
        ModuleConfig.Builder b = base.toBuilder();
        switch (id) {
            case STOCK -> b.enabled(false);
            case ZERO_LOSS -> b.enabled(true).mediaWave(true).legacyStep(10).colorfulStep(8)
                    .blur(false).blurScale(100).mediaColors(true).waveFps(0).animScale(100);
            case BALANCED -> b.enabled(true).mediaWave(true).legacyStep(10).colorfulStep(8)
                    .blur(false).blurScale(100).mediaColors(true).waveFps(60).animScale(100);
            case SMOOTH -> b.enabled(true).mediaWave(true).legacyStep(16).colorfulStep(8)
                    .blur(true).blurScale(50).mediaColors(true).waveFps(60).animScale(75);
            case BATTERY -> b.enabled(true).mediaWave(true).legacyStep(20).colorfulStep(8)
                    .blur(true).blurScale(25).mediaColors(true).waveFps(30).animScale(85);
            default -> throw new IllegalArgumentException("unknown preset " + id);
        }
        return b.build();
    }

    /** Preset whose module settings equal {@code config}'s, or {@link #CUSTOM}. */
    public static String match(ModuleConfig config) {
        if (!config.enabled) return STOCK;
        for (Preset p : ALL) {
            if (p.id.equals(STOCK)) continue;
            if (sameModules(apply(p.id, config), config)) return p.id;
        }
        return CUSTOM;
    }

    static boolean sameModules(ModuleConfig a, ModuleConfig b) {
        return a.enabled == b.enabled && a.mediaWave == b.mediaWave && a.legacyStep == b.legacyStep
                && a.colorfulStep == b.colorfulStep && a.blur == b.blur && a.blurScale == b.blurScale
                && a.mediaColors == b.mediaColors && a.waveFps == b.waveFps && a.animScale == b.animScale;
    }

    public static String title(String id) {
        if (CUSTOM.equals(id)) return "Custom";
        Preset p = byId(id);
        return p == null ? id : p.title;
    }
}
