/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the names of the classes defined in a DEX file, without loading or parsing anything else.
 * Used only by the structural fallback when a hook target is not found under any known name.
 * Format: https://source.android.com/docs/core/runtime/dex-format (header, string_ids, type_ids,
 * class_defs). Malformed input returns what could be read and never throws.
 */
public final class DexClassNames {
    private DexClassNames() {}

    private static final int STRING_IDS_SIZE = 0x38;
    private static final int TYPE_IDS_SIZE = 0x40;
    private static final int CLASS_DEFS_SIZE = 0x60;
    private static final int CLASS_DEF_ITEM = 32;

    /**
     * Binary class names ({@code com.example.Outer$Inner}) of classes defined in {@code dex} whose
     * descriptor starts with {@code descriptorPrefix} (e.g. {@code "Lcom/android/systemui/"}; empty = all).
     */
    public static List<String> read(byte[] dex, String descriptorPrefix) {
        List<String> names = new ArrayList<>();
        if (dex == null || dex.length < 0x70 || dex[0] != 'd' || dex[1] != 'e' || dex[2] != 'x') return names;
        try {
            int stringIdsSize = u32(dex, STRING_IDS_SIZE);
            int stringIdsOff = u32(dex, STRING_IDS_SIZE + 4);
            int typeIdsSize = u32(dex, TYPE_IDS_SIZE);
            int typeIdsOff = u32(dex, TYPE_IDS_SIZE + 4);
            int classDefsSize = u32(dex, CLASS_DEFS_SIZE);
            int classDefsOff = u32(dex, CLASS_DEFS_SIZE + 4);
            byte[] prefix = descriptorPrefix == null ? new byte[0] : descriptorPrefix.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            for (int i = 0; i < classDefsSize; i++) {
                int classIdx = u32(dex, classDefsOff + i * CLASS_DEF_ITEM);
                if (classIdx < 0 || classIdx >= typeIdsSize) continue;
                int descriptorIdx = u32(dex, typeIdsOff + classIdx * 4);
                if (descriptorIdx < 0 || descriptorIdx >= stringIdsSize) continue;
                int dataOff = u32(dex, stringIdsOff + descriptorIdx * 4);
                int pos = skipUleb128(dex, dataOff);
                if (pos < 0 || !startsWith(dex, pos, prefix)) continue;
                String descriptor = mutf8(dex, pos);
                if (descriptor != null && descriptor.length() > 2 && descriptor.charAt(0) == 'L'
                        && descriptor.charAt(descriptor.length() - 1) == ';') {
                    names.add(descriptor.substring(1, descriptor.length() - 1).replace('/', '.'));
                }
            }
        } catch (RuntimeException ignored) {
            // truncated or malformed: return what we have
        }
        return names;
    }

    private static int u32(byte[] b, int off) {
        return (b[off] & 0xff) | (b[off + 1] & 0xff) << 8 | (b[off + 2] & 0xff) << 16 | (b[off + 3] & 0xff) << 24;
    }

    private static int skipUleb128(byte[] b, int off) {
        for (int i = 0; i < 5; i++) {
            if (off + i >= b.length) return -1;
            if ((b[off + i] & 0x80) == 0) return off + i + 1;
        }
        return -1;
    }

    private static boolean startsWith(byte[] b, int off, byte[] prefix) {
        if (off + prefix.length > b.length) return false;
        for (int i = 0; i < prefix.length; i++) if (b[off + i] != prefix[i]) return false;
        return true;
    }

    /** Modified UTF-8, zero-terminated. */
    private static String mutf8(byte[] b, int off) {
        StringBuilder out = new StringBuilder();
        int i = off;
        while (i < b.length) {
            int c = b[i++] & 0xff;
            if (c == 0) return out.toString();
            if (c < 0x80) {
                out.append((char) c);
            } else if ((c & 0xe0) == 0xc0 && i < b.length) {
                out.append((char) (((c & 0x1f) << 6) | (b[i++] & 0x3f)));
            } else if ((c & 0xf0) == 0xe0 && i + 1 < b.length) {
                out.append((char) (((c & 0x0f) << 12) | ((b[i++] & 0x3f) << 6) | (b[i++] & 0x3f)));
            } else {
                return null;
            }
        }
        return null;
    }
}
