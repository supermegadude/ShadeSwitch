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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.samsung.music.qs.lagfix.core.OptimizationModule.Kind;
import com.samsung.music.qs.lagfix.core.OptimizationModule.Layer;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class OptimizationCatalogTest {
    @Test
    public void everyLayerIsCovered() {
        for (Layer layer : Layer.values()) {
            assertFalse(layer.name(), OptimizationCatalog.inLayer(layer).isEmpty());
        }
    }

    @Test
    public void idsAreUniqueAndTextIsFilledIn() {
        Set<String> ids = new HashSet<>();
        for (OptimizationModule m : OptimizationCatalog.ALL) {
            assertTrue(m.id, ids.add(m.id));
            assertFalse(m.id, m.title.isBlank());
            assertFalse(m.id, m.plainDescription.isBlank());
            assertFalse(m.id, m.technicalDetails.isBlank());
            assertFalse(m.id, m.evidence.isBlank());
            assertNotNull(OptimizationCatalog.byId(m.id));
        }
        assertNull(OptimizationCatalog.byId("nope"));
    }

    @Test
    public void everyOptimizationHookIsDescribed() {
        Set<String> described = new HashSet<>();
        for (OptimizationModule m : OptimizationCatalog.ALL) described.addAll(m.hookIds);
        for (String hook : HookTargets.OPTIMIZATION_HOOKS) assertTrue(hook, described.contains(hook));
        for (OptimizationModule m : OptimizationCatalog.ALL) {
            for (String hook : m.hookIds) assertTrue(m.id + " → " + hook, HookTargets.ALL.contains(hook));
        }
    }

    @Test
    public void optimizationsOwnRealConfigKeys() {
        Map<String, Object> keys = ModuleConfig.DEFAULTS.toMap();
        Set<String> owned = new HashSet<>();
        for (OptimizationModule m : OptimizationCatalog.ALL) {
            if (m.kind == Kind.OPTIMIZATION) assertFalse(m.id, m.configKeys.isEmpty());
            else assertTrue(m.id, m.configKeys.isEmpty());
            for (String key : m.configKeys) {
                assertTrue(m.id + " → " + key, keys.containsKey(key));
                assertTrue("owned twice: " + key, owned.add(key));
            }
        }
    }

    @Test
    public void rootItemsAreOnlyInLayerSeven() {
        for (OptimizationModule m : OptimizationCatalog.ALL) {
            if (m.requiresRootOrShizuku) assertEquals(m.id, Layer.SYSTEM, m.layer);
            if (m.kind == Kind.ROOT_TOOL) assertTrue(m.id, m.requiresRootOrShizuku);
        }
    }

    @Test
    public void searchMatchesAllWords() {
        OptimizationModule blur = OptimizationCatalog.byId("blur_radius");
        assertTrue(blur.matches(""));
        assertTrue(blur.matches("BLUR"));
        assertTrue(blur.matches("blur surfaceflinger"));
        assertFalse(blur.matches("blur tile"));
        assertTrue(OptimizationCatalog.byId("aot_speed").matches("root speed-profile"));
        assertTrue(blur.badges().contains("Impact Medium"));
        assertTrue(OptimizationCatalog.byId("aot_speed").badges().contains("Needs root"));
    }

    @Test
    public void resetLayerOnlyTouchesThatLayer() {
        ModuleConfig custom = ModuleConfig.builder().waveFps(20).legacyStep(30).blur(true).blurScale(10).animScale(50).build();
        ModuleConfig media = OptimizationCatalog.resetLayer(Layer.MEDIA, custom);
        assertEquals(60, media.waveFps);
        assertEquals(10, media.legacyStep);
        assertEquals(10, media.blurScale); // other layers untouched
        assertEquals(50, media.animScale);
        ModuleConfig anim = OptimizationCatalog.resetLayer(Layer.ANIMATION, custom);
        assertEquals(100, anim.animScale);
        assertEquals(20, anim.waveFps);
        ModuleConfig all = custom;
        for (Layer layer : Layer.values()) all = OptimizationCatalog.resetLayer(layer, all);
        assertEquals(Presets.BALANCED, Presets.match(all));
    }
}
