/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

/**
 * Which One UI / Android combination this phone runs, compared with what the hook targets were
 * verified on. One UI comes from {@code ro.build.version.oneui} (e.g. 90000 = 9.0) or, when that is
 * absent, Samsung's {@code Build.VERSION.SEM_PLATFORM_INT} (One UI = (value − 90000) / 10000, e.g.
 * 180000 = 9.0). The verdict is informational: whether a hook works is decided per hook by the
 * Hook Inspector, never by the version number.
 */
public final class Platform {
    private Platform() {}

    /** The release every hook target was verified against (S23 Ultra, S918U1UEU8GZIF). */
    public static final int VERIFIED_ONE_UI_MAJOR = 9;
    public static final int VERIFIED_SDK = 37;

    public enum Support { VERIFIED, NEWER, OLDER, NOT_SAMSUNG, UNKNOWN }

    /** "9.0" from SEM_PLATFORM_INT, or null when implausible. */
    public static String oneUiFromSemPlatform(int sem) {
        if (sem < 100000 || sem > 999999) return null;
        int value = sem - 90000;
        return (value / 10000) + "." + (value / 100) % 100;
    }

    /** One UI "major.minor" from the property, else from SEM_PLATFORM_INT; null if neither is usable. */
    public static String oneUi(String property, int semPlatformInt) {
        String fromProperty = OneUiVersion.fromProperty(property);
        return fromProperty != null ? fromProperty : oneUiFromSemPlatform(semPlatformInt);
    }

    public static Support support(boolean samsung, String oneUi, int sdk) {
        if (!samsung) return Support.NOT_SAMSUNG;
        int major = majorOf(oneUi);
        if (major < 0 || sdk <= 0) return Support.UNKNOWN;
        if (major == VERIFIED_ONE_UI_MAJOR && sdk == VERIFIED_SDK) return Support.VERIFIED;
        if (major > VERIFIED_ONE_UI_MAJOR || sdk > VERIFIED_SDK) return Support.NEWER;
        return Support.OLDER;
    }

    /** Title and detail for the health check. */
    public static String[] describe(Support support, String oneUi, int sdk) {
        String platform = "One UI " + (oneUi == null ? "?" : oneUi) + " · Android API " + (sdk > 0 ? sdk : "?");
        return switch (support) {
            case VERIFIED -> new String[] {"Supported platform: " + platform,
                    "Hook targets verified against One UI 9 System UI (tested on a Galaxy S23 Ultra). Other One UI 9 "
                            + "models use the same System UI classes; anything renamed is found by structure or skipped."};
            case NEWER -> new String[] {"Newer than tested: " + platform,
                    "Verified on One UI 9 / API 37. Hooks resolve by name or by structure, and anything not found "
                            + "is skipped. Check the hooks below, and please report your results."};
            case OLDER -> new String[] {"Older than tested: " + platform,
                    "Verified on One UI 9 / API 37. Some targets may not exist on this build and are skipped."};
            case NOT_SAMSUNG -> new String[] {"Not a Samsung device",
                    "The hook targets are Samsung System UI classes; nothing will attach here."};
            case UNKNOWN -> new String[] {"Platform unknown: " + platform,
                    "One UI version not reported yet (System UI reports it after the module loads)."};
        };
    }

    private static int majorOf(String oneUi) {
        if (oneUi == null) return -1;
        int dot = oneUi.indexOf('.');
        try {
            return Integer.parseInt(dot < 0 ? oneUi : oneUi.substring(0, dot));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
