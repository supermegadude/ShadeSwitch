/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import android.content.pm.ApplicationInfo;
import io.github.libxposed.api.XposedInterface;

/** Installs every module independently. Public entry for {@code SamsungMusicWavesHook}. */
public final class Modules {
    private Modules() {}

    public static void install(XposedInterface module, HookRuntime runtime, ClassLoader loader, ApplicationInfo app) {
        runtime.scanner = new DexScanner(runtime, app, loader);
        ContextCapture.install(module, runtime);
        MediaWaveModule wave = new MediaWaveModule(module, runtime);
        wave.installGuarded(loader);
        new BlurModule(module, runtime).installGuarded(loader);
        new MediaColorsModule(module, runtime).installGuarded(loader);
        new WaveRateModule(module, runtime).installGuarded(loader);
        new AnimationModule(module, runtime).installGuarded(loader);
        new LandscapeModule(module, runtime).installGuarded(loader);
        // Last: reuses the wave draw methods resolved above.
        new ProbeModule(module, runtime, wave).installGuarded(loader);
    }
}
