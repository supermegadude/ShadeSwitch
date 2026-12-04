/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.List;

/**
 * One-tap presets for Simple mode. Applying a preset rewrites the module keys; diagnostics keys
 * (verbose, profiling, nonces) are left alone. {@link #match} maps a config back to its preset,
 * or {@link #CUSTOM}. Every bullet describes exactly what {@link #apply} sets.
 */
public final class Presets {
    private Presets() {}

    public static final String SILK = "silk";
    public static final String SNAPPY = "snappy";
    /** Shown as "Ultra Speed"; the id stays "smooth" so adb scripts from 1.0.x keep working. */
    public static final String SMOOTH = "smooth";
    public static final String ZERO_LOSS = "zero_loss";
    public static final String BATTERY = "battery";
    public static final String STOCK = "stock";
    public static final String CUSTOM = "custom";
    /** 1.1.0's default. Still accepted by {@link #apply} (adb, old scripts) and maps to {@link #SILK}. */
    public static final String BALANCED = "balanced";
    /** What new installs start with and "reset" goes back to. */
    public static final String DEFAULT = SILK;

    /** A short "what you'll notice" label shown as a chip on the preset card. */
    public static final class Badge {
        public final String label;
        public final String value;

        Badge(String label, String value) {
            this.label = label;
            this.value = value;
        }

        @Override
        public String toString() {
            return label + ": " + value;
        }
    }

    public static final class Preset {
        public final String id;
        public final String icon;
        public final String title;
        public final String summary;
        public final String bestFor;
        public final List<Badge> badges;
        /** Plain-language bullets: what changes, then trade-offs. */
        public final List<String> changes;
        public final List<String> tradeoffs;

        Preset(String id, String icon, String title, String summary, String bestFor, List<Badge> badges,
               List<String> changes, List<String> tradeoffs) {
            this.id = id;
            this.icon = icon;
            this.title = title;
            this.summary = summary;
            this.bestFor = bestFor;
            this.badges = badges;
            this.changes = changes;
            this.tradeoffs = tradeoffs;
        }
    }

    private static Badge b(String label, String value) {
        return new Badge(label, value);
    }

