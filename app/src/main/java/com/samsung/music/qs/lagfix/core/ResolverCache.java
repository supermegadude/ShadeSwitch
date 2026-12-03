/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Result of a structural dex scan, stored in System UI's device-protected cache so the scan runs
 * once per System UI build. Text format: first line {@code shadeswitch-resolver 1 <key>}, then
 * {@code contractId=className} (empty value = scanned, no unique match). The key identifies the
 * scanned APK files (path, size, mtime); any change means a new scan.
 */
public final class ResolverCache {
    private ResolverCache() {}

    static final String HEADER = "shadeswitch-resolver 1 ";

    public static String write(String key, Map<String, String> resolved) {
        StringBuilder out = new StringBuilder(HEADER).append(clean(key)).append('\n');
        for (Map.Entry<String, String> e : resolved.entrySet()) {
            out.append(clean(e.getKey())).append('=').append(e.getValue() == null ? "" : clean(e.getValue())).append('\n');
        }
        return out.toString();
    }

    /** Entries if {@code text} was written for {@code key}; null if missing, stale or malformed. */
    public static Map<String, String> read(String text, String key) {
        if (text == null) return null;
        String[] lines = text.split("\n");
        if (lines.length == 0 || !lines[0].equals(HEADER + clean(key))) return null;
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int eq = lines[i].indexOf('=');
            if (eq <= 0) continue;
            out.put(lines[i].substring(0, eq), lines[i].substring(eq + 1));
        }
        return out;
    }

    private static String clean(String s) {
        return s.replace('\n', ' ').replace('\r', ' ');
    }
}
