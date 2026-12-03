/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.util.List;
import org.junit.Test;

public class DexClassNamesTest {
    private static byte[] fixture() throws Exception {
        // Built with javac + d8 (build-tools 37.0.0): com.android.systemui.media.moved.MultiWaveAreaTrackRenderer
        // (+ $WaveStyle) and com.example.Other.
        try (InputStream in = DexClassNamesTest.class.getResourceAsStream("/dex/fixture.dex")) {
            return in.readAllBytes();
        }
    }

    @Test
    public void readsAllClassNames() throws Exception {
        List<String> all = DexClassNames.read(fixture(), "");
        assertTrue(all.contains("com.android.systemui.media.moved.MultiWaveAreaTrackRenderer"));
        assertTrue(all.contains("com.android.systemui.media.moved.MultiWaveAreaTrackRenderer$WaveStyle"));
        assertTrue(all.contains("com.example.Other"));
        assertEquals(3, all.size());
    }

    @Test
    public void filtersByDescriptorPrefix() throws Exception {
        List<String> sysui = DexClassNames.read(fixture(), HookTargets.SCAN_DESCRIPTOR_PREFIX);
        assertEquals(2, sysui.size());
        assertTrue(sysui.stream().allMatch(n -> n.startsWith("com.android.systemui.")));
    }

    @Test
    public void malformedInputNeverThrows() throws Exception {
        assertTrue(DexClassNames.read(null, "").isEmpty());
        assertTrue(DexClassNames.read(new byte[10], "").isEmpty());
        byte[] truncated = java.util.Arrays.copyOf(fixture(), 0x90);
        DexClassNames.read(truncated, ""); // returns whatever it could read
        byte[] garbage = fixture();
        for (int i = 0x38; i < 0x70; i++) garbage[i] = (byte) 0xff;
        assertTrue(DexClassNames.read(garbage, "").isEmpty());
    }
}
