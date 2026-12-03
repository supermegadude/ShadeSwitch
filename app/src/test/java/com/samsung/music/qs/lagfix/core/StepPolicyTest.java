/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StepPolicyTest {
    @Test
    public void raisesStockStepToMinimum() {
        assertEquals(10, StepPolicy.target(2, 10, true));
        assertEquals(8, StepPolicy.target(2, 8, true));
    }

    @Test
    public void preservesHigherOriginal() {
        assertEquals(12, StepPolicy.target(12, 10, true));
    }

    @Test
    public void disabledRestoresOriginal() {
        assertEquals(2, StepPolicy.target(2, 10, false));
        assertEquals(12, StepPolicy.target(12, 10, false));
    }

    @Test
    public void nonPositiveMinimumIsNoOp() {
        assertEquals(2, StepPolicy.target(2, 0, true));
        assertEquals(2, StepPolicy.target(2, -3, true));
    }
}
