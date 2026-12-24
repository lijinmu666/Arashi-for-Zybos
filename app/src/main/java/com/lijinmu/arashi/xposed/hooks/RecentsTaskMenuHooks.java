package com.lijinmu.arashi.xposed.hooks;

import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedModule;

/** Restores the task icon listeners removed from the launcher task menu entry. */
public final class RecentsTaskMenuHooks {
    private static final String TAG = "[Arashi-TaskMenu]";
    private static final ThreadLocal<Boolean> BUILDING_SPLIT_MENU = new ThreadLocal<>();

    // View binding runs on the launcher UI thread. Tokens invalidate pending work when cards recycle.
    private static final WeakHashMap<View, Object> ICON_BINDINGS = new WeakHashMap<>();
    private static final int BIND_RETRIES = 30;
    private static final long RETRY_MS = 250L;

    private RecentsTaskMenuHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        hookSplitMenuPosition(module, loader);
        try {
            Class<?> taskView = Class.forName("com.android.quickstep.views.TaskView", false, loader);
            Class<?> iconView = Class.forName("com.android.quickstep.views.IconView", false, loader);
            Method modernSetIcon = Reflect.findMethodExact(taskView, "setIcon", iconView, Drawable.class);
            Method modernShowMenu = Reflect.findMethodExact(taskView, "showTaskMenu", iconView);
            Method legacySetIcon = Reflect.findMethodExact(taskView, "setIcon", Drawable.class);
            Method legacyShowMenu = Reflect.findMethodExact(taskView, "showTaskMenu");
            Method getIcon = Reflect.findMethodExact(taskView, "getIconView");
            // Match a complete pair of methods, not merely the presence of a newer setter.
            // Some older/transition builds retain an unused overload.
            boolean modern = validPair(modernSetIcon, modernShowMenu);
            boolean legacy = validPair(legacySetIcon, legacyShowMenu)
                    && getIcon != null && View.class.isAssignableFrom(getIcon.getReturnType());
            if (!modern && !legacy) {
                Log.w(TAG, "Task icon menu methods unavailable");
                return;
            }
            if (modern) hookIconBinding(module, modernSetIcon, modernShowMenu, null);
            else hookIconBinding(module, legacySetIcon, legacyShowMenu, getIcon);
            Log.i(TAG, "Task icon menu binding installed: " + (modern ? "IconView, Drawable" : "Drawable"));
        } catch (Throwable error) {
            Log.w(TAG, "Task icon menu hook unavailable", error);
        }
    }

    private static boolean validPair(Method setIcon, Method showMenu) {
        return setIcon != null && !Modifier.isStatic(setIcon.getModifiers())
                && setIcon.getReturnType() == void.class && showMenu != null
                && !Modifier.isStatic(showMenu.getModifiers()) && showMenu.getReturnType() == boolean.class;
    }

    private static void hookIconBinding(XposedModule module, Method setIcon, Method showMenu, Method getIcon) {
        boolean legacy = getIcon != null;
        module.hook(setIcon).intercept(chain -> {
            Object result = chain.proceed();
            Object task = chain.getThisObject();
            try {
                Object candidate = legacy ? getIcon.invoke(task) : chain.getArg(0);
                if (!(candidate instanceof View icon)) return result;
                // Invalidate a previous deferred binding even when a recycled card clears its icon.
                Object token = new Object();
                ICON_BINDINGS.put(icon, token);
                if (chain.getArg(legacy ? 0 : 1) == null) return result;
                bindWhenReady(icon, task, showMenu, getIcon, token, BIND_RETRIES);
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Cannot bind task icon menu", error);
            }
            return result;
        });
        module.deoptimize(setIcon);
    }

    private static void bindWhenReady(View icon, Object task, Method showMenu, Method getIcon,
                                      Object token, int retries) {
        if (ICON_BINDINGS.get(icon) != token) return;
        if (getIcon != null) {
            try {
                if (getIcon.invoke(task) != icon) return;
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Cannot verify recycled task icon", error);
                return;
            }
        }
        if (enabled()) {
            icon.setOnClickListener(view -> showMenu(showMenu, task, view));
            icon.setOnLongClickListener(view -> showMenu(showMenu, task, view));
        } else if (!ConfigManager.hasSettingsSnapshot() && retries > 0) {
            // Slower launchers may load their icons before the settings provider is reachable.
            // Do not replace listeners while the user's actual switch state is unknown.
            icon.postDelayed(() -> bindWhenReady(icon, task, showMenu, getIcon, token, retries - 1), RETRY_MS);
        } else if (!ConfigManager.hasSettingsSnapshot()) {
            Log.w(TAG, "Task icon menu binding skipped: settings snapshot unavailable");
        }
    }

    private static void hookSplitMenuPosition(XposedModule module, ClassLoader loader) {
        // Verified A14 layouts: launcher 9.1.2 and launcher 7.10.2.
        // P20's older task menu has no scroll-position predicate to remove.
        for (String[] layout : new String[][] {
                { "i3", "o", "e1" }, { "j3", "s", "f1" }
        }) {
            if (hookSplitMenuPosition(module, loader, layout)) return;
        }
    }

    private static boolean hookSplitMenuPosition(XposedModule module, ClassLoader loader, String[] layout) {
        try {
            // AIbangOS A14 9.1.2: i3 is the split-selection shortcut factory.
            // Match its full signature so an unrelated obfuscated class is never hooked.
            Class<?> factory = Class.forName("com.android.quickstep." + layout[0], false, loader);
            Class<?> activity = Class.forName("com.android.launcher3." + layout[1], false, loader);
            Class<?> container = Class.forName("com.android.quickstep.views." + layout[2], false, loader);
            Class<?> recents = Class.forName("com.android.quickstep.views.RecentsView", false, loader);
            Method build = Reflect.findMethodExact(factory, "a", activity, container);
            Method position = Reflect.findMethodExact(recents, "isTaskInExpectedScrollPosition", int.class);
            if (build == null || build.getReturnType() != java.util.List.class
                    || position == null || position.getReturnType() != boolean.class) {
                Log.w(TAG, "Split menu position methods unavailable");
                return false;
            }
            module.hook(position).intercept(chain -> {
                if (Boolean.TRUE.equals(BUILDING_SPLIT_MENU.get())
                        && enabled()) {
                    // This predicate suppresses split selection on the focused grid card.
                    // Other callers still need its actual scroll-position result.
                    return false;
                }
                return chain.proceed();
            });
            module.hook(build).intercept(chain -> {
                if (!enabled()) {
                    return chain.proceed();
                }
                Boolean previous = BUILDING_SPLIT_MENU.get();
                BUILDING_SPLIT_MENU.set(true);
                try {
                    return chain.proceed();
                } finally {
                    if (previous == null) BUILDING_SPLIT_MENU.remove();
                    else BUILDING_SPLIT_MENU.set(previous);
                }
            });
            // Recompile callers that may have inlined the position predicate.
            module.deoptimize(build);
            Log.i(TAG, "Split menu card-position restriction hooked");
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (Throwable error) {
            Log.w(TAG, "Split menu position hook unavailable", error);
            return false;
        }
    }

    private static boolean enabled() {
        return ConfigManager.isEnabledCached(HookConfig.KEY_RECENTS_TASK_MENU)
                || ConfigManager.isEnabledCached(HookConfig.KEY_RESTORE_OVERVIEW);
    }

    private static boolean showMenu(Method method, Object task, View icon) {
        if (!enabled()) return false;
        try {
            boolean opened = Boolean.TRUE.equals(method.getParameterCount() == 0
                    ? method.invoke(task) : method.invoke(task, icon));
            if (!opened) Log.w(TAG, "Native " + method + " returned false");
            return opened;
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Cannot open task icon menu", error);
            return false;
        }
    }
}
