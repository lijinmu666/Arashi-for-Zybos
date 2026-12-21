package com.lijinmu.arashi.xposed.hooks;

import java.lang.reflect.Field;

/** The launcher database model's item type field, resolved from its serialized key. */
final class LauncherItemInfo {
    private static volatile Class<?> owner;
    private static volatile Field itemType;

    private LauncherItemInfo() {}

    static void configure(LauncherMaskLocator.Features features, ClassLoader loader) {
        if (features == null || features.itemTypeOwner() == null || features.itemTypeField() == null) return;
        try {
            Class<?> found = Class.forName(features.itemTypeOwner(), false, loader);
            Field field = found.getDeclaredField(features.itemTypeField());
            if (field.getType() != int.class) return;
            field.setAccessible(true);
            owner = found;
            itemType = field;
        } catch (ReflectiveOperationException ignored) {
            owner = null;
            itemType = null;
        }
    }

    static int type(Object item) {
        Field field = itemType;
        Class<?> model = owner;
        if (item == null || field == null || model == null || !model.isInstance(item)) return 0;
        try {
            return field.getInt(item);
        } catch (IllegalAccessException ignored) {
            return 0;
        }
    }

    static boolean isShortcut(Object item) {
        int type = type(item);
        return type == 1 || type == 6;
    }
}
