/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlatformTest {
    @Test
    public void oneUiFromPropertyOrSemPlatformInt() {
        assertEquals("9.0", Platform.oneUi("90000", -1));
        assertEquals("9.0", Platform.oneUi(null, 180000));
        assertEquals("8.5", Platform.oneUi("", 170500));
        assertEquals("9.0", Platform.oneUi("90000", 170000)); // property wins
        assertNull(Platform.oneUi(null, -1));
        assertNull(Platform.oneUiFromSemPlatform(42));
    }

    @Test
    public void supportLevels() {
        assertEquals(Platform.Support.VERIFIED, Platform.support(true, "9.0", 37));
        assertEquals(Platform.Support.VERIFIED, Platform.support(true, "9.1", 37));
        assertEquals(Platform.Support.NEWER, Platform.support(true, "10.0", 38));
        assertEquals(Platform.Support.NEWER, Platform.support(true, "9.0", 38));
        assertEquals(Platform.Support.OLDER, Platform.support(true, "8.0", 36));
        assertEquals(Platform.Support.UNKNOWN, Platform.support(true, null, 37));
        assertEquals(Platform.Support.NOT_SAMSUNG, Platform.support(false, "9.0", 37));
    }

    @Test
    public void healthCheckLeadsWithThePlatform() {
        StatusEvaluator.Input in = new StatusEvaluator.Input();
        in.sdk = 37;
        in.oneUiProperty = "90000";
        StatusEvaluator.Verdict verdict = StatusEvaluator.evaluate(in);
        StatusEvaluator.Check first = verdict.checks.get(0);
        assertEquals(StatusEvaluator.Result.PASS, first.result);
        assertTrue(first.title.contains("One UI 9.0"));
        assertTrue(first.detail.contains("Galaxy S23 Ultra"));

        in.oneUiProperty = "100000";
        in.sdk = 38;
        assertEquals(StatusEvaluator.Result.INFO, StatusEvaluator.evaluate(in).checks.get(0).result);
    }
}
