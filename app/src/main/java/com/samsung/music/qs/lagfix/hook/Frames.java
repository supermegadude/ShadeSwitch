/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import android.annotation.SuppressLint;
import android.view.Choreographer;
import java.lang.reflect.Method;

/** Display frame interval from the main thread's Choreographer (adaptive refresh aware). */
final class Frames {
    private Frames() {}

    private static Method intervalMethod;
    private static boolean resolved;

    /**
     * Main thread only. {@code Choreographer#getFrameIntervalNanos} is hidden; System UI is a
     * platform app, so reflection is allowed there. Returns -1 if unavailable.
     */
    @SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi"})
    static long intervalNanos() {
        if (!resolved) {
            resolved = true;
            try {
                intervalMethod = Choreographer.class.getDeclaredMethod("getFrameIntervalNanos");
                intervalMethod.setAccessible(true);
            } catch (Throwable unavailable) {
                intervalMethod = null;
            }
        }
        if (intervalMethod == null) return -1;
        try {
            Object value = intervalMethod.invoke(Choreographer.getInstance());
            return value instanceof Long nanos ? nanos : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }
}
