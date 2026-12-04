/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the facts the app can observe (framework service, scope, running targets, the last report
 * from SystemUI, an optional ping round trip) into a verdict with a checklist. Pure, so every
 * branch is unit-tested. Used for the status banner and for the Quick Health Check.
 */
public final class StatusEvaluator {
    private StatusEvaluator() {}

    public enum Result { PASS, WARN, FAIL, INFO }

    /** Banner states. RESTART_REQUIRED: the fix is to restart System UI (or reboot). */
    public enum Level { ACTIVE, PARTIAL, RESTART_REQUIRED, INACTIVE }

    public static final class Check {
        public final Result result;
        public final String title;
        public final String detail;
        /** Restarting System UI is expected to clear this check. */
        public final boolean restartFixes;

        Check(Result result, String title, String detail) {
            this(result, title, detail, false);
        }

        Check(Result result, String title, String detail, boolean restartFixes) {
            this.result = result;
            this.title = title;
            this.detail = detail;
            this.restartFixes = restartFixes;
        }

        @Override
        public String toString() {
            String mark = switch (result) {
                case PASS -> "✓";
                case WARN -> "!";
                case FAIL -> "✗";
                case INFO -> "•";
            };
            return mark + " " + title + (detail == null || detail.isEmpty() ? "" : " — " + detail);
        }
    }

    public static final class HookInfo {
        public final String status;
        public final long hits;
        public final long errors;
        public final String detail;

        public HookInfo(String status, long hits, long errors, String detail) {
            this.status = status;
            this.hits = hits;
            this.errors = errors;
            this.detail = detail;
        }
    }

    /** Everything the evaluator needs. Unknown values stay null / -1. */
    public static final class Input {
        public boolean serviceBound;
        public String frameworkName;
        public String frameworkVersion;
        public int apiVersion = -1;
        public List<String> scope;
        public boolean runningTargetsSupported;
        /** HookedTarget.State name for the SystemUI process, or null if it isn't hooked. */
        public String systemUiTargetState;
        public int systemUiTargetPid = -1;
        public boolean reportPresent;
        public int reportPid = -1;
        public int reportProtocol = -1;
        public long reportAgeMillis = -1;
        /** versionCode of the module build running in System UI / installed in the app. */
        public int reportModuleVersion = -1;
        public int appModuleVersion = -1;
        public String reportConfigSource;
        /** Config System UI echoed back (key → value), or null. */
        public Map<String, ?> reportConfig;
        public final Map<String, HookInfo> hooks = new LinkedHashMap<>();
        public ModuleConfig config = ModuleConfig.DEFAULTS;
        /** Health check only: whether a ping was attempted, and its round trip (-1 = no reply). */
        public boolean pingAttempted;
        public long pingRoundTripMs = -1;
        public long pingTimeoutMs = 6_000;
        /** Platform (from the app process and System UI's report). */
        public boolean samsung = true;
        public int sdk = -1;
        public String oneUiProperty;
        public int semPlatformInt = -1;
        /** Layer 6: Good Lock / theming packages installed (labels). */
        public List<String> samsungCustomizers = new ArrayList<>();
        /** Layer 7 (root, from the app's last check): null when never checked. */
        public String compilerFilter;
        public int oomScoreAdj = Integer.MIN_VALUE;
        public int systemUiOverlays = -1;
        public long rootCheckAgeMillis = -1;
    }

    public static final class Verdict {
        public final Level level;
        public final String headline;
        public final List<Check> checks;

        Verdict(Level level, String headline, List<Check> checks) {
            this.level = level;
            this.headline = headline;
            this.checks = checks;
        }

        public String format() {
            StringBuilder sb = new StringBuilder(headline);
            for (Check check : checks) sb.append('\n').append(check);
            return sb.toString();
        }

        public int count(Result result) {
            int n = 0;
            for (Check check : checks) if (check.result == result) n++;
            return n;
        }
    }

