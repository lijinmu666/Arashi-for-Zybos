package com.lijinmu.arashi.xposed;

import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** The self-scope hook invokes the existing hidden system API from its module class loader. */
public final class LiveWallpaperPickerBridge {
    private LiveWallpaperPickerBridge() {}

    public static boolean apply(Context context, ComponentName component) throws Throwable {
        return invokeManager(context, component);
    }

    public static boolean invokeManager(Context context, ComponentName component) throws Throwable {
        WallpaperManager manager = WallpaperManager.getInstance(context);
        Method setter = Reflect.findMethodExact(WallpaperManager.class, "setWallpaperComponent", ComponentName.class);
        if (setter == null) throw new IllegalStateException("系统动态壁纸接口不可用");
        try {
            return Boolean.TRUE.equals(setter.invoke(manager, component));
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }
}
