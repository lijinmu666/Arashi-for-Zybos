package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
import android.content.ComponentName;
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

import io.github.libxposed.api.XposedModule;

/** Adds app actions at the workspace's native icon-long-press dispatch point. */
public final class LauncherIconMenuHooks {
    private static final String TAG = "[Arashi-LauncherIconMenu]";
    private static final String PREFIX = "com.android.launcher3.";

    // These helpers are called after the firmware's long-press and launcher-state checks.
    private static final Layout[] LAYOUTS = {
            new Layout("e9.i", "y1", "k8.e", "l", "views.q", "K", "s"),
            new Layout("n9.p", "m2", "n8.g", "k", "views.r", "M", "t"),
            new Layout("h9.o", "e2", "i8.g", "k", "views.r", "M", "t"),
    };

    private record Layout(String helper, String launcher, String item, String options,
                          String listener, String component, String user) {}

    private LauncherIconMenuHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        for (Layout layout : LAYOUTS) {
            try {
                install(module, loader, layout);
                return;
            } catch (ClassNotFoundException | NoSuchMethodException | NoSuchFieldException mismatch) {
                // Another sampled firmware layout may match this launcher.
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Log.w(TAG, "Unable to hook workspace app actions", error);
                return;
            }
        }
        Log.w(TAG, "No matching workspace app-action signature");
    }

    private static void install(XposedModule module, ClassLoader loader, Layout layout)
            throws ReflectiveOperationException {
        Class<?> launcher = loader.loadClass(PREFIX + layout.launcher());
        Class<?> item = loader.loadClass(layout.item());
        Class<?> options = loader.loadClass(PREFIX + "dragndrop." + layout.options());
        Method press = method(loader.loadClass(layout.helper()), "a", void.class,
                View.class, launcher, item, options);
        Method listener = method(loader.loadClass(PREFIX + layout.listener()), "onLongClick",
                boolean.class, View.class);
        if (!Modifier.isStatic(press.getModifiers()) || !Activity.class.isAssignableFrom(launcher)
                || !View.OnLongClickListener.class.isAssignableFrom(listener.getDeclaringClass())) {
            throw new NoSuchMethodException("Workspace long-press signature");
        }

        Class<?> bubble = loader.loadClass(PREFIX + "BubbleTextView");
        Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
        Class<?> hotseat = loader.loadClass(PREFIX + "Hotseat");
        Class<?> uninstallTarget = loader.loadClass(PREFIX + "SecondaryDropTarget");
        Method component = method(item, layout.component(), ComponentName.class);
        Field user = field(item, layout.user(), UserHandle.class);
        Field itemType = field(item, "b", int.class);
        Method canUninstall = method(uninstallTarget, "supportsAccessibilityDrop",
                boolean.class, item, View.class);
        Method uninstall = method(uninstallTarget, "onAccessibilityDrop",
                void.class, View.class, item);

        module.hook(press).intercept(chain -> {
            if (enabled()) {
                try {
                    View icon = (View) chain.getArg(0);
                    Activity activity = (Activity) chain.getArg(1);
                    Object info = chain.getArg(2);
                    if (bubble.isInstance(icon) && item.isInstance(info) && icon.getTag() == info
                            && itemType.getInt(info) == 0 && icon.isShown() && icon.hasWindowFocus()
                            && isOnHome(icon, workspace, hotseat)) {
                        ComponentName target = (ComponentName) component.invoke(info);
                        UserHandle profile = (UserHandle) user.get(info);
                        if (target != null && profile != null && showMenu(activity, icon, info, target,
                                profile, uninstallTarget, canUninstall, uninstall)) {
                            return null;
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Unable to show app actions", error);
                }
            }
            return chain.proceed();
        });
        module.deoptimize(listener);
        Log.i(TAG, "Workspace app actions installed for " + layout.launcher());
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