    public static Verdict evaluate(Input in) {
        List<Check> checks = new ArrayList<>();
        ModuleConfig config = in.config == null ? ModuleConfig.DEFAULTS : in.config;

        // 0. Platform: informational. Whether hooks work is decided per hook below.
        String oneUi = Platform.oneUi(in.oneUiProperty, in.semPlatformInt);
        Platform.Support support = Platform.support(in.samsung, oneUi, in.sdk);
        String[] platform = Platform.describe(support, oneUi, in.sdk);
        checks.add(new Check(support == Platform.Support.VERIFIED ? Result.PASS : Result.INFO, platform[0], platform[1]));

        // 1. Framework binder (only delivered when the module is enabled in LSPosed).
        if (in.serviceBound) {
            String name = in.frameworkName == null ? "Xposed framework" : in.frameworkName;
            String version = in.frameworkVersion == null ? "" : " " + in.frameworkVersion;
            if (in.apiVersion >= 0 && in.apiVersion < 102) {
                checks.add(new Check(Result.WARN, "Framework connected", name + version
                        + " reports API " + in.apiVersion + "; this module targets API 102"));
            } else {
                checks.add(new Check(Result.PASS, "Framework connected",
                        name + version + (in.apiVersion > 0 ? " (API " + in.apiVersion + ")" : "")));
            }
        } else if (in.reportPresent) {
            checks.add(new Check(Result.WARN, "Framework service unavailable",
                    "No libxposed service binder in the app; status below comes from System UI's own report"));
        } else {
            checks.add(new Check(Result.FAIL, "Module not active",
                    "Enable it in LSPosed (libxposed API 102 implementation), scope System UI, then reboot"));
        }

        // 2. Scope.
        boolean scoped = in.scope == null || in.scope.contains(Contract.SYSTEMUI);
        if (in.scope != null) {
            if (scoped) {
                checks.add(new Check(Result.PASS, "Scoped to System UI", Contract.SYSTEMUI));
            } else {
                checks.add(new Check(Result.FAIL, "System UI not in scope",
                        "Add com.android.systemui to the module scope in LSPosed, then restart System UI"));
            }
        }

        // 3. Loaded into the running SystemUI process.
        if (in.serviceBound && in.runningTargetsSupported && scoped) {
            if (in.systemUiTargetState == null) {
                checks.add(new Check(Result.FAIL, "Not loaded in System UI",
                        "System UI started before the module was enabled; restart System UI", true));
            } else {
                switch (in.systemUiTargetState) {
                    case "UP_TO_DATE" -> checks.add(new Check(Result.PASS, "Loaded in System UI",
                            "pid " + in.systemUiTargetPid));
                    case "STALE" -> checks.add(new Check(Result.WARN, "System UI runs an older build",
                            "The module was updated after System UI started; restart System UI", true));
                    case "RELOADING" -> checks.add(new Check(Result.WARN, "Reloading", "Hot reload in progress"));
                    case "FAILED" -> checks.add(new Check(Result.FAIL, "Load failed in System UI",
                            "See the LSPosed log for the exception"));
                    default -> checks.add(new Check(Result.INFO, "System UI state", in.systemUiTargetState));
                }
            }
        }

        // 4. Report from inside SystemUI.
        if (!in.reportPresent) {
            checks.add(new Check(Result.FAIL, "No report from System UI",
                    "The hook has not checked in yet. Refresh; if it stays empty, restart System UI", true));
        } else {
            if (in.reportProtocol != Contract.REPORT_PROTOCOL) {
                checks.add(new Check(Result.WARN, "Report format mismatch",
                        "System UI runs a different module build (protocol " + in.reportProtocol + "); restart System UI", true));
            } else if (in.reportModuleVersion > 0 && in.appModuleVersion > 0
                    && in.reportModuleVersion != in.appModuleVersion) {
                checks.add(new Check(Result.WARN, "System UI runs module build " + in.reportModuleVersion,
                        "The app is build " + in.appModuleVersion + "; restart System UI to load it", true));
            }
            if (in.systemUiTargetPid > 0 && in.reportPid > 0 && in.systemUiTargetPid != in.reportPid) {
                checks.add(new Check(Result.WARN, "Report is stale",
                        "Last report came from an earlier System UI process (pid " + in.reportPid + "); refresh"));
            } else {
                checks.add(new Check(Result.PASS, "System UI reported in", age(in.reportAgeMillis)));
            }
            if (in.reportConfigSource != null && in.reportConfigSource.startsWith("defaults")) {
                checks.add(new Check(Result.WARN, "System UI can't read settings",
                        "Using built-in defaults (" + in.reportConfigSource + ")", true));
            }
        }

        // 5. Health check: ping round trip and settings echo.
        if (in.pingAttempted) {
            if (in.pingRoundTripMs >= 0) {
                checks.add(new Check(Result.PASS, "Live link to System UI",
                        "Settings → System UI → app round trip in " + in.pingRoundTripMs + " ms"));
                if (in.reportConfig != null) {
                    ModuleConfig echoed = ModuleConfig.from(in.reportConfig);
                    if (echoed.withNonces(0, 0).equals(config.withNonces(0, 0))) {
                        checks.add(new Check(Result.PASS, "System UI uses the current settings", Presets.title(Presets.match(config))));
                    } else {
                        checks.add(new Check(Result.WARN, "System UI settings differ from the app",
                                "System UI: " + echoed + "\nApp: " + config));
                    }
                }
            } else if (!in.serviceBound) {
                checks.add(new Check(Result.FAIL, "Live link to System UI", "Not sent: LSPosed service not connected"));
            } else {
                checks.add(new Check(Result.FAIL, "Live link to System UI",
                        "No reply within " + in.pingTimeoutMs / 1000 + " s; restart System UI", true));
            }
        }

        // 6. Modules, only meaningful with a report.
        if (in.reportPresent) moduleChecks(in, config, checks);

        // 7. Samsung customisation and the System UI process (informational).
        if (in.samsungCustomizers != null && !in.samsungCustomizers.isEmpty()) {
            checks.add(new Check(Result.INFO, "L6 Panel customisers installed", String.join(", ", in.samsungCustomizers)
                    + "; they change the panel too, so compare benchmarks with the same QuickStar / theme settings"));
        }
        systemChecks(in, checks);

        if (!config.enabled) {
            checks.add(new Check(Result.INFO, "Optimisations off (Stock)", "Hooks stay loaded; Samsung's values are in use"));
        }

        Level level = level(checks);
        String headline = switch (level) {
            case ACTIVE -> config.enabled
                    ? "Active: " + Presets.title(Presets.match(config)) + " is running in System UI"
                    : "Active: loaded, optimisations off (Stock)";
            case PARTIAL -> "Partially active: check the warnings";
            case RESTART_REQUIRED -> "System UI restart required";
            case INACTIVE -> "Not active";
        };
        return new Verdict(level, headline, checks);
    }

