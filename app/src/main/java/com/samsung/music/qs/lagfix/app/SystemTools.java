/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import com.samsung.music.qs.lagfix.core.StatusEvaluator;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Layer 6 and 7 tools that run in the app, not in System UI: Good Lock / theming detection (no
 * root), and through su a read-only System UI process check (AOT compiler filter, oom_score_adj,
 * cgroups, overlays, HWUI renderer) plus the AOT compile and its revert. Every root call happens
 * only on an explicit tap, off the main thread; results are kept so the health check can show them
 * without asking for root again.
 */
final class SystemTools {
    private SystemTools() {}

    static final String SYSTEMUI = "com.android.systemui";
    private static final String PREFS = "system_tools";

    /** Packages that change the Quick panel, with labels. Declared in the manifest's queries. */
    static final Map<String, String> CUSTOMIZERS = new LinkedHashMap<>();

    static {
        CUSTOMIZERS.put("com.samsung.android.qstuner", "QuickStar");
        CUSTOMIZERS.put("com.samsung.android.themedesigner", "Theme Park");
        CUSTOMIZERS.put("com.samsung.android.goodlock", "Good Lock");
    }

    /** Last root check. Fields stay null / MIN_VALUE when unknown. */
    static final class State {
        String compilerFilter;
        int oomScoreAdj = Integer.MIN_VALUE;
        String cpuset;
        String cpuCgroup;
        int overlays = -1;
        String renderer;
        int pid = -1;
        long checkedAt;
        String error;

        String format() {
            if (error != null && compilerFilter == null) return "Root check failed: " + error;
            StringBuilder sb = new StringBuilder();
            sb.append("System UI pid ").append(pid).append('\n');
            sb.append("AOT compiler filter: ").append(orUnknown(compilerFilter))
                    .append("speed-profile".equals(compilerFilter) ? "  (Samsung default)" : "")
                    .append("speed".equals(compilerFilter) ? "  (fully compiled)" : "").append('\n');
            sb.append("oom_score_adj: ").append(oomScoreAdj == Integer.MIN_VALUE ? "unknown" : String.valueOf(oomScoreAdj))
                    .append(oomScoreAdj != Integer.MIN_VALUE && oomScoreAdj <= -700 ? "  (persistent, protected)" : "").append('\n');
            sb.append("cpuset: ").append(orUnknown(cpuset)).append(" · cpu cgroup: ").append(orUnknown(cpuCgroup)).append('\n');
            sb.append("Overlays on System UI: ").append(overlays < 0 ? "unknown" : String.valueOf(overlays)).append('\n');
            sb.append("HWUI renderer: ").append(orUnknown(renderer));
            if (checkedAt > 0) sb.append("\nChecked ").append(android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", checkedAt));
            return sb.toString();
        }

        private static String orUnknown(String value) {
            return value == null || value.isEmpty() ? "unknown" : value;
        }
    }

    // ---------------------------------------------------------------- no root

    static List<String> installedCustomizers(Context context) {
        List<String> found = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        for (Map.Entry<String, String> entry : CUSTOMIZERS.entrySet()) {
            try {
                pm.getPackageInfo(entry.getKey(), 0);
                found.add(entry.getValue());
            } catch (PackageManager.NameNotFoundException absent) {
                // not installed
            } catch (Throwable ignored) {
                // package visibility or other failure: treat as unknown
            }
        }
        return found;
    }

    /** debug.hwui.renderer through getprop (readable without root). */
    static String renderer() {
        Result r = run(false, "getprop debug.hwui.renderer", 5);
        return r.ok() ? r.output.trim() : null;
    }

    // ---------------------------------------------------------------- root

    /** Read-only. Blocking; off the main thread. */
    static State check(Context context) {
        String script = "P=$(pidof " + SYSTEMUI + "); echo pid=$P;"
                + " echo oom=$(cat /proc/$P/oom_score_adj);"
                + " echo cpuset=$(cat /proc/$P/cpuset);"
                + " echo cpu=$(grep ':cpu:' /proc/$P/cgroup | cut -d: -f3);"
                + " echo filter=$(dumpsys package " + SYSTEMUI + " | grep -m1 -o 'status=[a-z-]*' | cut -d= -f2);"
                + " echo overlays=$(cmd overlay list | awk '/^" + SYSTEMUI.replace(".", "\\.") + "$/{f=1;next} /^$/{f=0} f && /^\\[x\\]/{n++} END{print n+0}');"
                + " echo renderer=$(getprop debug.hwui.renderer)";
        Result r = run(true, script, 20);
        State state = new State();
        state.checkedAt = System.currentTimeMillis();
        if (!r.ok()) {
            state.error = r.error();
            return state;
        }
        for (String line : r.output.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            switch (key) {
                case "pid" -> state.pid = parse(value, -1);
                case "oom" -> state.oomScoreAdj = parse(value, Integer.MIN_VALUE);
                case "cpuset" -> state.cpuset = value;
                case "cpu" -> state.cpuCgroup = value;
                case "filter" -> state.compilerFilter = value.isEmpty() ? null : value;
                case "overlays" -> state.overlays = parse(value, -1);
                case "renderer" -> state.renderer = value;
                default -> { }
            }
        }
        save(context, state);
        return state;
    }

