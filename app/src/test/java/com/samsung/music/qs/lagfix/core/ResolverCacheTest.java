/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class ResolverCacheTest {
    @Test
    public void roundTripsForTheSameBuildOnly() {
        Map<String, String> found = new LinkedHashMap<>();
        found.put("window-blur-radius", "com.android.systemui.blur.x.SecPanelWindowBlurInteractor");
        found.put("media-color-cache", ""); // scanned, nothing unique
        String key = "/system_ext/priv-app/SystemUI/SystemUI.apk:123:456;";
        String text = ResolverCache.write(key, found);
        assertEquals(found, ResolverCache.read(text, key));
        assertNull(ResolverCache.read(text, key.replace("456", "457"))); // OTA: rescan
        assertNull(ResolverCache.read(null, key));
        assertNull(ResolverCache.read("garbage", key));
    }
}