    private static void moduleChecks(Input in, ModuleConfig config, List<Check> checks) {
        int attachedOptimizations = 0;
        long errors = 0;
        for (Map.Entry<String, HookInfo> entry : in.hooks.entrySet()) errors += entry.getValue().errors;
        for (String id : HookTargets.OPTIMIZATION_HOOKS) {
            HookInfo hook = in.hooks.get(id);
            if (hook != null && Contract.STATUS_ATTACHED.equals(hook.status)) attachedOptimizations++;
        }
        if (attachedOptimizations == 0) {
            checks.add(new Check(Result.FAIL, "No hook targets found",
                    "This System UI build has none of the known targets; see the Hook Inspector"));
        } else {
            module(in, checks, "L1 Media wave sampling", config.mediaWaveActive(), config.enabled && config.mediaWave,
                    HookTargets.WAVE_HOOKS);
            module(in, checks, "L1 Media wave frame rate", config.waveFpsActive(), config.waveFpsActive(),
                    HookTargets.WAVE_RATE_HOOKS, "only One UI 9's colourful wave has a per-frame loop; nothing to cap here");
            module(in, checks, "L1 Album-art colour cache", config.mediaColorsActive(), config.enabled && config.mediaColors,
                    List.of(HookTargets.MEDIA_COLOR_CACHE));
            module(in, checks, "L2 Panel blur radius", config.blurActive(), config.enabled && config.blur,
                    List.of(HookTargets.BLUR_RADIUS));
            module(in, checks, "L5 Animation timing", config.animScaleActive(), config.animScaleActive(),
                    HookTargets.ANIM_HOOKS);
            module(in, checks, "L8 QuickStar tile image cache", config.tileImagesActive(), config.tileImagesActive(),
                    List.of(HookTargets.TILE_IMAGE_CACHE), "this build has no QuickStar tile image method; nothing to cache");
            long waveHits = 0;
            for (String id : HookTargets.WAVE_HOOKS) {
                HookInfo hook = in.hooks.get(id);
                if (hook != null && Contract.STATUS_ATTACHED.equals(hook.status)) waveHits += hook.hits;
            }
            if (config.mediaWaveActive()) {
                if (waveHits > 0) {
                    checks.add(new Check(Result.PASS, "Intercepting calls", waveHits + " media wave calls intercepted"));
                } else {
                    checks.add(new Check(Result.INFO, "Waiting for a media player",
                            "Play media and open Quick Settings to exercise the wave hooks"));
                }
            }
        }
        // Layer 3 and 4 are measured, not changed.
        checks.add(new Check(Result.INFO, "L3 Tiles / L4 view hierarchy: measured only",
                config.profiling ? "profiling on: see Method timings and the Hook Inspector"
                        : "switch profiling on to time tile refresh, tile binding and shade layout"));
        if (errors > 0) {
            checks.add(new Check(Result.WARN, "Interceptor errors", errors + " caught and passed through to stock; see Logs"));
        }
    }

