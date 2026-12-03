/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class LogBufferTest {
    @Test
    public void boundedAndOrdered() {
        LogBuffer buffer = new LogBuffer(3);
        for (int i = 0; i < 5; i++) buffer.add(0, LogBuffer.INFO, "line " + i);
        List<String> lines = buffer.snapshot();
        assertEquals(3, lines.size());
        assertTrue(lines.get(0).endsWith("I line 2"));
        assertTrue(lines.get(2).endsWith("I line 4"));
    }

    @Test
    public void levelCharacters() {
        assertEquals('D', LogBuffer.levelChar(LogBuffer.DEBUG));
        assertEquals('W', LogBuffer.levelChar(LogBuffer.WARN));
        assertEquals('E', LogBuffer.levelChar(LogBuffer.ERROR));
        assertEquals('V', LogBuffer.levelChar(99));
    }

    @Test
    public void clearEmpties() {
        LogBuffer buffer = new LogBuffer(2);
        buffer.add(0, LogBuffer.ERROR, "x");
        buffer.clear();
        assertEquals(0, buffer.size());
    }
}
