package com.lijinmu.arashi.xposed.hooks;

import android.content.Intent;
import android.util.Log;

import io.github.libxposed.api.XposedModule;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Method;

public final class RestrictionHooks {

    private static final String TAG = "[Arashi-Restrict]";

    private RestrictionHooks() {
    }

public static void hookSystemServer(XposedModule mod, ClassLoader cl) {
hookAllowUsb(mod, cl);

hookAllowWallpaper(mod, cl);

hookDetailBlacklist(mod, cl);

        Log.i(TAG, "restriction hooks initialized");
    }

    private static void hookAllowUsb(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> clz = Class.forName("com.android.server.ZybosSysApiService", false, cl);
            Method m = Reflect.findMethodExact(clz, "isDisallowUSB");
            if (m == null) {
                Log.w(TAG, "isDisallowUSB not found");
                return;
            }
            mod.hook(m).intercept(chain -> {
                if (ConfigManager.isEnabled(HookConfig.KEY_ALLOW_USB)) {
                    Log.i(TAG, "isDisallowUSB -> false");
                    return false;
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            Log.w(TAG, "isDisallowUSB hook failed: " + t);
        }
    }

    private static void hookAllowWallpaper(XposedModule mod, ClassLoader cl) {
        // All four A12/A14 samples place the vendor whitelist at this gate.
        // Keep WallpaperManagerService.isSetWallpaperAllowed original: it also
        // validates the calling UID/package and Android user/device-owner policy.
        try {
            Class<?> injector = Class.forName(
                    "com.android.server.wallpaper.ZybWallpaperInjector", false, cl);
            Method gate = Reflect.findMethodExact(injector, "allowedSetWallpaper", String.class);
            if (gate != null && gate.getReturnType() == boolean.class) {
                mod.hook(gate).intercept(chain -> {
                    if (ConfigManager.isEnabled(HookConfig.KEY_ALLOW_WALLPAPER)) return true;
                    return chain.proceed();
                });
                Log.i(TAG, "Vendor wallpaper whitelist hook registered");
            } else {
                Log.w(TAG, "allowedSetWallpaper(String): boolean not found");
            }
        } catch (Throwable error) {
            Log.w(TAG, "Vendor wallpaper whitelist unavailable", error);
        }
        // Deoptimize the real service callers, not the injector class. Its small
        // whitelist method may have been inlined into these A12/A14 entry points.
        try {
            Class<?> service = Class.forName(
                    "com.android.server.wallpaper.WallpaperManagerService", false, cl);
            deoptimizeNamed(mod, service, "isSetWallpaperAllowed", "setWallpaper",
                    "clearWallpaper", "setWallpaperComponent", "setWallpaperComponentChecked");
        } catch (Throwable error) {
            Log.w(TAG, "Wallpaper service callers unavailable", error);
        }
    }

    private static void hookDetailBlacklist(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> clz = Class.forName(
                    "com.android.server.wm.ActivityTaskManagerService", false, cl);
            Method m = Reflect.findMethodExact(clz, "isDisabledDetailApp",
                    String.class, Intent.class);
            if (m == null) {
                Log.w(TAG, "isDisabledDetailApp not found");
                return;
            }
            mod.hook(m).intercept(chain -> {
                if (ConfigManager.isEnabled(HookConfig.KEY_CLEAR_DETAIL_BLACK)) {
                    Log.i(TAG, "isDisabledDetailApp -> false");
                    return false;
                }
                return chain.proceed();
            });
            deoptimizeNamed(mod, clz, "startActivityAsUser");
            Log.i(TAG, "isDisabledDetailApp hook registered");
        } catch (Throwable t) {
            Log.w(TAG, "isDisabledDetailApp hook failed: " + t);
        }
    }

    private static void deoptimizeNamed(XposedModule mod, Class<?> owner, String... names) {
        for (Method method : owner.getDeclaredMethods()) {
            for (String name : names) {
                if (!name.equals(method.getName())) continue;
                try { mod.deoptimize(method); }
                catch (Throwable error) { Log.w(TAG, "Cannot deoptimize restriction caller " + method, error); }
                break;
            }
        }
    }

}
