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

    private RecentsTaskMenuHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        try {
            Class<?> taskView = Class.forName("com.android.quickstep.views.TaskView", false, loader);
            Class<?> iconView = Class.forName("com.android.quickstep.views.IconView", false, loader);
            Method setIcon = Reflect.findMethodExact(taskView, "setIcon", iconView, Drawable.class);
            Method showMenu = Reflect.findMethodExact(taskView, "showTaskMenu", iconView);
            if (setIcon == null || showMenu == null || showMenu.getReturnType() != boolean.class) {
                Log.w(TAG, "Task icon menu methods unavailable");
                return;
            }
            module.hook(setIcon).intercept(chain -> {
                Object result = chain.proceed();
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_RECENTS_TASK_MENU)
                        || chain.getArg(1) == null) return result;
                Object task = chain.getThisObject();
                View icon = (View) chain.getArg(0);
                if (icon == null) return result;
                // Rebind after every icon load because task cards are recycled.
                icon.setOnClickListener(view -> showMenu(showMenu, task, view));
                icon.setOnLongClickListener(view -> showMenu(showMenu, task, view));
                return result;
            });
        } catch (Throwable error) {
            Log.w(TAG, "Task icon menu hook unavailable", error);
        }
    }

    private static boolean showMenu(Method method, Object task, View icon) {
        if (!ConfigManager.isEnabledCached(HookConfig.KEY_RECENTS_TASK_MENU)) return false;
        try {
            return Boolean.TRUE.equals(method.invoke(task, icon));
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Cannot open task icon menu", error);
            return false;
        }
    }
}
