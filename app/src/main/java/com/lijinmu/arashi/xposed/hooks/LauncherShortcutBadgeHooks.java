package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import io.github.libxposed.api.XposedModule;

public final class LauncherShortcutBadgeHooks {
    private static final String TAG = "[Arashi-ShortcutBadge]";
    private static final ThreadLocal<Boolean> SHORTCUT_DRAW = new ThreadLocal<>();

    private LauncherShortcutBadgeHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        hookLauncher(module, loader, null);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader, Object info) {
        LauncherMaskLocator.Features features = null;
        try {
            features = LauncherDexFeatures.find(info);
            LauncherItemInfo.configure(features, loader);
        } catch (Throwable error) {
            Log.w(TAG, "Launcher badge pipeline lookup unavailable", error);
        }
        hookLegacyShortcutArtwork(module, loader, features);
        Set<Class<?>> renderers = new LinkedHashSet<>();
        try {
            Class<?> bubble = loader.loadClass("com.android.launcher3.BubbleTextView");
            Class<?> renderer = bubble.getMethod("getIcon").getReturnType();
            if (Drawable.class.isAssignableFrom(renderer)) renderers.add(renderer);
            Method onDraw = Reflect.findMethodExact(bubble, "onDraw", Canvas.class);
            if (onDraw != null) {
                module.hook(onDraw).intercept(chain -> {
                    if (!bubble.isInstance(chain.getThisObject())) return chain.proceed();
                    Boolean previous = SHORTCUT_DRAW.get();
                    boolean shortcut = isShortcut(((View) chain.getThisObject()).getTag());
                    SHORTCUT_DRAW.set(shortcut);
                    try {
                        return chain.proceed();
                    } finally {
                        if (previous == null) SHORTCUT_DRAW.remove();
                        else SHORTCUT_DRAW.set(previous);
                    }
                });
                module.deoptimize(onDraw);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Shortcut view lookup unavailable", error);
        }
        try {
            renderers.add(Class.forName("com.android.launcher3.icons.FastBitmapDrawable", false, loader));
        } catch (ClassNotFoundException ignored) {}
        if (features != null) for (LauncherMaskLocator.Renderer found : features.renderers()) {
            try {
                renderers.add(Class.forName(found.owner(), false, loader));
            } catch (ClassNotFoundException ignored) {}
        }
        Set<Method> hooked = new HashSet<>();
        for (Class<?> renderer : renderers) {
            try {
                if (!Drawable.class.isAssignableFrom(renderer)) continue;
                Method draw = renderer.getMethod("draw", Canvas.class);
                Class<?> owner = draw.getDeclaringClass();
                if (owner == Drawable.class || !hooked.add(draw)) continue;
                Field[] badge = { knownBadgeField(owner) };
                Method setter = badgeSetter(owner);
                if (setter != null) {
                    module.hook(setter).intercept(chain -> {
                        Object result = chain.proceed();
                        Object assigned = chain.getArg(0);
                        if (assigned != null) {
                            Field learned = assignedDrawable(owner, chain.getThisObject(), assigned);
                            if (learned != null) badge[0] = learned;
                        }
                        return result;
                    });
                    module.deoptimize(setter);
                }
                if (badge[0] == null && setter == null) {
                    Log.w(TAG, "No identifiable badge slot in " + owner.getName(), null);
                    continue;
                }
                module.hook(draw).intercept(chain -> {
                    Field slot = badge[0];
                    if (slot == null || !ConfigManager.isEnabledCached(HookConfig.KEY_HIDE_SHORTCUT_BADGE)) {
                        return chain.proceed();
                    }
                    Drawable icon = (Drawable) chain.getThisObject();
                    if (!Boolean.TRUE.equals(SHORTCUT_DRAW.get()) && !shortcutCallback(icon)) {
                        return chain.proceed();
                    }
                    Object original = slot.get(icon);
                    if (original == null) return chain.proceed();
                    // The native draw method already skips a null badge. Restore the same
                    // object afterwards so cached/recycled icons retain their original state.
                    slot.set(icon, null);
                    try {
                        return chain.proceed();
                    } finally {
                        slot.set(icon, original);
                    }
                });
                module.deoptimize(draw);
                Log.i(TAG, "Badge renderer hooked: " + owner.getName());
            } catch (Throwable error) {
                Log.w(TAG, "Shortcut badge hook unavailable: " + renderer.getName(), error);
            }
        }
    }

    private static void hookLegacyShortcutArtwork(XposedModule module, ClassLoader loader,
                                                  LauncherMaskLocator.Features features) {
        try {
            // P20 bakes the shortcut's app badge into the bitmap. Its o/p
            // Drawable fields are supervision/download overlays, not the badge.
            LauncherMaskLocator.Renderer primaryCandidate = null;
            if (features != null) for (LauncherMaskLocator.Renderer found : features.renderers()) {
                if (found.primary()) {
                    if (primaryCandidate != null) return;
                    primaryCandidate = found;
                }
            }
            final LauncherMaskLocator.Renderer primary = primaryCandidate;
            if (primary == null || primary.paintField() == null) return;
            Class<?> renderer = loader.loadClass(primary.owner());
            Class<?> bubble = loader.loadClass("com.android.launcher3.BubbleTextView");
            if (bubble.getMethod("getIcon").getReturnType() != renderer) return;
            Method body = Reflect.findMethodExact(renderer, primary.drawMethod(),
                    Canvas.class, android.graphics.Rect.class);
            if (body == null || body.getReturnType() != void.class) return;
            java.lang.reflect.Field paint = renderer.getDeclaredField(primary.paintField());
            if (paint.getType() != android.graphics.Paint.class) return;
            paint.setAccessible(true);
            module.hook(body).intercept(chain -> {
                Drawable icon = (Drawable) chain.getThisObject();
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_HIDE_SHORTCUT_BADGE)) return chain.proceed();
                Drawable.Callback callback = icon.getCallback();
                if (!(callback instanceof View)) return chain.proceed();
                View view = (View) callback;
                Object item = view.getTag();
                if (!isShortcut(item)) return chain.proceed();
                Drawable source;
                try {
                    LauncherIconHooks.bind(icon, view.getContext(), item);
                    source = LauncherIconHooks.unbadgedShortcut(icon);
                    if (source != null && ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) {
                        source = LauncherIconHooks.styled(icon);
                    }
                } catch (Exception error) {
                    Log.w(TAG, "Unbadged shortcut artwork unavailable", error);
                    return chain.proceed();
                }
                if (source == null) return chain.proceed();
                android.graphics.Rect bounds = (android.graphics.Rect) chain.getArg(1);
                if (bounds.isEmpty()) return chain.proceed();
                android.graphics.Rect previous = new android.graphics.Rect(source.getBounds());
                Canvas canvas = (Canvas) chain.getArg(0);
                int save = canvas.saveLayer(new android.graphics.RectF(bounds), (android.graphics.Paint) paint.get(icon));
                try {
                    source.setBounds(bounds);
                    source.draw(canvas);
                } finally {
                    source.setBounds(previous);
                    canvas.restoreToCount(save);
                }
                return null;
            });
            module.deoptimize(body);
            Method draw = renderer.getMethod("draw", Canvas.class);
            module.deoptimize(draw);
            Log.i(TAG, "P20 unbadged shortcut artwork hook installed");
        } catch (ClassNotFoundException absent) {
        } catch (Throwable error) {
            Log.w(TAG, "Legacy shortcut artwork hook unavailable", error);
        }
    }

    private static Field knownBadgeField(Class<?> owner) {
        Field sole = null;
        int count = 0;
        for (Field field : owner.getDeclaredFields()) {
            if (field.getType() != Drawable.class || Modifier.isStatic(field.getModifiers())
                    || Modifier.isFinal(field.getModifiers())) continue;
            field.setAccessible(true);
            if (field.getName().equals("mBadge")) return field;
            sole = field;
            count++;
        }
        return count == 1 ? sole : null;
    }

    private static Method badgeSetter(Class<?> owner) {
        Method candidate = null;
        for (Method method : owner.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != void.class
                    || method.getParameterCount() != 1 || method.getParameterTypes()[0] != Drawable.class) continue;
            if (method.getName().equals("setBadge")) return method;
            if (candidate != null) return null;
            candidate = method;
        }
        return candidate;
    }

    private static Field assignedDrawable(Class<?> owner, Object icon, Object assigned)
            throws IllegalAccessException {
        Field candidate = null;
        for (Field field : owner.getDeclaredFields()) {
            if (field.getType() != Drawable.class || Modifier.isStatic(field.getModifiers())
                    || Modifier.isFinal(field.getModifiers())) continue;
            field.setAccessible(true);
            if (field.get(icon) != assigned) continue;
            if (candidate != null) return null;
            candidate = field;
        }
        return candidate;
    }

    private static boolean shortcutCallback(Drawable icon) {
        Drawable current = icon;
        for (int depth = 0; depth < 16; depth++) {
            Drawable.Callback callback = current.getCallback();
            if (callback instanceof View) return isShortcut(((View) callback).getTag());
            if (!(callback instanceof Drawable) || callback == current) return false;
            current = (Drawable) callback;
        }
        return false;
    }

    private static boolean isShortcut(Object item) {
        return LauncherItemInfo.isShortcut(item);
    }
}
