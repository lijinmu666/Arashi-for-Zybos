package com.lijinmu.arashi.xposed.hooks;

import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/** Restores the task icon listeners removed from the launcher task menu entry. */
public final class RecentsTaskMenuHooks {
    private static final String TAG = "[Arashi-TaskMenu]";
    private static final ThreadLocal<Boolean> BUILDING_SPLIT_MENU = new ThreadLocal<>();

    private RecentsTaskMenuHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        hookSplitMenuPosition(module, loader);
        try {
            Class<?> taskView = Class.forName("com.android.quickstep.views.TaskView", false, loader);
            Class<?> iconView = Class.forName("com.android.quickstep.views.IconView", false, loader);
            Method modernSetIcon = Reflect.findMethodExact(taskView, "setIcon", iconView, Drawable.class);
            boolean legacy = modernSetIcon == null;
            Method setIcon = legacy ? Reflect.findMethodExact(taskView, "setIcon", Drawable.class) : modernSetIcon;
            Method showMenu = legacy ? Reflect.findMethodExact(taskView, "showTaskMenu")
                    : Reflect.findMethodExact(taskView, "showTaskMenu", iconView);
            Method getIcon = legacy ? Reflect.findMethodExact(taskView, "getIconView") : null;
            if (setIcon == null || showMenu == null || showMenu.getReturnType() != boolean.class
                    || (legacy && getIcon == null)) {
                Log.w(TAG, "Task icon menu methods unavailable");
                return;
            }
            module.hook(setIcon).intercept(chain -> {
                Object result = chain.proceed();
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_RECENTS_TASK_MENU)
                        || chain.getArg(legacy ? 0 : 1) == null) return result;
                Object task = chain.getThisObject();
                View icon = (View) (legacy ? getIcon.invoke(task) : chain.getArg(0));
                if (icon == null) return result;
                // Rebind after every icon load because task cards are recycled.
                icon.setOnClickListener(view -> showMenu(showMenu, task, view));
                icon.setOnLongClickListener(view -> showMenu(showMenu, task, view));
                return result;
            });
            module.deoptimize(setIcon);
        } catch (Throwable error) {
            Log.w(TAG, "Task icon menu hook unavailable", error);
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
                        && ConfigManager.isEnabledCached(HookConfig.KEY_RECENTS_TASK_MENU)) {
                    // This predicate suppresses split selection on the focused grid card.
                    // Other callers still need its actual scroll-position result.
                    return false;
                }
                return chain.proceed();
            });
            module.hook(build).intercept(chain -> {
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_RECENTS_TASK_MENU)) {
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

    private static boolean showMenu(Method method, Object task, View icon) {
        if (!ConfigManager.isEnabledCached(HookConfig.KEY_RECENTS_TASK_MENU)) return false;
        try {
            return Boolean.TRUE.equals(method.getParameterCount() == 0
                    ? method.invoke(task) : method.invoke(task, icon));
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Cannot open task icon menu", error);
            return false;
        }
    }
}
