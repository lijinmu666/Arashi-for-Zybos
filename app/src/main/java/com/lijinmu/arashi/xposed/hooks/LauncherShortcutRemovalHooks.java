package com.lijinmu.arashi.xposed.hooks;

import android.util.Log;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Restore the native Remove drop target, including database and widget-host cleanup. */
public final class LauncherShortcutRemovalHooks {
    private LauncherShortcutRemovalHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        try {
            Class<?> target = Class.forName("com.android.launcher3.DeleteDropTarget", false, loader);
            Method supports = null;
            for (Method method : target.getDeclaredMethods()) {
                if (method.getName().equals("supportsDrop") && method.getReturnType() == boolean.class
                        && !Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == 1) {
                    if (supports != null) throw new NoSuchMethodException("Ambiguous supportsDrop");
                    supports = method;
                }
            }
            if (supports == null) throw new NoSuchMethodException("supportsDrop");
            Class<?> item = supports.getParameterTypes()[0];
            // Both sampled versions use these ItemInfo fields; the ItemInfo class
            // name itself changes with obfuscation. Stock-name fallback supports Launcher3.
            Field id = intField(item, "id", "a");
            Field type = intField(item, "itemType", "b");
            Field container = intField(item, "container", "c");
            supports.setAccessible(true);
            module.hook(supports).intercept(chain -> {
                Object info = chain.getArg(0);
                if (info != null && canRemove(id.getInt(info), type.getInt(info), container.getInt(info),
                        ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_SHORTCUT_REMOVAL),
                        ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_DRAWER))) {
                    return true;
                }
                return chain.proceed();
            });
            Log.i("[Arashi-LauncherRemove]", "Native shortcut/widget Remove target enabled by switch");
        } catch (Throwable error) {
            Log.w("[Arashi-LauncherRemove]", "Shortcut/widget removal hook unavailable", error);
        }
    }

    static boolean canRemove(int id, int itemType, int container, boolean shortcuts, boolean drawer) {
        // Only placed shortcuts/widgets, never app-drawer or prediction entries.
        // Drawer mode also needs removal of placed application icons (type 0).
        // The native Remove target deletes the workspace item, not the installed package.
        return id != -1 && (container == -100 || container == -101 || container >= 0)
                && ((drawer && itemType == 0)
                || (shortcuts && (itemType == 1 || itemType == 6 || itemType == 4 || itemType == 5)));
    }

    private static Field intField(Class<?> owner, String stock, String vendor) throws NoSuchFieldException {
        for (String name : new String[] { stock, vendor }) {
            for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
                try {
                    Field field = type.getDeclaredField(name);
                    if (field.getType() != int.class || Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    return field;
                } catch (NoSuchFieldException ignored) {}
            }
        }
        throw new NoSuchFieldException(stock);
    }
}