    /**
     * {@code speed}: compile System UI fully ahead of time. Otherwise revert to Samsung's default
     * (speed-profile, compiled from usage profiles). Takes effect after System UI restarts.
     * Blocking (can take a minute); off the main thread. @return null on success, else a reason.
     */
    static String compile(boolean speed) {
        String filter = speed ? "speed" : "speed-profile";
        Result r = run(true, "cmd package compile -m " + filter + " -f " + SYSTEMUI, 300);
        if (!r.ok()) return r.error();
        return r.output.contains("Success") || r.output.trim().isEmpty() ? null : r.output.trim();
    }

    // ---------------------------------------------------------------- persistence

    private static void save(Context context, State s) {
        prefs(context).edit()
                .putString("filter", s.compilerFilter)
                .putInt("oom", s.oomScoreAdj)
                .putString("cpuset", s.cpuset)
                .putString("cpu", s.cpuCgroup)
                .putInt("overlays", s.overlays)
                .putString("renderer", s.renderer)
                .putInt("pid", s.pid)
                .putLong("at", s.checkedAt)
                .apply();
    }

    static State load(Context context) {
        SharedPreferences p = prefs(context);
        if (p.getLong("at", 0) == 0) return null;
        State s = new State();
        s.compilerFilter = p.getString("filter", null);
        s.oomScoreAdj = p.getInt("oom", Integer.MIN_VALUE);
        s.cpuset = p.getString("cpuset", null);
        s.cpuCgroup = p.getString("cpu", null);
        s.overlays = p.getInt("overlays", -1);
        s.renderer = p.getString("renderer", null);
        s.pid = p.getInt("pid", -1);
        s.checkedAt = p.getLong("at", 0);
        return s;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Adds Layer 6 / 7 facts to a health check input. */
    static void fill(StatusEvaluator.Input in, Context context) {
        in.samsungCustomizers = installedCustomizers(context);
        State s = load(context);
        if (s == null) return;
        in.compilerFilter = s.compilerFilter;
        in.oomScoreAdj = s.oomScoreAdj;
        in.systemUiOverlays = s.overlays;
        in.rootCheckAgeMillis = Math.max(0, System.currentTimeMillis() - s.checkedAt);
    }

    // ---------------------------------------------------------------- process

    private static final class Result {
        int exit = -1;
        String output = "";
        String failure;

        boolean ok() {
            return failure == null && exit == 0;
        }

        String error() {
            if (failure != null) return failure;
            String text = output.trim();
            return "exit " + exit + (text.isEmpty() ? "" : ": " + (text.length() > 200 ? text.substring(0, 200) : text));
        }
    }

    private static Result run(boolean root, String command, int timeoutSeconds) {
        Result result = new Result();
        Process process = null;
        try {
            ProcessBuilder builder = root ? new ProcessBuilder("su", "-c", command) : new ProcessBuilder("sh", "-c", command);
            process = builder.redirectErrorStream(true).start();
            Process running = process;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> copy(running.getInputStream(), out), "ShadeSwitch-shell");
            reader.start();
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                result.failure = root ? "root request timed out (was it approved?)" : "timed out";
                return result;
            }
            reader.join(2_000);
            result.exit = process.exitValue();
            synchronized (out) {
                result.output = new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (java.io.IOException noShell) {
            result.failure = root ? "root (su) not available" : "shell not available";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            result.failure = "interrupted";
        } finally {
            if (process != null) process.destroy();
        }
        return result;
    }

    private static void copy(InputStream in, ByteArrayOutputStream out) {
        byte[] buffer = new byte[4096];
        try (in) {
            for (int n; (n = in.read(buffer)) > 0; ) {
                synchronized (out) {
                    out.write(buffer, 0, n);
                }
            }
        } catch (Throwable ignored) {
            // process ended
        }
    }

    private static int parse(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
