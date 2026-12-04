/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable user configuration, stored as flat SharedPreferences keys on both sides (libxposed
 * remote preferences for System UI, a local mirror in the app). Parsing tolerates missing keys,
 * wrong types and out-of-range values: a bad preference must never break System UI.
 *
 * <p>The preset is not stored. {@link Presets#match(ModuleConfig)} derives it, so any Advanced
 * change that no longer matches a preset shows as "Custom".
 */
public final class ModuleConfig {
    // Master switch
    public static final String KEY_ENABLED = "enabled";
    // Module: media wave sampling
    public static final String KEY_MEDIA_WAVE = "opt_media_wave";
    public static final String KEY_LEGACY_STEP = "legacy_step";
    public static final String KEY_COLORFUL_STEP = "colorful_step";
    // Module: window blur radius
    public static final String KEY_BLUR = "opt_window_blur";
    public static final String KEY_BLUR_SCALE = "blur_scale";
    // Module: media colour extraction cache
    public static final String KEY_MEDIA_COLORS = "opt_media_colors";
    // Module: landscape & video
    /** Reuse decoded QuickStar custom tile images while the image file is unchanged. */
    public static final String KEY_TILE_IMAGES = "opt_tile_images";
    // Module: media wave frame rate cap (0 = every display frame, stock)
    public static final String KEY_WAVE_FPS = "wave_fps";
    // Module: System UI animation timing. anim_mode picks how; anim_duration / anim_scale are its values.
    public static final String KEY_ANIM_MODE = "anim_mode";
    /** Percent of Samsung's designed animation length, used when anim_mode is "fixed". */
    public static final String KEY_ANIM_DURATION = "anim_duration";
    /** Legacy (1.1.0): percent of the system setting, used only when anim_mode is "relative". */
    public static final String KEY_ANIM_SCALE = "anim_scale";
    // Diagnostics
    public static final String KEY_VERBOSE = "verbose_logging";
    /** Comma-separated module ids whose debug lines are kept when verbose is on. Empty = all. */
    public static final String KEY_VERBOSE_MODULES = "verbose_modules";
    public static final String KEY_PROFILING = "profiling";
    /** Changing this value asks SystemUI to send a fresh report. */
    public static final String KEY_PING_NONCE = "ping_nonce";
    /** Changing this value asks SystemUI to reset counters, stats and its log buffer. */
    public static final String KEY_RESET_NONCE = "reset_nonce";

    /** Samsung's stock sampling step for both wave renderers. */
    public static final int STOCK_STEP = 2;
    public static final int DEFAULT_LEGACY_STEP = 10;
    public static final int MIN_LEGACY_STEP = 2;
    public static final int MAX_LEGACY_STEP = 32;
    /** Colourful renderer's onDraw() clamps stepX to 1..8, so anything above 8 has no extra effect. */
    public static final int DEFAULT_COLORFUL_STEP = 8;
    public static final int MIN_COLORFUL_STEP = 1;
    public static final int MAX_COLORFUL_STEP = 8;
    /** Percent of Samsung's window blur radius. 100 = stock. */
    public static final int DEFAULT_BLUR_SCALE = 100;
    public static final int MIN_BLUR_SCALE = 0;
    public static final int MAX_BLUR_SCALE = 100;
    /** Wave redraw cap in frames per second; 0 = stock (every display frame). */
    public static final int STOCK_WAVE_FPS = 0;
    public static final int MIN_WAVE_FPS = 20;
    public static final int MAX_WAVE_FPS = 60;
    public static final int DEFAULT_WAVE_FPS = 60;
    /** Choices offered by the app's slider, stock first. */
    public static final int[] WAVE_FPS_CHOICES = {0, 60, 40, 30, 20};
    /** Percent of the system animator duration scale used inside System UI. 100 = stock. */
    public static final int DEFAULT_ANIM_SCALE = 100;
    public static final int MIN_ANIM_SCALE = 50;
    public static final int MAX_ANIM_SCALE = 100;

    /** anim_mode: leave the phone-wide "Animator duration scale" alone. */
    public static final String ANIM_SYSTEM = "system";
    /** anim_mode: System UI uses anim_duration % of Samsung's design, whatever the phone-wide setting is. */
    public static final String ANIM_FIXED = "fixed";
    /** anim_mode: 1.1.0 behaviour, anim_scale % of the phone-wide setting. */
    public static final String ANIM_RELATIVE = "relative";
    public static final List<String> ANIM_MODES = List.of(ANIM_SYSTEM, ANIM_FIXED, ANIM_RELATIVE);
    /** Percent of Samsung's designed animation length. 100 = native 1.0x. */
    public static final int NATIVE_ANIM_DURATION = 100;
    public static final int SNAPPY_ANIM_DURATION = 75;
    public static final int FAST_ANIM_DURATION = 35;
    public static final int MIN_ANIM_DURATION = 25;
    public static final int MAX_ANIM_DURATION = 100;

    public static final ModuleConfig DEFAULTS = builder().build();

    public final boolean enabled;
    public final boolean mediaWave;
    public final int legacyStep;
    public final int colorfulStep;
    public final boolean blur;
    public final int blurScale;
    public final boolean mediaColors;
    public final boolean tileImages;
    public final int waveFps;
    public final int animScale;
    public final String animMode;
    public final int animDuration;
    public final boolean verbose;
    public final Set<String> verboseModules;
    public final boolean profiling;
    public final long pingNonce;
    public final long resetNonce;

    private ModuleConfig(Builder b) {
        enabled = b.enabled;
        mediaWave = b.mediaWave;
        legacyStep = clamp(b.legacyStep, MIN_LEGACY_STEP, MAX_LEGACY_STEP);
        colorfulStep = clamp(b.colorfulStep, MIN_COLORFUL_STEP, MAX_COLORFUL_STEP);
        blur = b.blur;
        blurScale = clamp(b.blurScale, MIN_BLUR_SCALE, MAX_BLUR_SCALE);
        mediaColors = b.mediaColors;
        tileImages = b.tileImages;
        waveFps = b.waveFps <= 0 ? STOCK_WAVE_FPS : clamp(b.waveFps, MIN_WAVE_FPS, MAX_WAVE_FPS);
        animScale = clamp(b.animScale, MIN_ANIM_SCALE, MAX_ANIM_SCALE);
        animMode = ANIM_MODES.contains(b.animMode) ? b.animMode : ANIM_SYSTEM;
        animDuration = clamp(b.animDuration, MIN_ANIM_DURATION, MAX_ANIM_DURATION);
        verbose = b.verbose;
        verboseModules = Collections.unmodifiableSet(new LinkedHashSet<>(b.verboseModules));
        profiling = b.profiling;
        pingNonce = b.pingNonce;
        resetNonce = b.resetNonce;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Builder toBuilder() {
        Builder b = new Builder();
        b.enabled = enabled;
        b.mediaWave = mediaWave;
        b.legacyStep = legacyStep;
        b.colorfulStep = colorfulStep;
        b.blur = blur;
        b.blurScale = blurScale;
        b.mediaColors = mediaColors;
        b.tileImages = tileImages;
        b.waveFps = waveFps;
        b.animScale = animScale;
        b.animMode = animMode;
        b.animDuration = animDuration;
        b.verbose = verbose;
        b.verboseModules = new LinkedHashSet<>(verboseModules);
        b.profiling = profiling;
        b.pingNonce = pingNonce;
        b.resetNonce = resetNonce;
        return b;
    }

    // ---------------------------------------------------------------- effective switches

    /** Media wave stepX raising is in effect. */
    public boolean mediaWaveActive() {
        return enabled && mediaWave;
    }

    /** Blur radius scaling is in effect (and not a no-op). */
    public boolean blurActive() {
        return enabled && blur && blurScale < MAX_BLUR_SCALE;
    }

    public boolean mediaColorsActive() {
        return enabled && mediaColors;
    }

    public boolean tileImagesActive() {
        return enabled && tileImages;
    }

    /** The wave redraw cap is in effect. */
    public boolean waveFpsActive() {
        return enabled && waveFps != STOCK_WAVE_FPS;
    }

    /**
     * System UI animation timing is changed: a fixed length (native, snappy, fast) or, for 1.1.0
     * configs, a percentage of the phone-wide setting.
     */
    public boolean animScaleActive() {
        if (!enabled) return false;
        return switch (animMode) {
            case ANIM_FIXED -> true;
            case ANIM_RELATIVE -> animScale < MAX_ANIM_SCALE;
            default -> false;
        };
    }

    /** Whether debug lines from {@code moduleId} should be recorded. */
    public boolean verboseFor(String moduleId) {
        return verbose && (verboseModules.isEmpty() || verboseModules.contains(moduleId));
    }

    /** True when switching from {@code other} changes what the hooks do to System UI objects. */
    public boolean effectDiffersFrom(ModuleConfig other) {
        return other == null || mediaWaveActive() != other.mediaWaveActive()
                || legacyStep != other.legacyStep || colorfulStep != other.colorfulStep
                || blurActive() != other.blurActive() || blurScale != other.blurScale
                || mediaColorsActive() != other.mediaColorsActive()
                || tileImagesActive() != other.tileImagesActive()
                || waveFpsActive() != other.waveFpsActive() || waveFps != other.waveFps
                || animScaleActive() != other.animScaleActive() || animScale != other.animScale
                || !animMode.equals(other.animMode) || animDuration != other.animDuration;
    }

    // ---------------------------------------------------------------- (de)serialisation

    /** Parses a SharedPreferences#getAll() style map. Null or garbage gives defaults. */
    public static ModuleConfig from(Map<String, ?> values) {
        if (values == null) return DEFAULTS;
        Builder b = builder();
        b.enabled = bool(values.get(KEY_ENABLED), b.enabled);
        b.mediaWave = bool(values.get(KEY_MEDIA_WAVE), b.mediaWave);
        b.legacyStep = integer(values.get(KEY_LEGACY_STEP), b.legacyStep);
        b.colorfulStep = integer(values.get(KEY_COLORFUL_STEP), b.colorfulStep);
        b.blur = bool(values.get(KEY_BLUR), b.blur);
        b.blurScale = integer(values.get(KEY_BLUR_SCALE), b.blurScale);
        b.mediaColors = bool(values.get(KEY_MEDIA_COLORS), b.mediaColors);
        b.tileImages = bool(values.get(KEY_TILE_IMAGES), b.tileImages);
        b.waveFps = integer(values.get(KEY_WAVE_FPS), b.waveFps);
        b.animScale = integer(values.get(KEY_ANIM_SCALE), b.animScale);
        b.animDuration = integer(values.get(KEY_ANIM_DURATION), b.animDuration);
        Object mode = values.get(KEY_ANIM_MODE);
        if (mode instanceof String m && ANIM_MODES.contains(m.trim())) {
            b.animMode = m.trim();
        } else if (values.containsKey(KEY_ANIM_SCALE)) {
            // Saved by 1.1.0, which had no anim_mode: keep exactly what it did.
            b.animMode = b.animScale < MAX_ANIM_SCALE ? ANIM_RELATIVE : ANIM_SYSTEM;
        }
        b.verbose = bool(values.get(KEY_VERBOSE), b.verbose);
        b.verboseModules = csv(values.get(KEY_VERBOSE_MODULES));
        b.profiling = bool(values.get(KEY_PROFILING), b.profiling);
        b.pingNonce = longValue(values.get(KEY_PING_NONCE), 0L);
        b.resetNonce = longValue(values.get(KEY_RESET_NONCE), 0L);
        return b.build();
    }

    /** Values typed as Boolean, Integer, Long or String, ready for a SharedPreferences.Editor. */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(KEY_ENABLED, enabled);
        map.put(KEY_MEDIA_WAVE, mediaWave);
        map.put(KEY_LEGACY_STEP, legacyStep);
        map.put(KEY_COLORFUL_STEP, colorfulStep);
        map.put(KEY_BLUR, blur);
        map.put(KEY_BLUR_SCALE, blurScale);
        map.put(KEY_MEDIA_COLORS, mediaColors);
        map.put(KEY_TILE_IMAGES, tileImages);
        map.put(KEY_WAVE_FPS, waveFps);
        map.put(KEY_ANIM_SCALE, animScale);
        map.put(KEY_ANIM_MODE, animMode);
        map.put(KEY_ANIM_DURATION, animDuration);
        map.put(KEY_VERBOSE, verbose);
        map.put(KEY_VERBOSE_MODULES, String.join(",", verboseModules));
        map.put(KEY_PROFILING, profiling);
        map.put(KEY_PING_NONCE, pingNonce);
        map.put(KEY_RESET_NONCE, resetNonce);
        return map;
    }

    public ModuleConfig withEnabled(boolean value) {
        return toBuilder().enabled(value).build();
    }

    /** Same settings with the command nonces replaced (used to compare settings only). */
    public ModuleConfig withNonces(long ping, long reset) {
        return toBuilder().pingNonce(ping).resetNonce(reset).build();
    }

    /** A validated {@code key=value} assignment (adb "set" command). */
    public static final class Assignment {
        public final String key;
        public final Object value; // Boolean, Integer or String

        Assignment(String key, Object value) {
            this.key = key;
            this.value = value;
        }
    }

    /** Parses "enabled=false", "legacy_step=12", "blur_scale=50" ... Throws IllegalArgumentException. */
    public static Assignment parseAssignment(String text) {
        int eq = text == null ? -1 : text.indexOf('=');
        if (eq <= 0) throw new IllegalArgumentException("expected key=value");
        String key = text.substring(0, eq).trim();
        String value = text.substring(eq + 1).trim();
        switch (key) {
            case KEY_ENABLED, KEY_MEDIA_WAVE, KEY_BLUR, KEY_MEDIA_COLORS, KEY_TILE_IMAGES,
                 KEY_VERBOSE, KEY_PROFILING -> {
                if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                    throw new IllegalArgumentException(key + " must be true or false");
                }
                return new Assignment(key, Boolean.parseBoolean(value));
            }
            case KEY_WAVE_FPS -> {
                int parsed;
                try {
                    parsed = Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(key + " must be an integer");
                }
                if (parsed != STOCK_WAVE_FPS && (parsed < MIN_WAVE_FPS || parsed > MAX_WAVE_FPS)) {
                    throw new IllegalArgumentException(key + " must be 0 (stock) or " + MIN_WAVE_FPS + ".." + MAX_WAVE_FPS);
                }
                return new Assignment(key, parsed);
            }
            case KEY_LEGACY_STEP, KEY_COLORFUL_STEP, KEY_BLUR_SCALE, KEY_ANIM_SCALE, KEY_ANIM_DURATION -> {
                int parsed;
                try {
                    parsed = Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(key + " must be an integer");
                }
                int[] range = range(key);
                if (parsed < range[0] || parsed > range[1]) {
                    throw new IllegalArgumentException(key + " must be in " + range[0] + ".." + range[1]);
                }
                return new Assignment(key, parsed);
            }
            case KEY_VERBOSE_MODULES -> {
                return new Assignment(key, String.join(",", csv(value)));
            }
            case KEY_ANIM_MODE -> {
                if (!ANIM_MODES.contains(value)) {
                    throw new IllegalArgumentException(key + " must be one of " + String.join(", ", ANIM_MODES));
                }
                return new Assignment(key, value);
            }
            default -> throw new IllegalArgumentException("unknown key " + key);
        }
    }

    public static int[] range(String key) {
        return switch (key) {
            case KEY_LEGACY_STEP -> new int[] {MIN_LEGACY_STEP, MAX_LEGACY_STEP};
            case KEY_COLORFUL_STEP -> new int[] {MIN_COLORFUL_STEP, MAX_COLORFUL_STEP};
            case KEY_BLUR_SCALE -> new int[] {MIN_BLUR_SCALE, MAX_BLUR_SCALE};
            case KEY_ANIM_SCALE -> new int[] {MIN_ANIM_SCALE, MAX_ANIM_SCALE};
            case KEY_ANIM_DURATION -> new int[] {MIN_ANIM_DURATION, MAX_ANIM_DURATION};
            case KEY_WAVE_FPS -> new int[] {STOCK_WAVE_FPS, MAX_WAVE_FPS};
            default -> throw new IllegalArgumentException("no range for " + key);
        };
    }

    // ---------------------------------------------------------------- builder

    public static final class Builder {
        boolean enabled = true;
        boolean mediaWave = true;
        int legacyStep = DEFAULT_LEGACY_STEP;
        int colorfulStep = DEFAULT_COLORFUL_STEP;
        boolean blur = false;
        int blurScale = DEFAULT_BLUR_SCALE;
        boolean mediaColors = true;
        boolean tileImages = true;
        int waveFps = DEFAULT_WAVE_FPS;
        int animScale = DEFAULT_ANIM_SCALE;
        /** New installs get Flagship Silk: Samsung's full-length animations. */
        String animMode = ANIM_FIXED;
        int animDuration = NATIVE_ANIM_DURATION;
        boolean verbose = false;
        Set<String> verboseModules = new LinkedHashSet<>();
        boolean profiling = false;
        long pingNonce;
        long resetNonce;

        public Builder enabled(boolean v) { enabled = v; return this; }
        public Builder mediaWave(boolean v) { mediaWave = v; return this; }
        public Builder legacyStep(int v) { legacyStep = v; return this; }
        public Builder colorfulStep(int v) { colorfulStep = v; return this; }
        public Builder blur(boolean v) { blur = v; return this; }
        public Builder blurScale(int v) { blurScale = v; return this; }
        public Builder mediaColors(boolean v) { mediaColors = v; return this; }
        public Builder tileImages(boolean v) { tileImages = v; return this; }
        public Builder waveFps(int v) { waveFps = v; return this; }
        public Builder animScale(int v) { animScale = v; return this; }
        public Builder animMode(String v) { animMode = v; return this; }
        public Builder animDuration(int v) { animDuration = v; return this; }
        /** Fixed System UI animation length, percent of Samsung's design (100 = native 1.0x). */
        public Builder animFixed(int percent) { animMode = ANIM_FIXED; animDuration = percent; animScale = DEFAULT_ANIM_SCALE; return this; }
        /** Leave the phone-wide animation setting alone. */
        public Builder animSystem() { animMode = ANIM_SYSTEM; animDuration = NATIVE_ANIM_DURATION; animScale = DEFAULT_ANIM_SCALE; return this; }
        public Builder verbose(boolean v) { verbose = v; return this; }
        public Builder verboseModules(Set<String> v) { verboseModules = new LinkedHashSet<>(v); return this; }
        public Builder profiling(boolean v) { profiling = v; return this; }
        public Builder pingNonce(long v) { pingNonce = v; return this; }
        public Builder resetNonce(long v) { resetNonce = v; return this; }

        public ModuleConfig build() {
            return new ModuleConfig(this);
        }
    }

    // ---------------------------------------------------------------- parsing helpers

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static boolean bool(Object value, boolean fallback) {
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) {
            if ("true".equalsIgnoreCase(s.trim()) || "1".equals(s.trim())) return true;
            if ("false".equalsIgnoreCase(s.trim()) || "0".equals(s.trim())) return false;
        }
        if (value instanceof Number n) return n.intValue() != 0;
        return fallback;
    }

    static int integer(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        if (value instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    static long longValue(Object value, long fallback) {
        if (value instanceof Number n) return n.longValue();
        if (value instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    static Set<String> csv(Object value) {
        Set<String> out = new LinkedHashSet<>();
        if (!(value instanceof String s)) return out;
        Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).forEach(out::add);
        return out;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ModuleConfig c)) return false;
        return toMap().equals(c.toMap());
    }

    @Override
    public int hashCode() {
        return Objects.hash(toMap());
    }

    @Override
    public String toString() {
        return "enabled=" + enabled + " wave=" + mediaWave + "(" + legacyStep + "/" + colorfulStep + ")"
                + " blur=" + blur + "(" + blurScale + "%) colors=" + mediaColors
                + " tileImages=" + tileImages
                + " waveFps=" + (waveFps == STOCK_WAVE_FPS ? "stock" : String.valueOf(waveFps))
                + " anim=" + animMode + (ANIM_FIXED.equals(animMode) ? "(" + animDuration + "%)"
                        : ANIM_RELATIVE.equals(animMode) ? "(" + animScale + "% of system)" : "")
                + " verbose=" + verbose + (verboseModules.isEmpty() ? "" : verboseModules)
                + " profiling=" + profiling;
    }
}
