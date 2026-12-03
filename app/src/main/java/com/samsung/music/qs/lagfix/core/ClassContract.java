/*
 * ShadeSwitch: a modified fork of cybr47/ShadeSwitch (https://github.com/cybr47/ShadeSwitch),
 * which is based on Samsung QS Lag Fix (https://github.com/Xposed-Modules-Repo/com.samsung.music.qs.lagfix).
 * Copyright (c) 2026 the upstream authors. Modifications copyright (c) 2026 supermegadude.
 * Licensed under the Apache License, Version 2.0; see LICENSE and NOTICE.
 */
package com.samsung.music.qs.lagfix.core;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * The structure a hook target must have, independent of its package: simple class name plus the
 * fields and methods the hook reads, writes or intercepts. Used to recognise a target that a One UI
 * build has moved to another package. Every name here was seen in a real System UI dex; nothing is
 * guessed, and a class must match <em>all</em> of it. If two classes match, none is used.
 */
public final class ClassContract {
    public final String id;
    /** Simple binary name, e.g. {@code MultiWaveAreaTrackRenderer$WaveStyle}. */
    public final String simpleName;
    private final List<String> intFields;
    private final List<String> collectionFields;
    private final List<String> anyFields;
    private final List<String> absentFields;
    private final List<String[]> methods; // {name, paramType...}

    private ClassContract(Builder b) {
        id = b.id;
        simpleName = b.simpleName;
        intFields = List.copyOf(b.intFields);
        collectionFields = List.copyOf(b.collectionFields);
        anyFields = List.copyOf(b.anyFields);
        absentFields = List.copyOf(b.absentFields);
        methods = List.copyOf(b.methods);
    }

    public static Builder builder(String id, String simpleName) {
        return new Builder(id, simpleName);
    }

    /** Cheap pre-filter on a binary class name, before loading anything. */
    public boolean nameMatches(String className) {
        if (!className.endsWith(simpleName)) return false;
        int before = className.length() - simpleName.length() - 1;
        if (before < 0) return false;
        char c = className.charAt(before);
        return c == '.' || c == '$';
    }

    /** Whether {@code type} has every member of this contract. Never throws. */
    public boolean matches(Class<?> type) {
        try {
            if (type == null || type.isInterface() || !nameMatches(type.getName())) return false;
            for (String name : intFields) {
                Field f = field(type, name);
                if (f == null || f.getType() != int.class || Modifier.isStatic(f.getModifiers())) return false;
            }
            for (String name : collectionFields) {
                Field f = field(type, name);
                if (f == null || !Collection.class.isAssignableFrom(f.getType()) || Modifier.isStatic(f.getModifiers())) return false;
            }
            for (String name : anyFields) {
                Field f = field(type, name);
                if (f == null || Modifier.isStatic(f.getModifiers())) return false;
            }
            for (String name : absentFields) {
                if (field(type, name) != null) return false;
            }
            for (String[] spec : methods) {
                if (!hasMethod(type, spec)) return false;
            }
            return true;
        } catch (Throwable error) {
            return false; // e.g. NoClassDefFoundError while reflecting a half-resolvable class
        }
    }

    /** The single class among {@code candidates} matching this contract; null if none or ambiguous. */
    public Class<?> unique(Collection<Class<?>> candidates) {
        Class<?> found = null;
        for (Class<?> c : candidates) {
            if (!matches(c)) continue;
            if (found != null && found != c) return null;
            found = c;
        }
        return found;
    }

    public String describe() {
        List<String> parts = new ArrayList<>();
        for (String f : intFields) parts.add("int " + f);
        for (String f : collectionFields) parts.add("Collection " + f);
        for (String f : anyFields) parts.add("field " + f);
        for (String[] m : methods) {
            parts.add(m[0] + "(" + String.join(", ", Arrays.asList(m).subList(1, m.length)) + ")");
        }
        for (String f : absentFields) parts.add("no " + f);
        return simpleName + " {" + String.join("; ", parts) + "}";
    }

    private static Field field(Class<?> type, String name) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) if (f.getName().equals(name)) return f;
        }
        return null;
    }

    private static boolean hasMethod(Class<?> type, String[] spec) {
        for (Method m : type.getDeclaredMethods()) {
            if (!m.getName().equals(spec[0]) || Modifier.isAbstract(m.getModifiers()) || m.isBridge() || m.isSynthetic()) continue;
            Class<?>[] params = m.getParameterTypes();
            if (params.length != spec.length - 1) continue;
            boolean same = true;
            for (int i = 0; i < params.length && same; i++) same = params[i].getName().equals(spec[i + 1]);
            if (same) return true;
        }
        return false;
    }

    public static final class Builder {
        private final String id;
        private final String simpleName;
        private final List<String> intFields = new ArrayList<>();
        private final List<String> collectionFields = new ArrayList<>();
        private final List<String> anyFields = new ArrayList<>();
        private final List<String> absentFields = new ArrayList<>();
        private final List<String[]> methods = new ArrayList<>();

        private Builder(String id, String simpleName) {
            this.id = id;
            this.simpleName = simpleName;
        }

        public Builder intField(String name) {
            intFields.add(name);
            return this;
        }

        public Builder collectionField(String name) {
            collectionFields.add(name);
            return this;
        }

        /** Instance field of any type (e.g. a Kotlin lambda's captured {@code this$0}). */
        public Builder field(String name) {
            anyFields.add(name);
            return this;
        }

        public Builder noField(String name) {
            absentFields.add(name);
            return this;
        }

        /** Method by name and exact parameter type names ({@code "int"}, {@code "java.util.List"}). */
        public Builder method(String name, String... paramTypes) {
            String[] spec = new String[paramTypes.length + 1];
            spec[0] = name;
            System.arraycopy(paramTypes, 0, spec, 1, paramTypes.length);
            methods.add(spec);
            return this;
        }

        public ClassContract build() {
            return new ClassContract(this);
        }
    }
}
