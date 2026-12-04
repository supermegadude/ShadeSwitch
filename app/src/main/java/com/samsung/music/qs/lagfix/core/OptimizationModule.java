/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.List;
import java.util.Locale;

/**
 * Metadata for one item of the eight-layer audit: an optimisation, a measurement, a root tool, a
 * status readout, or something researched and deliberately not offered (with the reason). The
 * catalogue ({@link OptimizationCatalog}) drives the Advanced screen, search, "Reset category" and
 * the docs. Hooks themselves live in {@code hook/}; this class only describes them.
 */
public final class OptimizationModule {
    /** The eight layers of the audit, in display order. */
    public enum Layer {
        MEDIA("1", "Media player", "Wave animation, album art, colour extraction"),
        BLUR("2", "Blur and compositing", "Panel window blur, SurfaceFlinger"),
        TILES("3", "Tiles and binder", "Tile state refresh, TileService binding"),
        VIEWS("4", "View hierarchy", "Layout passes, display lists, layers"),
        ANIMATION("5", "Animation", "View (ValueAnimator) and Compose animation timing"),
        SAMSUNG("6", "Samsung and Good Lock", "QuickStar, Theme Park, dynamic colour"),
        SYSTEM("7", "System UI process (root)", "AOT compilation, priority, memory, HWUI"),
        LANDSCAPE("8", "Landscape & video", "The first pull-down after a rotation, full-screen video");

        public final String number;
        public final String title;
        public final String scope;

        Layer(String number, String title, String scope) {
            this.number = number;
            this.title = title;
            this.scope = scope;
        }

        public String heading() {
            return "Layer " + number + " · " + title;
        }
    }

    public enum Kind {
        /** Changes System UI behaviour; has a switch or slider. */
        OPTIMIZATION("Optimisation"),
        /** Measures only (profiling probes). */
        MEASUREMENT("Measurement"),
        /** Root action run from the app, with a revert. */
        ROOT_TOOL("Root tool"),
        /** Read-only status in the health check or Inspector. */
        STATUS("Status"),
        /** Researched; not offered, with the reason. */
        NOT_OFFERED("Not offered");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    public enum Impact {
        HIGH("High"), MEDIUM("Medium"), SUBTLE("Subtle"), NONE("None");

        public final String label;

        Impact(String label) {
            this.label = label;
        }
    }

    public enum Tradeoff {
        NONE("None"), MINIMAL("Minimal"), NOTICEABLE("Noticeable");

        public final String label;

        Tradeoff(String label) {
            this.label = label;
        }
    }

    public final String id;
    public final Layer layer;
    public final Kind kind;
    public final String title;
    /** One or two sentences for everyone. */
    public final String plainDescription;
    /** Classes, methods, mechanism and caveats. */
    public final String technicalDetails;
    /** What was measured on the S23 Ultra, or why it was not offered. */
    public final String evidence;
    public final Impact impactRating;
    public final Tradeoff visualTradeoff;
    public final boolean requiresRootOrShizuku;
    /** {@link ModuleConfig} keys this item owns ("Reset category" restores them). */
    public final List<String> configKeys;
    /** Hook ids from {@link HookTargets} that implement or measure it. */
    public final List<String> hookIds;

    OptimizationModule(String id, Layer layer, Kind kind, String title, String plainDescription,
                       String technicalDetails, String evidence, Impact impactRating, Tradeoff visualTradeoff,
                       boolean requiresRootOrShizuku, List<String> configKeys, List<String> hookIds) {
        this.id = id;
        this.layer = layer;
        this.kind = kind;
        this.title = title;
        this.plainDescription = plainDescription;
        this.technicalDetails = technicalDetails;
        this.evidence = evidence;
        this.impactRating = impactRating;
        this.visualTradeoff = visualTradeoff;
        this.requiresRootOrShizuku = requiresRootOrShizuku;
        this.configKeys = List.copyOf(configKeys);
        this.hookIds = List.copyOf(hookIds);
    }

    /** "Optimisation · Impact Medium · Visual Minimal · Root". */
    public String badges() {
        StringBuilder sb = new StringBuilder(kind.label);
        if (kind == Kind.OPTIMIZATION || kind == Kind.ROOT_TOOL) {
            sb.append(" · Impact ").append(impactRating.label).append(" · Visual change ").append(visualTradeoff.label);
        }
        if (requiresRootOrShizuku) sb.append(" · Needs root");
        return sb.toString();
    }

    /** Case-insensitive match against everything a user might search for. */
    public boolean matches(String query) {
        if (query == null || query.isBlank()) return true;
        String haystack = String.join("\n", id, layer.title, layer.scope, kind.label, title, plainDescription,
                technicalDetails, evidence, String.join(" ", configKeys), String.join(" ", hookIds)).toLowerCase(Locale.ROOT);
        for (String word : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (!haystack.contains(word)) return false;
        }
        return true;
    }
}
