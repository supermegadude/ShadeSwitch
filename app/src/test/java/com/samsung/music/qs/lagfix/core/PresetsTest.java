/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class PresetsTest {
    @Test
    public void defaultsAreFlagshipSilk() {
        assertEquals(Presets.SILK, Presets.DEFAULT);
        assertEquals(Presets.SILK, Presets.match(ModuleConfig.DEFAULTS));
    }

    @Test
    public void balancedIsALegacyAliasForSilk() {
        assertEquals(Presets.apply(Presets.SILK, ModuleConfig.DEFAULTS), Presets.apply(Presets.BALANCED, ModuleConfig.DEFAULTS));
        assertEquals("Flagship Silk", Presets.title(Presets.BALANCED));
        assertEquals(null, Presets.byId(Presets.BALANCED)); // not shown as its own card
    }

    @Test
    public void sixPresetsWithCardContent() {
        assertEquals(6, Presets.ALL.size());
        for (Presets.Preset p : Presets.ALL) {
            assertFalse(p.id, p.icon.isEmpty());
            assertFalse(p.id, p.bestFor.isEmpty());
            assertEquals(p.id, 3, p.badges.size());
        }
        assertEquals(Presets.SILK, Presets.ALL.get(0).id);
    }

    @Test
    public void animationStylesPerPreset() {
        assertEquals(AnimationPolicy.Style.NATIVE, AnimationPolicy.style(Presets.apply(Presets.SILK, ModuleConfig.DEFAULTS)));
        assertEquals(AnimationPolicy.Style.SNAPPY, AnimationPolicy.style(Presets.apply(Presets.SNAPPY, ModuleConfig.DEFAULTS)));
        assertEquals(AnimationPolicy.Style.FAST, AnimationPolicy.style(Presets.apply(Presets.SMOOTH, ModuleConfig.DEFAULTS)));
        assertEquals(AnimationPolicy.Style.SYSTEM, AnimationPolicy.style(Presets.apply(Presets.ZERO_LOSS, ModuleConfig.DEFAULTS)));
        assertEquals(AnimationPolicy.Style.SNAPPY, AnimationPolicy.style(Presets.apply(Presets.BATTERY, ModuleConfig.DEFAULTS)));
        // Native on a 0.5x phone: System UI animations get their full length back.
        assertEquals(1f, AnimationPolicy.scale(0.5f, Presets.apply(Presets.SILK, ModuleConfig.DEFAULTS)), 1e-6);
    }

    @Test
    public void oldRelativeConfigIsCustom() {
        ModuleConfig old = Presets.apply(Presets.SILK, ModuleConfig.DEFAULTS).toBuilder()
                .animMode(ModuleConfig.ANIM_RELATIVE).animScale(75).build();
        assertEquals(Presets.CUSTOM, Presets.match(old));
    }

    @Test
    public void everyPresetRoundTrips() {
        for (Presets.Preset p : Presets.ALL) {
            ModuleConfig applied = Presets.apply(p.id, ModuleConfig.DEFAULTS);
            assertEquals(p.id, Presets.match(applied));
            assertFalse(p.changes.isEmpty());
            assertFalse(p.tradeoffs.isEmpty());
            assertNotNull(Presets.byId(p.id));
        }
    }

    @Test
    public void presetsAreDistinct() {
        Set<ModuleConfig> seen = new HashSet<>();
        for (Presets.Preset p : Presets.ALL) assertTrue(p.id, seen.add(Presets.apply(p.id, ModuleConfig.DEFAULTS)));
    }

    @Test
    public void advancedEditBecomesCustom() {
        ModuleConfig balanced = Presets.apply(Presets.BALANCED, ModuleConfig.DEFAULTS);
        assertEquals(Presets.CUSTOM, Presets.match(balanced.toBuilder().legacyStep(12).build()));
        assertEquals(Presets.CUSTOM, Presets.match(balanced.toBuilder().mediaColors(false).build()));
        assertEquals("Custom", Presets.title(Presets.CUSTOM));
    }

    @Test
    public void presetsKeepDiagnosticsSettings() {
        ModuleConfig base = ModuleConfig.builder().verbose(true).profiling(true).verboseModules(Set.of("probes")).build();
        ModuleConfig smooth = Presets.apply(Presets.SMOOTH, base);
        assertTrue(smooth.verbose);
        assertTrue(smooth.profiling);
        assertEquals(Set.of("probes"), smooth.verboseModules);
        assertEquals(Presets.SMOOTH, Presets.match(smooth));
    }

    @Test
    public void stockSwitchesEverythingOffButKeepsModuleValues() {
        ModuleConfig custom = ModuleConfig.builder().legacyStep(14).build();
        ModuleConfig stock = Presets.apply(Presets.STOCK, custom);
        assertFalse(stock.enabled);
        assertFalse(stock.mediaWaveActive());
        assertEquals(14, stock.legacyStep);
        assertEquals(Presets.STOCK, Presets.match(stock));
    }

    @Test
    public void smoothAndBatteryReduceBlur() {
        assertTrue(Presets.apply(Presets.SMOOTH, ModuleConfig.DEFAULTS).blurActive());
        ModuleConfig battery = Presets.apply(Presets.BATTERY, ModuleConfig.DEFAULTS);
        assertTrue(battery.blurActive());
        assertTrue(battery.blurScale <= Presets.apply(Presets.SMOOTH, ModuleConfig.DEFAULTS).blurScale);
        assertTrue(Presets.apply(Presets.SNAPPY, ModuleConfig.DEFAULTS).blurScale > battery.blurScale);
        assertFalse(Presets.apply(Presets.SILK, ModuleConfig.DEFAULTS).blurActive());
    }

    @Test
    public void unknownPresetThrows() {
        assertThrows(IllegalArgumentException.class, () -> Presets.apply("nope", ModuleConfig.DEFAULTS));
    }

    @Test
    public void zeroLossChangesNothingVisible() {
        ModuleConfig zero = Presets.apply(Presets.ZERO_LOSS, ModuleConfig.DEFAULTS);
        assertFalse(zero.waveFpsActive());
        assertFalse(zero.blurActive());
        assertFalse(zero.animScaleActive());
        assertTrue(zero.mediaWaveActive());
        assertTrue(zero.mediaColorsActive());
    }

    @Test
    public void presetsGetLighterInOrder() {
        ModuleConfig silk = Presets.apply(Presets.SILK, ModuleConfig.DEFAULTS);
        ModuleConfig ultra = Presets.apply(Presets.SMOOTH, ModuleConfig.DEFAULTS);
        ModuleConfig battery = Presets.apply(Presets.BATTERY, ModuleConfig.DEFAULTS);
        assertEquals(60, silk.waveFps);
        assertTrue(silk.animScaleActive());
        assertTrue(ultra.animDuration < silk.animDuration);
        assertTrue(battery.waveFps < ultra.waveFps);
        assertEquals("Ultra Speed", Presets.title(Presets.SMOOTH));
    }

    @Test
    public void tileImageCacheInEveryEnabledPreset() {
        for (Presets.Preset p : Presets.ALL) {
            ModuleConfig c = Presets.apply(p.id, ModuleConfig.DEFAULTS);
            boolean expected = !p.id.equals(Presets.STOCK);
            assertEquals(p.id, expected, c.tileImagesActive());
        }
        ModuleConfig noCache = Presets.apply(Presets.SILK, ModuleConfig.DEFAULTS).toBuilder().tileImages(false).build();
        assertEquals(Presets.CUSTOM, Presets.match(noCache));
    }
}