    public static final List<Preset> ALL = List.of(
            new Preset(SILK, "✨", "Flagship Silk", "Samsung's full animations, played out completely, with the hidden lag removed.",
                    "You want Quick Settings to feel smooth and premium, not sped up.",
                    List.of(b("Animations", "Native 1.0x"), b("Looks", "Unchanged"), b("Battery", "Normal")),
                    List.of("Animations: Quick Settings uses Samsung's full-length timing (1.0x), even if Developer options speeds the phone up to 0.5x. The Wi-Fi and Bluetooth pop-ups and tile icon animations play out instead of rushing",
                            "Music player: the moving wave is drawn with fewer points and at most 60 times a second",
                            "Music player: album-art colours are reused for the same cover",
                            "QuickStar custom tile images are decoded once and reused (helps the first pull-down after rotating)",
                            "Background blur stays exactly as Samsung made it"),
                    List.of("If you had set 0.5x, panel animations now take Samsung's full time again (about twice as long)",
                            "Apps keep your phone-wide animation speed; only System UI changes")),
            new Preset(SNAPPY, "⚡", "Snappy & Smooth", "A bit quicker than stock, and every animation still plays.",
                    "You like a faster feel but don't want animations cut short.",
                    List.of(b("Animations", "0.75x"), b("Looks", "Slightly lighter blur"), b("Battery", "Normal")),
                    List.of("Animations: System UI animations take 75% of Samsung's time, start to finish (or your phone-wide speed if that's already quicker)",
                            "Background blur: 75% of Samsung's strength",
                            "Music player and QuickStar tile images: same fixes as Flagship Silk"),
                    List.of("Animations are a little quicker than Samsung intended",
                            "The wallpaper behind the panel is slightly less blurred")),
            new Preset(SMOOTH, "🚀", "Ultra Speed", "Near-instant panel transitions and the least drawing work.",
                    "You want maximum speed and don't mind short animations.",
                    List.of(b("Animations", "0.35x"), b("Looks", "Light blur"), b("Battery", "Lower")),
                    List.of("Animations: System UI animations take 35% of Samsung's time (or less, if your phone-wide speed is quicker)",
                            "Background blur: a quarter of Samsung's strength",
                            "Music player: coarser wave on older players (step 16), 60 fps cap, colour reuse"),
                    List.of("Transitions are very fast and can feel abrupt",
                            "The wallpaper shows through the panel much more")),
            new Preset(ZERO_LOSS, "🛡", "Zero Visual Loss", "Nothing you can see changes; only invisible work is removed.",
                    "You want stock looks and stock timing, just less wasted work.",
                    List.of(b("Animations", "System default"), b("Looks", "Unchanged"), b("Battery", "Normal")),
                    List.of("Music player: the wave is drawn with fewer points (step 10 / 8 instead of 2)",
                            "Music player: album-art colours are reused for the same cover",
                            "QuickStar custom tile images are decoded once and reused",
                            "Animations follow your phone-wide setting; blur and the wave's frame rate stay stock",
                            "Optional, for rooted phones: Advanced → Layer 7 can compile System UI ahead of time"),
                    List.of("None visible: the wave outline is a little less detailed if you look very closely")),
            new Preset(BATTERY, "🔋", "Battery Saver Smooth", "Less GPU and redraw work, with short, clean animations.",
                    "You care about battery and still want a smooth pull-down.",
                    List.of(b("Animations", "0.75x"), b("Looks", "Light blur, calmer wave"), b("Battery", "Lowest")),
                    List.of("Animations: 75% of Samsung's time (or your phone-wide speed if quicker), every frame drawn",
                            "Background blur: a quarter of Samsung's strength",
                            "Music player: the wave redraws at most 30 times a second, coarsest older-player wave (step 20), colour reuse"),
                    List.of("The music wave moves less fluidly",
                            "The wallpaper shows through the panel more")),
            new Preset(STOCK, "↩", "Stock / Safe Mode", "Turns every change off. The module stays loaded so you can test and switch back.",
                    "Troubleshooting, or comparing against Samsung's stock behaviour.",
                    List.of(b("Animations", "System default"), b("Looks", "Stock"), b("Battery", "Stock")),
                    List.of("Wave, blur, colours and animation timing return to Samsung's values immediately",
                            "Health check, Hook Inspector and logs keep working",
                            "No System UI restart needed to switch back"),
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
            case SILK, BALANCED -> b.enabled(true).mediaWave(true).legacyStep(10).colorfulStep(8)
                    .blur(false).blurScale(100).mediaColors(true).waveFps(60)
                    .tileImages(true)
                    .animFixed(ModuleConfig.NATIVE_ANIM_DURATION);
            case SNAPPY -> b.enabled(true).mediaWave(true).legacyStep(10).colorfulStep(8)
                    .blur(true).blurScale(75).mediaColors(true).waveFps(60)
                    .tileImages(true)
                    .animFixed(ModuleConfig.SNAPPY_ANIM_DURATION);
            case SMOOTH -> b.enabled(true).mediaWave(true).legacyStep(16).colorfulStep(8)
                    .blur(true).blurScale(25).mediaColors(true).waveFps(60)
                    .tileImages(true)
                    .animFixed(ModuleConfig.FAST_ANIM_DURATION);
            case ZERO_LOSS -> b.enabled(true).mediaWave(true).legacyStep(10).colorfulStep(8)
                    .blur(false).blurScale(100).mediaColors(true).waveFps(0)
                    .tileImages(true).animSystem();
            case BATTERY -> b.enabled(true).mediaWave(true).legacyStep(20).colorfulStep(8)
                    .blur(true).blurScale(25).mediaColors(true).waveFps(30)
                    .tileImages(true)
                    .animFixed(ModuleConfig.SNAPPY_ANIM_DURATION);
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
                && a.mediaColors == b.mediaColors && a.waveFps == b.waveFps
                && a.tileImages == b.tileImages
                && sameAnimation(a, b);
    }

    /** Animation settings are equal in effect (an inactive mode ignores its unused values). */
    static boolean sameAnimation(ModuleConfig a, ModuleConfig b) {
        if (a.animScaleActive() != b.animScaleActive()) return false;
        if (!a.animScaleActive()) return true;
        if (!a.animMode.equals(b.animMode)) return false;
        return ModuleConfig.ANIM_FIXED.equals(a.animMode) ? a.animDuration == b.animDuration : a.animScale == b.animScale;
    }

    public static String title(String id) {
        if (CUSTOM.equals(id)) return "Custom";
        if (BALANCED.equals(id)) return title(SILK);
        Preset p = byId(id);
        return p == null ? id : p.title;
    }
}