    private static void systemChecks(Input in, List<Check> checks) {
        if (in.compilerFilter == null && in.oomScoreAdj == Integer.MIN_VALUE) {
            checks.add(new Check(Result.INFO, "L7 System UI process: not checked",
                    "Advanced → Layer 7 → Check (needs root) shows AOT state and memory protection"));
            return;
        }
        String when = in.rootCheckAgeMillis >= 0 ? " (checked " + age(in.rootCheckAgeMillis) + ")" : "";
        if (in.compilerFilter != null) {
            String meaning = switch (in.compilerFilter) {
                case "speed" -> "fully compiled ahead of time (ShadeSwitch AOT tool or manual)";
                case "speed-profile" -> "Samsung default: hot code compiled from usage profiles";
                case "everything" -> "fully compiled";
                case "verify", "quicken" -> "mostly interpreted / JIT; run the AOT tool or let the phone idle-charge";
                default -> "";
            };
            checks.add(new Check(Result.INFO, "L7 System UI AOT: " + in.compilerFilter, meaning + when));
        }
        if (in.oomScoreAdj != Integer.MIN_VALUE) {
            if (in.oomScoreAdj <= -700) {
                checks.add(new Check(Result.PASS, "L7 Low-memory protection",
                        "persistent (oom_score_adj " + in.oomScoreAdj + "); Android won't kill System UI under memory pressure"));
            } else {
                checks.add(new Check(Result.WARN, "L7 Low-memory protection",
                        "oom_score_adj " + in.oomScoreAdj + ": System UI is not marked persistent" + when));
            }
        }
        if (in.systemUiOverlays >= 0) {
            checks.add(new Check(Result.INFO, "L6 Overlays on System UI", in.systemUiOverlays + " enabled (themes, Good Lock, Samsung)"));
        }
    }

    private static void module(Input in, List<Check> checks, String name, boolean active, boolean requested, List<String> ids) {
        module(in, checks, name, active, requested, ids, null);
    }

    /** {@code absentIsNormal}: when set, a build without these hooks is information, not a warning. */
    private static void module(Input in, List<Check> checks, String name, boolean active, boolean requested,
                               List<String> ids, String absentIsNormal) {
        List<String> attached = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        for (String id : ids) {
            HookInfo hook = in.hooks.get(id);
            String status = hook == null || hook.status == null ? "" : hook.status;
            switch (status) {
                case Contract.STATUS_ATTACHED -> attached.add(id);
                case Contract.STATUS_FAILED -> failed.add(HookTargets.label(id));
                default -> missing.add(HookTargets.label(id));
            }
        }
        if (!requested) {
            checks.add(new Check(Result.INFO, name + ": off",
                    attached.isEmpty() ? "not available on this build" : "hook ready; switch on in Advanced or pick a preset"));
            return;
        }
        if (!failed.isEmpty()) {
            checks.add(new Check(Result.WARN, name + ": hook failed", String.join(", ", failed)));
        }
        if (attached.isEmpty() && absentIsNormal != null && failed.isEmpty()) {
            checks.add(new Check(Result.INFO, name + ": not on this build", absentIsNormal));
            return;
        }
        if (attached.isEmpty()) {
            checks.add(new Check(Result.WARN, name + ": not available on this build",
                    missing.isEmpty() ? "" : "missing " + String.join(", ", missing)));
            return;
        }
        String detail = attached.size() + "/" + ids.size() + " hooks attached";
        if (!missing.isEmpty()) detail += "; not on this build: " + String.join(", ", missing);
        if (!active) detail += " (no effect at the current setting)";
        checks.add(new Check(Result.PASS, name, detail));
    }

    static Level level(List<Check> checks) {
        boolean hardFail = false;
        boolean restart = false;
        boolean warn = false;
        for (Check check : checks) {
            if (check.restartFixes && (check.result == Result.FAIL || check.result == Result.WARN)) restart = true;
            else if (check.result == Result.FAIL) hardFail = true;
            else if (check.result == Result.WARN) warn = true;
        }
        if (hardFail) return Level.INACTIVE;
        if (restart) return Level.RESTART_REQUIRED;
        if (warn) return Level.PARTIAL;
        return Level.ACTIVE;
    }

    static String age(long millis) {
        if (millis < 0) return "";
        if (millis < 2_000) return "just now";
        if (millis < 120_000) return (millis / 1000) + " s ago";
        if (millis < 7_200_000) return (millis / 60_000) + " min ago";
        return (millis / 3_600_000) + " h ago";
    }
}
