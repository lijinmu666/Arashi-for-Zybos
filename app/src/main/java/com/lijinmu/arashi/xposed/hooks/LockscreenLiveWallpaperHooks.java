package com.lijinmu.arashi.xposed.hooks;

import android.os.Build;
import android.util.Log;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/** Enables the retained Android 14 independent lock-screen wallpaper pipeline at startup. */
public final class LockscreenLiveWallpaperHooks {
    private static final String TAG = "[Arashi-LockWallpaper]";
    private static final String FEATURE_PROPERTY = "persist.wm.debug.lockscreen_live_wallpaper";

    private LockscreenLiveWallpaperHooks() {}

    public static void hookSystemServer(XposedModule module, ClassLoader loader) {
        if (Build.VERSION.SDK_INT < 34) return;
        try {
            Class<?> service = Class.forName(
                    "com.android.server.wallpaper.WallpaperManagerService", false, loader);
            Field flag = service.getDeclaredField("mIsLockscreenLiveWallpaperEnabled");
            Method supported = Reflect.findMethodExact(service, "isLockscreenLiveWallpaperEnabled");
            if (flag.getType() != boolean.class || supported == null
                    || supported.getReturnType() != boolean.class) {
                Log.w(TAG, "Independent lock-screen wallpaper pipeline unavailable");
                return;
            }
            Class<?> properties = Class.forName("android.os.SystemProperties", false, loader);
            Method getBoolean = Reflect.findMethodExact(properties, "getBoolean", String.class, boolean.class);
            if (getBoolean == null) return;
            module.hook(getBoolean).intercept(chain -> {
                if (FEATURE_PROPERTY.equals(chain.getArg(0))
                        && ConfigManager.isEnabledCached(HookConfig.KEY_ALLOW_WALLPAPER)) {
                    Log.i(TAG, "Enabling independent lock-screen live wallpaper");
                    return true;
                }
                return chain.proceed();
            });
            // All three sample constructors read and cache the feature property.
            // Deoptimize each caller so an inlined property read cannot disagree.
            for (String name : new String[] {
                    "com.android.server.wallpaper.WallpaperDataParser",
                    "com.android.server.wallpaper.WallpaperManagerService",
                    "com.android.server.wm.WallpaperController"
            }) {
                Class<?> owner = Class.forName(name, false, loader);
                for (Constructor<?> constructor : owner.getDeclaredConstructors()) {
                    module.deoptimize(constructor);
                }
            }
            Log.i(TAG, "Lock-screen live wallpaper startup hook registered");
        } catch (Throwable error) {
            Log.w(TAG, "Lock-screen live wallpaper hook unavailable", error);
        }
    }
}
