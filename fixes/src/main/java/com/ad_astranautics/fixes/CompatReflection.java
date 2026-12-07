package com.ad_astranautics.fixes;

import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class CompatReflection {

    private CompatReflection() {
    }

    @Nullable
    public static Field findField(Class<?> owner, String preferredName, @Nullable Class<?> fallbackType) {
        if (owner == null) {
            return null;
        }
        for (Class<?> cur = owner; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                Field f = cur.getDeclaredField(preferredName);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        if (fallbackType == null) {
            return null;
        }
        Field match = null;
        for (Class<?> cur = owner; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (fallbackType.isAssignableFrom(f.getType())) {
                    if (match != null) {
                        return null;
                    }
                    match = f;
                }
            }
        }
        if (match != null) {
            match.setAccessible(true);
        }
        return match;
    }

    @Nullable
    public static Method findMethod(Class<?> owner, String name, Class<?>... parameterTypes) {
        if (owner == null) {
            return null;
        }
        try {
            Method publicMethod = owner.getMethod(name, parameterTypes);
            publicMethod.setAccessible(true);
            return publicMethod;
        } catch (NoSuchMethodException ignored) {
        }
        for (Class<?> cur = owner; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                Method m = cur.getDeclaredMethod(name, parameterTypes);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }
}
