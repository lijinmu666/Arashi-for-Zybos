package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.os.UserHandle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.PopupMenu;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import io.github.libxposed.api.XposedModule;

/** Adds app actions at the workspace's native icon-long-press dispatch point. */
public final class LauncherIconMenuHooks {
    private static final String TAG = "[Arashi-LauncherIconMenu]";
    private static final String PREFIX = "com.android.launcher3.";

    private LauncherIconMenuHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader, Object appInfo) {
        try {
            var features = LauncherDexFeatures.find(appInfo);
            if (features == null || features.iconMenu() == null) {
                Log.w(TAG, "Workspace listener or app metadata fingerprint unavailable");
                return;
            }
            install(module, loader, features.iconMenu());
        } catch (java.io.IOException | ReflectiveOperationException | RuntimeException | LinkageError error) {
            Log.w(TAG, "Unable to hook workspace app actions", error);
        }
    }

    private static void install(XposedModule module, ClassLoader loader, LauncherMaskLocator.IconMenu layout)
            throws ReflectiveOperationException {
        Field binding = loader.loadClass(layout.listenerOwner()).getDeclaredField(layout.listenerField());
        if (!Modifier.isStatic(binding.getModifiers())) throw new NoSuchFieldException(binding.getName());
        binding.setAccessible(true);
        Object workspaceListener = binding.get(null);
        if (!(workspaceListener instanceof View.OnLongClickListener)) {
            throw new NoSuchMethodException("Workspace long-press signature");
        }
        Method listener = workspaceListener.getClass().getMethod("onLongClick", View.class);
        if (listener.getReturnType() != boolean.class) throw new NoSuchMethodException("onLongClick(View)");
        listener.setAccessible(true);

        Class<?> item = loader.loadClass(layout.itemOwner());
        Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
        Class<?> hotseat = loader.loadClass(PREFIX + "Hotseat");
        Class<?> uninstallTarget = loader.loadClass(PREFIX + "SecondaryDropTarget");
        Method launchIntent = method(item, layout.intentMethod(), Intent.class);
        Field user = field(item, layout.userField(), UserHandle.class);
        Field itemType = field(item, layout.typeField(), int.class);
        Method canUninstall = method(uninstallTarget, "supportsAccessibilityDrop",
                boolean.class, item, View.class);
        Method uninstall = method(uninstallTarget, "onAccessibilityDrop",
                void.class, View.class, item);

        Set<String> reported = new HashSet<>();
        module.hook(listener).intercept(chain -> {
            // Some builds share this generated class between workspace and all-apps actions.
            if (chain.getThisObject() == workspaceListener) {
                try {
                    View icon = (View) chain.getArg(0);
                    Object info = icon == null ? null : icon.getTag();
                    if (!enabled()) {
                        report(reported, "Workspace callback reached while icon menu is off");
                    } else if (icon != null && item.isInstance(info)
                            && itemType.getInt(info) == 0 && icon.isShown() && icon.hasWindowFocus()
                            && isOnHome(icon, workspace, hotseat)) {
                        Activity activity = findActivity(icon.getContext());
                        Intent intent = (Intent) launchIntent.invoke(info);
                        ComponentName target = intent == null ? null : intent.getComponent();
                        UserHandle profile = (UserHandle) user.get(info);
                        if (activity != null && target != null && profile != null && showMenu(activity, icon, info, target,
                                profile, uninstallTarget, canUninstall, uninstall)) {
                            report(reported, "Workspace app menu opened");
                            return true;
                        }
                        report(reported, "Workspace icon is missing its activity, component, or user");
                    } else {
                        report(reported, "Workspace callback reached without an eligible app icon");
                    }
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Unable to show app actions", error);
                }
            }
            return chain.proceed();
        });
        Log.i(TAG, "Workspace app actions installed: " + listener.getDeclaringClass().getName());
    }

    private static void report(Set<String> reported, String message) {
        if (reported.add(message)) Log.i(TAG, message);
    }

    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper wrapper) {
            if (context instanceof Activity activity) return activity;
            Context base = wrapper.getBaseContext();
            if (base == context) break;
            context = base;
        }
        return null;
    }

    private static boolean showMenu(Activity activity, View icon, Object info, ComponentName component,
                                    UserHandle user, Class<?> uninstallTarget, Method canUninstall,
                                    Method uninstall) {
        LauncherApps apps = activity.getSystemService(LauncherApps.class);
        if (apps == null) return false;

        View dropTarget = findView(activity.getWindow().getDecorView(), uninstallTarget);
        PopupMenu menu = new PopupMenu(activity, icon);
        menu.getMenu().add(0, 1, 0, label(activity, "app_info_drop_target_label", "应用信息", "App info"));
        if (supportsUninstall(dropTarget, info, icon, canUninstall)) {
            menu.getMenu().add(0, 2, 1, label(activity, "uninstall_drop_target_label", "卸载", "Uninstall"));
        }
        menu.setOnMenuItemClickListener(action -> {
            if (!enabled() || !icon.isAttachedToWindow() || icon.getTag() != info) return false;
            try {
                if (action.getItemId() == 1) {
                    apps.startAppDetailsActivity(component, user, null, null);
                } else if (action.getItemId() == 2 && supportsUninstall(dropTarget, info, icon, canUninstall)) {
                    uninstall.invoke(dropTarget, icon, info);
                } else {
                    return false;
                }
                return true;
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Unable to open app action", error);
                return false;
            }
        });
        menu.show();
        return true;
    }

    private static boolean supportsUninstall(View target, Object info, View icon, Method check) {
        try {
            return target != null && Boolean.TRUE.equals(check.invoke(target, info, icon));
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Uninstall eligibility unavailable", error);
            return false;
        }
    }

    private static boolean isOnHome(View icon, Class<?> workspace, Class<?> hotseat) {
        for (ViewParent parent = icon.getParent(); parent != null; parent = parent.getParent()) {
            if (workspace.isInstance(parent) || hotseat.isInstance(parent)) return true;
        }
        return false;
    }

    private static View findView(View view, Class<?> type) {
        if (type.isInstance(view)) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = findView(group.getChildAt(i), type);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static CharSequence label(Activity activity, String key, String zh, String en) {
        var resources = activity.getResources();
        int id = resources.getIdentifier(key, "string", activity.getPackageName());
        if (id != 0) return resources.getText(id);
        return "zh".equals(resources.getConfiguration().getLocales().get(0).getLanguage()) ? zh : en;
    }

    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name, args);
        if (method.getReturnType() != result) throw new NoSuchMethodException(name);
        method.setAccessible(true);
        return method;
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type || Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException(name);
        field.setAccessible(true);
        return field;
    }

    private static boolean enabled() {
        return ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_ICON_MENU);
    }
}
