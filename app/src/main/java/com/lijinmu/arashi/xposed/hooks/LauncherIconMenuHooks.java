package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
import android.util.Log;
import android.view.View;
import android.view.ViewParent;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import io.github.libxposed.api.XposedModule;

/** Connects the native long-press popup to the launcher's existing pre-drag path. */
public final class LauncherIconMenuHooks {
    private static final String TAG = "[Arashi-LauncherIconMenu]";
    private static final String PREFIX = "com.android.launcher3.";

    private LauncherIconMenuHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader, Object appInfo) {
        try {
            var features = LauncherDexFeatures.find(appInfo);
            if (features == null || features.iconMenu() == null) {
                Log.w(TAG, "Native workspace drag fingerprint unavailable");
                return;
            }
            install(module, loader, features.iconMenu());
        } catch (java.io.IOException | ReflectiveOperationException | RuntimeException | LinkageError error) {
            Log.w(TAG, "Unable to connect native app popup and drag", error);
        }
    }

    private static void install(XposedModule module, ClassLoader loader, LauncherMaskLocator.IconMenu layout)
            throws ReflectiveOperationException {
        Class<?> item = loader.loadClass(layout.itemOwner());
        Class<?> dragOptions = loader.loadClass(layout.dragOptionsOwner());
        Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
        Class<?> hotseat = loader.loadClass(PREFIX + "Hotseat");
        Class<?> bubble = loader.loadClass(PREFIX + "BubbleTextView");
        Method dragEntry = findDragEntry(loader.loadClass(layout.dragOwner()), layout.dragMethod(),
                item, dragOptions);
        Field preDrag = dragOptions.getDeclaredField(layout.preDragField());
        if (Modifier.isStatic(preDrag.getModifiers()) || !preDrag.getType().getName()
                .equals(layout.dragOptionsOwner() + "$PreDragCondition")) {
            throw new NoSuchFieldException("native pre-drag condition");
        }
        preDrag.setAccessible(true);
        Field itemType = item.getDeclaredField(layout.typeField());
        if (itemType.getType() != int.class || Modifier.isStatic(itemType.getModifiers())) {
            throw new NoSuchFieldException("app item type");
        }
        itemType.setAccessible(true);
        Method longPressAction = null;
        Method showNativePopup = null;
        Method createPreDrag = null;
        try {
            longPressAction = bubble.getDeclaredMethod("startLongPressAction");
            if (longPressAction.getReturnType() == void.class) longPressAction = null;
            if (longPressAction != null) longPressAction.setAccessible(true);
        } catch (NoSuchMethodException ignored) {
            // Older Launcher3 builds expose the popup and pre-drag steps separately.
        }
        if (longPressAction == null) {
            Class<?> popup = loader.loadClass(PREFIX + "popup.PopupContainerWithArrow");
            showNativePopup = popup.getDeclaredMethod("showForIcon", bubble);
            createPreDrag = popup.getDeclaredMethod("createPreDragCondition", boolean.class);
            showNativePopup.setAccessible(true);
            createPreDrag.setAccessible(true);
        }
        final Method nativeLongPress = longPressAction;
        final Method nativeShowPopup = showNativePopup;
        final Method nativeCreatePreDrag = createPreDrag;

        module.hook(dragEntry).intercept(chain -> {
            if (enabled()) {
                try {
                    View icon = (View) chain.getArg(0);
                    Object info = icon == null ? null : icon.getTag();
                    if (icon != null && bubble.isInstance(icon) && item.isInstance(info)
                            && itemType.getInt(info) == 0 && isOnHome(icon, workspace, hotseat)) {
                        Object condition;
                        if (nativeLongPress != null) {
                            condition = nativeLongPress.invoke(icon);
                        } else {
                            Object popup = nativeShowPopup.invoke(null, icon);
                            condition = popup == null ? null : nativeCreatePreDrag.invoke(popup, true);
                        }
                        if (condition != null) {
                            preDrag.set(chain.getArg(3), condition);
                            Log.i(TAG, "AOSP popup and deferred drag attached");
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Native popup setup failed; keeping launcher drag", error);
                }
            }
            return chain.proceed();
        });
        Log.i(TAG, "Native popup/pre-drag hook installed: " + dragEntry.getDeclaringClass().getName());
    }

    private static Method findDragEntry(Class<?> owner, String name, Class<?> item, Class<?> options)
            throws NoSuchMethodException {
        Method match = null;
        for (Method candidate : owner.getDeclaredMethods()) {
            Class<?>[] args = candidate.getParameterTypes();
            if (!candidate.getName().equals(name) || !Modifier.isStatic(candidate.getModifiers())
                    || candidate.getReturnType() != void.class || args.length != 4
                    || args[0] != View.class || !Activity.class.isAssignableFrom(args[1])
                    || !args[2].isAssignableFrom(item) && !item.isAssignableFrom(args[2])
                    || args[3] != options) continue;
            if (match != null) throw new NoSuchMethodException("Ambiguous launcher drag entry");
            match = candidate;
        }
        if (match == null) throw new NoSuchMethodException("Launcher native drag entry");
        match.setAccessible(true);
        return match;
    }

    private static boolean isOnHome(View icon, Class<?> workspace, Class<?> hotseat) {
        for (ViewParent parent = icon.getParent(); parent != null; parent = parent.getParent()) {
            if (workspace.isInstance(parent) || hotseat.isInstance(parent)) return true;
        }
        return false;
    }

    private static boolean enabled() {
        return ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_ICON_MENU);
    }
}
