package com.lijinmu.arashi.xposed.hooks;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Obtains the cached, fail-closed launcher code fingerprint for the current package. */
final class LauncherDexFeatures {
    private LauncherDexFeatures() {}

    static LauncherMaskLocator.Features find(Object info) throws IOException {
        if (info == null) return null;
        String source = stringField(info, "sourceDir");
        if (source == null) return null;
        List<String> paths = new ArrayList<>();
        paths.add(source);
        Object split = field(info, "splitSourceDirs");
        if (split instanceof String[]) Collections.addAll(paths, (String[]) split);
        return LauncherMaskLocator.findFeatures(paths.toArray(new String[0]));
    }

    private static String stringField(Object target, String name) {
        Object value = field(target, name);
        return value instanceof String ? (String) value : null;
    }

    private static Object field(Object target, String name) {
        try {
            Field field = target.getClass().getField(name);
            return field.get(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }
}
