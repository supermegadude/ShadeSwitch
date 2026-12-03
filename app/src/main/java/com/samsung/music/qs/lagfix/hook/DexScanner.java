/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.hook;

import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import com.samsung.music.qs.lagfix.core.ClassContract;
import com.samsung.music.qs.lagfix.core.DexClassNames;
import com.samsung.music.qs.lagfix.core.HookTargets;
import com.samsung.music.qs.lagfix.core.LogBuffer;
import com.samsung.music.qs.lagfix.core.ResolverCache;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Structural fallback for hook targets that no known class name resolves (a One UI 9 build that
 * moved a class). Runs only on that miss, never on the startup path: on a background thread it
 * reads a small cache file, and only if that is stale scans System UI's own APK for classes named
 * like the target, loads them without initialising and keeps the single one that has every member
 * of the target's {@link ClassContract}. The result (found or not) is cached per APK build in
 * System UI's device-protected storage, so the scan runs once per firmware update. Results are
 * delivered on the main looper, where the modules hook them.
 *
 * <p>Testing: {@code adb shell setprop debug.shadeswitch.dexscan force} makes every optimisation
 * target skip its known names at the next System UI start and go through the fallback (cache, then
 * scan); {@code rescan} also ignores the cache; {@code off} disables the fallback.
 */
final class DexScanner {
    static final String PROPERTY = "debug.shadeswitch.dexscan";
    private static final String CACHE_FILE = "shadeswitch-classes.txt";

    private final HookRuntime runtime;
    private final ApplicationInfo app;
    private final ClassLoader loader;
    private final String mode;
    private Handler worker;
    private Map<String, String> resolved; // worker thread only

    DexScanner(HookRuntime runtime, ApplicationInfo app, ClassLoader loader) {
        this.runtime = runtime;
        this.app = app;
        this.loader = loader;
        String value = HookRuntime.systemProperty(PROPERTY);
        this.mode = value == null ? "" : value;
    }

    /** Ignore known names (testing the fallback). */
    boolean forced() {
        return "force".equals(mode) || "rescan".equals(mode);
    }

    boolean enabled() {
        return !"off".equals(mode) && app != null && app.sourceDir != null;
    }

    /** Asynchronously resolves {@code contract}; exactly one callback runs, on the main looper. */
    void resolve(ClassContract contract, Consumer<Class<?>> found, Runnable notFound) {
        if (!enabled()) {
            runtime.mainHandler().post(notFound);
            return;
        }
        worker().post(() -> {
            Class<?> result = null;
            try {
                result = resolveOnWorker(contract);
            } catch (Throwable error) {
                runtime.log(LogBuffer.WARN, "Dex scan for " + contract.simpleName + " failed", error);
            }
            Class<?> type = result;
            runtime.mainHandler().post(type != null ? () -> found.accept(type) : notFound);
        });
    }

    private synchronized Handler worker() {
        if (worker == null) {
            HandlerThread thread = new HandlerThread("ShadeSwitch-resolve", Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        return worker;
    }

    private Class<?> resolveOnWorker(ClassContract contract) {
        if (resolved == null) resolved = "rescan".equals(mode) ? null : readCache();
        // A cache written by an older module build lacks newer contracts: scan again once.
        if (resolved == null || !resolved.containsKey(contract.id)) resolved = scan();
        String name = resolved.get(contract.id);
        if (name == null || name.isEmpty()) return null;
        try {
            Class<?> type = Class.forName(name, false, loader);
            if (contract.matches(type)) return type;
        } catch (Throwable ignored) {
            // cache out of date (should not happen: key covers the APK); fall through
        }
        return null;
    }

    // ---------------------------------------------------------------- scan

    private Map<String, String> scan() {
        long start = System.nanoTime();
        Map<String, List<String>> names = new LinkedHashMap<>();
        for (ClassContract c : HookTargets.CONTRACTS) names.put(c.id, new ArrayList<>());
        int dexFiles = 0;
        int classes = 0;
        for (String path : apkPaths()) {
            try (ZipFile zip = new ZipFile(path)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (!entry.getName().matches("classes\\d*\\.dex")) continue;
                    byte[] dex = readAll(zip, entry);
                    dexFiles++;
                    for (String className : DexClassNames.read(dex, HookTargets.SCAN_DESCRIPTOR_PREFIX)) {
                        classes++;
                        for (ClassContract c : HookTargets.CONTRACTS) {
                            if (c.nameMatches(className)) names.get(c.id).add(className);
                        }
                    }
                }
            } catch (Throwable error) {
                runtime.log(LogBuffer.WARN, "Dex scan could not read " + path, error);
            }
        }
        Map<String, String> result = new LinkedHashMap<>();
        StringBuilder summary = new StringBuilder();
        for (ClassContract c : HookTargets.CONTRACTS) {
            List<Class<?>> loaded = new ArrayList<>();
            for (String n : names.get(c.id)) {
                try {
                    loaded.add(Class.forName(n, false, loader));
                } catch (Throwable ignored) {
                    // not loadable in this process: not a candidate
                }
            }
            Class<?> match = c.unique(loaded);
            result.put(c.id, match == null ? "" : match.getName());
            summary.append("\n  ").append(c.simpleName).append(": ")
                    .append(match == null ? "no unique match (" + loaded.size() + " named candidates)" : match.getName());
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        runtime.log(LogBuffer.INFO, "Dex scan: " + dexFiles + " dex files, " + classes + " System UI classes in "
                + ms + " ms" + (forced() ? " (" + PROPERTY + "=" + mode + ")" : "") + summary, null);
        if (dexFiles > 0) writeCache(result);
        return result;
    }

    private List<String> apkPaths() {
        List<String> paths = new ArrayList<>();
        paths.add(app.sourceDir);
        if (app.splitSourceDirs != null) for (String s : app.splitSourceDirs) if (s != null) paths.add(s);
        return paths;
    }

    private static byte[] readAll(ZipFile zip, ZipEntry entry) throws java.io.IOException {
        int size = entry.getSize() > 0 && entry.getSize() < Integer.MAX_VALUE ? (int) entry.getSize() : 1 << 20;
        ByteArrayOutputStream out = new ByteArrayOutputStream(size);
        byte[] buffer = new byte[64 * 1024];
        try (InputStream in = zip.getInputStream(entry)) {
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- cache

    /** Identifies the scanned build: any OTA or System UI update changes size or mtime. */
    private String cacheKey() {
        StringBuilder key = new StringBuilder();
        for (String path : apkPaths()) {
            File f = new File(path);
            key.append(path).append(':').append(f.length()).append(':').append(f.lastModified()).append(';');
        }
        return key.toString();
    }

    private File cacheFile() {
        String base = app.deviceProtectedDataDir != null ? app.deviceProtectedDataDir : app.dataDir;
        return base == null ? null : new File(new File(base, "cache"), CACHE_FILE);
    }

    private Map<String, String> readCache() {
        try {
            File file = cacheFile();
            if (file == null || !file.isFile()) return null;
            Map<String, String> cached = ResolverCache.read(
                    new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), cacheKey());
            if (cached != null) runtime.log(LogBuffer.INFO, "Dex scan: using cached result for this System UI build " + cached, null);
            return cached;
        } catch (Throwable error) {
            return null;
        }
    }

    private void writeCache(Map<String, String> result) {
        try {
            File file = cacheFile();
            if (file == null) return;
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return;
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(ResolverCache.write(cacheKey(), result).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable error) {
            runtime.log(LogBuffer.DEBUG, "Dex scan: cache not written (" + HookRuntime.describe(error) + ")", null);
        }
    }
}
