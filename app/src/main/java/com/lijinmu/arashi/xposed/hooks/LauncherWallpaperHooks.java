package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.util.Log;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class LauncherWallpaperHooks {
    private static final String TAG = "[Arashi-Wallpaper]";
    private static final String LAUNCHER = "com.zuoyebang.iot.pad.launcher.LauncherActivity";
    private static final String WALLPAPER_OWNER = "$this_needLoadK12OrPreK12Period";
    private LauncherWallpaperHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        hookLauncher(module, loader, null);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader, Object info) {
        try {
            LauncherMaskLocator.Features features = LauncherDexFeatures.find(info);
            if (features != null) {
                if (features.wallpaperSnapshot() != null) {
                    hookSnapshot(module, loader, features.wallpaperSnapshot());
                }
                if (features.wallpaperCaller() != null) {
                    deoptimizeSnapshotCaller(module, loader, features.wallpaperCaller());
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "Cannot locate wallpaper pipeline", error);
        }
        // Optional snapshot classes must not prevent the window hooks registering.
        try {
            Class<?> launcher = Class.forName(LAUNCHER, false, loader);
            hookLifecycle(module, launcher, "onCreate", Bundle.class);
            hookLifecycle(module, launcher, "onStart");
            hookLifecycle(module, launcher, "onResume");
        } catch (Throwable error) {
            Log.w(TAG, "Launcher activity unavailable", error);
        }
    }

    private static boolean capturesWallpaperOwner(Class<?> target) {
        try {
            Field owner = target.getDeclaredField(WALLPAPER_OWNER);
            return LAUNCHER.equals(owner.getType().getName());
        } catch (NoSuchFieldException absent) {
            return false;
        }
    }

    private static void hookSnapshot(XposedModule module, ClassLoader loader, String name) {
        try {
            Class<?> snapshot = Class.forName(name, false, loader);
            if (!capturesWallpaperOwner(snapshot)) return;
            // The consumer has $rootView and must still run its coroutine bookkeeping.
            for (Field field : snapshot.getDeclaredFields()) {
                if ("$rootView".equals(field.getName())) return;
            }
            Method load = Reflect.findMethodExact(snapshot, "invokeSuspend", Object.class);
            if (load == null || load.getReturnType() != Object.class) return;
            module.hook(load).intercept(chain -> {
                // The original consumer casts this result to nullable Drawable and
                // calls setBackground(null), including asynchronous theme reloads.
                if (ConfigManager.isEnabled(HookConfig.KEY_ALLOW_WALLPAPER)) return null;
                return chain.proceed();
            });
            deoptimizeMethods(module, snapshot);
            Log.i(TAG, "Wallpaper snapshot registered: " + name);
        } catch (ClassNotFoundException absent) {
            // Candidates belong to different launcher builds.
        } catch (Throwable error) {
            Log.w(TAG, "Cannot hook wallpaper snapshot " + name, error);
        }
    }

    private static void deoptimizeSnapshotCaller(XposedModule module, ClassLoader loader, String name) {
        try {
            Class<?> caller = Class.forName(name, false, loader);
            if (!capturesWallpaperOwner(caller)
                    || caller.getDeclaredField("$rootView").getType() != View.class) return;
            deoptimizeMethods(module, caller);
        } catch (ClassNotFoundException | NoSuchFieldException absent) {
            // Never deoptimize unrelated classes with reused obfuscated names.
        } catch (Throwable error) {
            Log.w(TAG, "Cannot inspect wallpaper caller " + name, error);
        }
    }

    private static void deoptimizeMethods(XposedModule module, Class<?> target) {
        for (Method method : target.getDeclaredMethods()) {
            if (!"invoke".equals(method.getName()) && !"invokeSuspend".equals(method.getName())) continue;
            try { module.deoptimize(method); }
            catch (Throwable error) { Log.w(TAG, "Cannot deoptimize wallpaper caller " + method, error); }
        }
    }

    private static void hookLifecycle(XposedModule module, Class<?> launcher,
                                      String name, Class<?>... parameters) {
        try {
            Method lifecycle = Reflect.findMethodExact(launcher, name, parameters);
            // Do not hook a framework Activity method globally when absent here.
            if (lifecycle == null || lifecycle.getDeclaringClass() != launcher) return;
            module.hook(lifecycle).intercept(chain -> {
                Object result = chain.proceed();
                if (ConfigManager.isEnabled(HookConfig.KEY_ALLOW_WALLPAPER)) {
                    try {
                        showSystemWallpaper((Activity) chain.getThisObject());
                    } catch (Throwable error) {
                        Log.w(TAG, "Cannot expose system wallpaper", error);
                    }
                }
                return result;
            });
            Log.i(TAG, "Wallpaper lifecycle registered: " + name);
        } catch (Throwable error) {
            Log.w(TAG, "Cannot hook wallpaper lifecycle " + name, error);
        }
    }

    private static void showSystemWallpaper(Activity activity) {
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        int id = activity.getResources().getIdentifier("custom_container", "id", activity.getPackageName());
        View container = id == 0 ? null : activity.findViewById(id);
        if (container != null) container.setBackground(null);
    }
}
