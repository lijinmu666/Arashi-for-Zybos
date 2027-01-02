package com.lijinmu.arashi.xposed;

import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** The self-scope hook invokes the existing hidden system APIs from its module class loader. */
public final class LiveWallpaperPickerBridge {
    private LiveWallpaperPickerBridge() {}

    public static boolean apply(Context context, ComponentName component, int which) throws Throwable {
        return invokeManager(context, component, which);
    }

    public static boolean supportsIndependentLock(Context context) {
        return queryIndependentLock(context);
    }

    public static boolean queryIndependentLock(Context context) {
        try {
            WallpaperManager manager = WallpaperManager.getInstance(context);
            Method capability = Reflect.findMethodExact(WallpaperManager.class, "isLockscreenLiveWallpaperEnabled");
            Method setter = Reflect.findMethodExact(WallpaperManager.class,
                    "setWallpaperComponentWithFlags", ComponentName.class, int.class);
            return capability != null && setter != null && Boolean.TRUE.equals(capability.invoke(manager));
        } catch (Throwable unavailable) {
            return false;
        }
    }

    public static boolean invokeManager(Context context, ComponentName component, int which) throws Throwable {
        if (which < 1 || which > 3) throw new IllegalArgumentException("Invalid wallpaper destination");
        WallpaperManager manager = WallpaperManager.getInstance(context);
        boolean independent = queryIndependentLock(context);
        if (which == WallpaperManager.FLAG_LOCK && !independent) {
            throw new IllegalArgumentException("系统不支持单独设置锁屏动态壁纸");
        }
        Method setter = Reflect.findMethodExact(WallpaperManager.class,
                "setWallpaperComponentWithFlags", ComponentName.class, int.class);
        try {
            if (setter != null) return Boolean.TRUE.equals(setter.invoke(manager, component, which));
            setter = Reflect.findMethodExact(WallpaperManager.class, "setWallpaperComponent", ComponentName.class);
            if (setter == null) throw new IllegalStateException("系统动态壁纸接口不可用");
            return Boolean.TRUE.equals(setter.invoke(manager, component));
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }
}
