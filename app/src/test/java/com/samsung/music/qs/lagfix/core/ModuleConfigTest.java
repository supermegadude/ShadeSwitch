/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class ModuleConfigTest {
    @Test
    public void nullOrEmptyGivesDefaults() {
        assertSame(ModuleConfig.DEFAULTS, ModuleConfig.from(null));
        assertEquals(ModuleConfig.DEFAULTS, ModuleConfig.from(new HashMap<>()));
        assertTrue(ModuleConfig.DEFAULTS.enabled);
        assertEquals(10, ModuleConfig.DEFAULTS.legacyStep);
        assertEquals(8, ModuleConfig.DEFAULTS.colorfulStep);
        assertFalse(ModuleConfig.DEFAULTS.verbose);
        assertFalse(ModuleConfig.DEFAULTS.profiling);
    }

    @Test
    public void readsTypedValues() {
        Map<String, Object> map = new HashMap<>();
        map.put(ModuleConfig.KEY_ENABLED, false);
        map.put(ModuleConfig.KEY_LEGACY_STEP, 16);
        map.put(ModuleConfig.KEY_COLORFUL_STEP, 4);
        map.put(ModuleConfig.KEY_VERBOSE, true);
        map.put(ModuleConfig.KEY_PROFILING, true);
        map.put(ModuleConfig.KEY_PING_NONCE, 42L);
        ModuleConfig c = ModuleConfig.from(map);
        assertFalse(c.enabled);
        assertEquals(16, c.legacyStep);
        assertEquals(4, c.colorfulStep);
        assertTrue(c.verbose);
        assertTrue(c.profiling);
        assertEquals(42L, c.pingNonce);
    }

    @Test
    public void clampsOutOfRange() {
        Map<String, Object> map = new HashMap<>();
        map.put(ModuleConfig.KEY_LEGACY_STEP, 1000);
        map.put(ModuleConfig.KEY_COLORFUL_STEP, 50);
        ModuleConfig high = ModuleConfig.from(map);
        assertEquals(ModuleConfig.MAX_LEGACY_STEP, high.legacyStep);
        assertEquals(ModuleConfig.MAX_COLORFUL_STEP, high.colorfulStep);
        map.put(ModuleConfig.KEY_LEGACY_STEP, -5);
        map.put(ModuleConfig.KEY_COLORFUL_STEP, 0);
        ModuleConfig low = ModuleConfig.from(map);
        assertEquals(ModuleConfig.MIN_LEGACY_STEP, low.legacyStep);
        assertEquals(ModuleConfig.MIN_COLORFUL_STEP, low.colorfulStep);
    }

    @Test
    public void toleratesWrongTypes() {
        Map<String, Object> map = new HashMap<>();
        map.put(ModuleConfig.KEY_ENABLED, "false");
        map.put(ModuleConfig.KEY_LEGACY_STEP, "12");
        map.put(ModuleConfig.KEY_COLORFUL_STEP, "garbage");
        map.put(ModuleConfig.KEY_VERBOSE, 1);
        map.put(ModuleConfig.KEY_PROFILING, new Object());
        ModuleConfig c = ModuleConfig.from(map);
        assertFalse(c.enabled);
        assertEquals(12, c.legacyStep);
        assertEquals(ModuleConfig.DEFAULT_COLORFUL_STEP, c.colorfulStep);
        assertTrue(c.verbose);
        assertFalse(c.profiling);
    }

    @Test
    public void newModuleDefaults() {
        ModuleConfig d = ModuleConfig.DEFAULTS;
        assertTrue(d.mediaWave);
        assertFalse(d.blur);
        assertEquals(100, d.blurScale);
        assertTrue(d.mediaColors);
        assertTrue(d.verboseModules.isEmpty());
        assertTrue(d.mediaWaveActive());
        assertFalse(d.blurActive());
        assertTrue(d.mediaColorsActive());
    }

    @Test
    public void roundTripsThroughMap() {
        ModuleConfig c = ModuleConfig.builder().enabled(false).legacyStep(20).colorfulStep(3)
                .mediaWave(false).blur(true).blurScale(40).mediaColors(false).verbose(true)
                .verboseModules(Set.of("window_blur")).profiling(true).pingNonce(7L).resetNonce(9L).build();
        assertEquals(c, ModuleConfig.from(c.toMap()));
        assertEquals(Set.of("window_blur"), ModuleConfig.from(c.toMap()).verboseModules);
    }

    @Test
    public void masterSwitchGatesEveryModule() {
        ModuleConfig on = ModuleConfig.builder().blur(true).blurScale(50).build();
        assertTrue(on.mediaWaveActive());
        assertTrue(on.blurActive());
        assertTrue(on.mediaColorsActive());
        ModuleConfig off = on.withEnabled(false);
        assertFalse(off.mediaWaveActive());
        assertFalse(off.blurActive());
        assertFalse(off.mediaColorsActive());
        // 100 % is stock: the blur module is a no-op even when switched on.
        assertFalse(ModuleConfig.builder().blur(true).blurScale(100).build().blurActive());
    }

    @Test
    public void effectDiffersOnlyForBehaviourFields() {
        ModuleConfig base = ModuleConfig.DEFAULTS;
        assertFalse(base.effectDiffersFrom(base.toBuilder().verbose(true).profiling(true).pingNonce(1).build()));
        assertTrue(base.effectDiffersFrom(base.withEnabled(false)));
        assertTrue(base.effectDiffersFrom(base.toBuilder().legacyStep(12).build()));
        assertTrue(base.effectDiffersFrom(base.toBuilder().colorfulStep(5).build()));
        assertTrue(base.effectDiffersFrom(base.toBuilder().blur(true).blurScale(50).build()));
        assertTrue(base.effectDiffersFrom(base.toBuilder().mediaColors(false).build()));
        assertTrue(base.effectDiffersFrom(null));
    }

    @Test
    public void verboseModulesFilterDebugLines() {
        ModuleConfig all = ModuleConfig.builder().verbose(true).build();
        assertTrue(all.verboseFor("window_blur"));
        ModuleConfig some = all.toBuilder().verboseModules(Set.of("media_wave")).build();
        assertTrue(some.verboseFor("media_wave"));
        assertFalse(some.verboseFor("window_blur"));
        assertFalse(ModuleConfig.DEFAULTS.verboseFor("media_wave"));
    }

    @Test
    public void withNoncesComparesSettingsOnly() {
        ModuleConfig a = ModuleConfig.builder().pingNonce(5).resetNonce(6).build();
        assertEquals(ModuleConfig.DEFAULTS, a.withNonces(0, 0));
    }

    @Test
    public void parsesAdbAssignments() {
        ModuleConfig.Assignment a = ModuleConfig.parseAssignment("enabled=false");
        assertEquals(ModuleConfig.KEY_ENABLED, a.key);
        assertEquals(Boolean.FALSE, a.value);
        ModuleConfig.Assignment b = ModuleConfig.parseAssignment(" legacy_step = 14 ");
        assertEquals(ModuleConfig.KEY_LEGACY_STEP, b.key);
        assertEquals(14, b.value);
        assertEquals(Boolean.TRUE, ModuleConfig.parseAssignment("profiling=TRUE").value);
        assertEquals(50, ModuleConfig.parseAssignment("blur_scale=50").value);
        assertEquals(Boolean.TRUE, ModuleConfig.parseAssignment("opt_window_blur=true").value);
        assertEquals("media_wave,probes", ModuleConfig.parseAssignment("verbose_modules= media_wave , probes,").value);
    }

    @Test
    public void rejectsBadAssignments() {
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment(null));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("enabled"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("=1"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("enabled=yes"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("legacy_step=abc"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("legacy_step=1"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("colorful_step=9"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("ping_nonce=5"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("blur_scale=101"));
        assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("opt_media_colors=1"));
    }

    @Test
    public void waveFpsAndAnimationScale() {
        assertEquals(ModuleConfig.DEFAULT_WAVE_FPS, ModuleConfig.DEFAULTS.waveFps);
        assertEquals(100, ModuleConfig.DEFAULTS.animScale);
        assertTrue(ModuleConfig.DEFAULTS.waveFpsActive());
        // New installs: native 1.0x (fixed length) in System UI.
        assertEquals(ModuleConfig.ANIM_FIXED, ModuleConfig.DEFAULTS.animMode);
        assertEquals(100, ModuleConfig.DEFAULTS.animDuration);
        assertTrue(ModuleConfig.DEFAULTS.animScaleActive());
        assertFalse(ModuleConfig.builder().animSystem().build().animScaleActive());
        assertFalse(ModuleConfig.builder().animMode(ModuleConfig.ANIM_RELATIVE).animScale(100).build().animScaleActive());
        // 0 = stock; other values clamp into 20..60
        assertEquals(0, ModuleConfig.builder().waveFps(-5).build().waveFps);
        assertEquals(20, ModuleConfig.builder().waveFps(3).build().waveFps);
        assertEquals(60, ModuleConfig.builder().waveFps(144).build().waveFps);
        assertFalse(ModuleConfig.builder().waveFps(0).build().waveFpsActive());
        assertEquals(50, ModuleConfig.builder().animScale(10).build().animScale);
        assertTrue(ModuleConfig.builder().animMode(ModuleConfig.ANIM_RELATIVE).animScale(75).build().animScaleActive());
        assertFalse(ModuleConfig.builder().animScale(75).enabled(false).build().animScaleActive());
        assertFalse(ModuleConfig.builder().waveFps(30).enabled(false).build().waveFpsActive());
        ModuleConfig parsed = ModuleConfig.from(java.util.Map.of(ModuleConfig.KEY_WAVE_FPS, "30", ModuleConfig.KEY_ANIM_SCALE, 80));
        assertEquals(30, parsed.waveFps);
        assertEquals(80, parsed.animScale);
        assertTrue(parsed.effectDiffersFrom(ModuleConfig.DEFAULTS));
        assertEquals(parsed, ModuleConfig.from(parsed.toMap()));
    }

    @Test
    public void animationModesRoundTripAndValidate() {
        ModuleConfig snappy = ModuleConfig.builder().animFixed(75).build();
        assertEquals(snappy, ModuleConfig.from(snappy.toMap()));
        assertEquals(ModuleConfig.MIN_ANIM_DURATION, ModuleConfig.builder().animDuration(1).build().animDuration);
        assertEquals(ModuleConfig.MAX_ANIM_DURATION, ModuleConfig.builder().animDuration(500).build().animDuration);
        assertEquals(ModuleConfig.ANIM_SYSTEM, ModuleConfig.builder().animMode("warp").build().animMode);
        assertEquals("fixed", ModuleConfig.parseAssignment("anim_mode=fixed").value);
        assertEquals(35, ModuleConfig.parseAssignment("anim_duration=35").value);
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("anim_mode=warp"));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("anim_duration=10"));
        assertTrue(snappy.effectDiffersFrom(ModuleConfig.DEFAULTS));
    }

    @Test
    public void migratesOneOneZeroAnimationSettings() {
        // 1.1.0 stored only anim_scale. Below 100 it meant "% of the system setting": keep that.
        ModuleConfig faster = ModuleConfig.from(java.util.Map.of(ModuleConfig.KEY_ANIM_SCALE, 75));
        assertEquals(ModuleConfig.ANIM_RELATIVE, faster.animMode);
        assertEquals(75, faster.animScale);
        assertTrue(faster.animScaleActive());
        // 100 meant "off": stays off rather than silently switching to native.
        ModuleConfig off = ModuleConfig.from(java.util.Map.of(ModuleConfig.KEY_ANIM_SCALE, 100));
        assertEquals(ModuleConfig.ANIM_SYSTEM, off.animMode);
        assertFalse(off.animScaleActive());
        // Nothing saved yet: the new default.
        assertEquals(ModuleConfig.ANIM_FIXED, ModuleConfig.from(java.util.Map.of()).animMode);
    }

    @Test
    public void parsesNewAdbAssignments() {
        assertEquals(0, ModuleConfig.parseAssignment("wave_fps=0").value);
        assertEquals(40, ModuleConfig.parseAssignment("wave_fps=40").value);
        assertEquals(75, ModuleConfig.parseAssignment("anim_scale=75").value);
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("wave_fps=10"));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("anim_scale=40"));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> ModuleConfig.parseAssignment("anim_scale=fast"));
    }

    @Test
    public void tileImageKeyRoundTrips() {
        ModuleConfig d = ModuleConfig.DEFAULTS;
        assertTrue(d.tileImagesActive());
        ModuleConfig off = d.toBuilder().tileImages(false).build();
        assertEquals(off, ModuleConfig.from(off.toMap()));
        assertFalse(off.tileImagesActive());
        assertTrue(d.effectDiffersFrom(off));
        assertFalse(d.toBuilder().enabled(false).build().tileImagesActive());
        assertEquals(Boolean.FALSE, ModuleConfig.from(java.util.Map.of(ModuleConfig.KEY_TILE_IMAGES, false)).toMap()
                .get(ModuleConfig.KEY_TILE_IMAGES));
    }
}
