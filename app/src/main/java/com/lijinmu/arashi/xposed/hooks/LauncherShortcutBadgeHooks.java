package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import io.github.libxposed.api.XposedModule;

public final class LauncherShortcutBadgeHooks {
    private LauncherShortcutBadgeHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        Set<Method> hooked = new HashSet<>();
        for (String name : new String[] {
                "com.android.launcher3.icons.FastBitmapDrawable", "g8.v", "b8.x", "d8.q"
        }) {
            try {
                Class<?> renderer = Class.forName(name, false, loader);
                if (!Drawable.class.isAssignableFrom(renderer)) continue;
                Method draw = renderer.getMethod("draw", Canvas.class);
                Class<?> owner = draw.getDeclaringClass();
                if (owner == Drawable.class || hooked.contains(draw)) continue;
                Field badge = findBadgeField(owner);
                if (badge == null) continue;
                badge.setAccessible(true);
                Drawable transparent = new ColorDrawable(Color.TRANSPARENT);
                module.hook(draw).intercept(chain -> {
                    if (!ConfigManager.isEnabledCached(HookConfig.KEY_HIDE_SHORTCUT_BADGE)) return chain.proceed();
                    Drawable icon = (Drawable) chain.getThisObject();
                    Drawable.Callback callback = icon.getCallback();
                    if (!(callback instanceof View) || !isShortcut(((View) callback).getTag())) {
                        return chain.proceed();
                    }
                    Object previous;
                    try {
                        previous = badge.get(icon);
                        if (previous != null) badge.set(icon, transparent);
                    } catch (IllegalAccessException error) {
                        return chain.proceed();
                    }
                    try {
                        return chain.proceed();
                    } finally {
                        if (previous != null) badge.set(icon, previous);
                    }
                });
                hooked.add(draw);
            } catch (ClassNotFoundException ignored) {
                // Other launcher versions use a different renderer.
            } catch (Throwable error) {
                Log.w("[Arashi-ShortcutBadge]", "Shortcut badge hook unavailable: " + name, error);
            }
        }
    }

    private static Field findBadgeField(Class<?> owner) {
        Field candidate = null;
        boolean ambiguous = false;
        for (Field field : owner.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (field.getType() != Drawable.class || Modifier.isStatic(modifiers)
                    || Modifier.isFinal(modifiers)) continue;
            if (field.getName().equals("mBadge")) return field;
            if (candidate != null) ambiguous = true;
            candidate = field;
        }
        // In obfuscated builds only use an unambiguous Drawable slot on the bitmap renderer.
        return ambiguous ? null : candidate;
    }

    private static boolean isShortcut(Object item) {
        if (item == null) return false;
        for (Class<?> type = item.getClass(); type != null; type = type.getSuperclass()) {
            for (String name : new String[] { "itemType", "b" }) {
                try {
                    Field field = type.getDeclaredField(name);
                    if (field.getType() != int.class || Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    int value = field.getInt(item);
                    return value == 1 || value == 6;
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Try the next known field or superclass.
                }
            }
        }
        return false;
    }
}
