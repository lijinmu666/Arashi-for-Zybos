package com.lijinmu.arashi.xposed.hooks;

import android.content.ComponentName;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.util.SparseArray;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** The supplied 3.4.0 framework embeds Settings-only checks in both setters. */
public final class LegacyWallpaperHooks {
    private static final String TAG = "[Arashi-Wallpaper340]";
    private LegacyWallpaperHooks() {}

    public static void hookSystemServer(XposedModule module, ClassLoader loader) {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties", false, loader);
            String version = (String) properties.getDeclaredMethod("get", String.class)
                    .invoke(null, "ro.build.version.os");
            if (version == null || !version.trim().matches("V?3\\.4\\.0(?:[._+\\-].*)?")) return;
            // Never use the legacy replacement on an Injector-based firmware.
            try {
                Class.forName("com.android.server.wallpaper.ZybWallpaperInjector", false, loader);
                return;
            } catch (ClassNotFoundException expected) { }
            Class<?> service = Class.forName("com.android.server.wallpaper.WallpaperManagerService", false, loader);
            installStatic(module, loader, service);
            installLive(module, service);
        } catch (Throwable error) {
            Log.w(TAG, "Legacy wallpaper layout unavailable", error);
        }
    }

    private static void installStatic(XposedModule module, ClassLoader loader, Class<?> service) {
        try {
            StaticPipeline pipeline = new StaticPipeline(loader, service);
            module.hook(pipeline.entry).intercept(chain -> {
                if (!enabledFor(chain.getArg(1))) return chain.proceed();
                return pipeline.set(chain.getThisObject(), chain.getArgs().toArray());
            });
            deoptimizeBinder(module, loader);
            Log.i(TAG, "3.4.0 static wallpaper setter registered");
        } catch (Throwable error) {
            Log.w(TAG, "Legacy static wallpaper setter unavailable", error);
        }
    }

    private static void installLive(XposedModule module, Class<?> service) {
        try {
            Gates gates = new Gates(service);
            Method entry = require(service, "setWallpaperComponentChecked", void.class,
                    ComponentName.class, String.class, int.class);
            Method bind = require(service, "setWallpaperComponent", void.class,
                    ComponentName.class, int.class);
            module.hook(entry).intercept(chain -> {
                if (!enabledFor(chain.getArg(1))) return chain.proceed();
                Object owner = chain.getThisObject();
                String pkg = (String) chain.getArg(1);
                if (gates.allowed(owner, pkg)) {
                    // This retained private method performs SET_WALLPAPER_COMPONENT,
                    // incoming-user, service permission/metadata and binding checks.
                    call(bind, owner, chain.getArg(0), chain.getArg(2));
                }
                return null;
            });
            deoptimizeBinder(module, service.getClassLoader());
            Log.i(TAG, "3.4.0 live wallpaper setter registered");
        } catch (Throwable error) {
            Log.w(TAG, "Legacy live wallpaper setter unavailable", error);
        }
    }

    private static void deoptimizeBinder(XposedModule module, ClassLoader loader) {
        try {
            Class<?> stub = Class.forName("android.app.IWallpaperManager$Stub", false, loader);
            for (Method method : stub.getDeclaredMethods()) {
                if (!"onTransact".equals(method.getName())) continue;
                try { module.deoptimize(method); }
                catch (Throwable error) { Log.w(TAG, "Cannot deoptimize wallpaper Binder caller", error); }
            }
        } catch (ClassNotFoundException absent) {
            Log.w(TAG, "Wallpaper Binder caller unavailable", absent);
        }
    }

    private static boolean enabledFor(Object pkg) {
        return ConfigManager.isEnabled(HookConfig.KEY_ALLOW_WALLPAPER)
                && !"com.android.settings".equals(pkg);
    }

    private static final class Gates {
        final Method supported, allowed;
        Gates(Class<?> service) throws Exception {
            supported = require(service, "isWallpaperSupported", boolean.class, String.class);
            allowed = require(service, "isSetWallpaperAllowed", boolean.class, String.class);
        }
        boolean allowed(Object owner, String pkg) throws Throwable {
            // Execute both original gates with the real caller and real package.
            return Boolean.TRUE.equals(call(supported, owner, pkg))
                    && Boolean.TRUE.equals(call(allowed, owner, pkg));
        }
    }

    private static final class StaticPipeline {
        final Method entry, incomingUser, permission, foreground, migrate, dataForUser, write;
        final Gates gates;
        final Field lock, lockWallpapers, pending, whichPending, complete, fromForeground, crop, backup;

        StaticPipeline(ClassLoader loader, Class<?> service) throws Exception {
            Class<?> callback = Class.forName("android.app.IWallpaperManagerCallback", false, loader);
            Class<?> data = Class.forName(service.getName() + "$WallpaperData", false, loader);
            Class<?> activityManager = Class.forName("android.app.ActivityManager", false, loader);
            entry = require(service, "setWallpaper", ParcelFileDescriptor.class,
                    String.class, String.class, Rect.class, boolean.class, Bundle.class,
                    int.class, callback, int.class);
            incomingUser = require(activityManager, "handleIncomingUser", int.class,
                    int.class, int.class, int.class, boolean.class, boolean.class, String.class, String.class);
            permission = require(service, "checkPermission", void.class, String.class);
            foreground = require(service, "lambda$setWallpaper$10$WallpaperManagerService", Boolean.class, String.class);
            migrate = require(service, "migrateSystemToLockWallpaperLocked", void.class, int.class);
            dataForUser = require(service, "getWallpaperSafeLocked", data, int.class, int.class);
            write = require(service, "updateWallpaperBitmapLocked", ParcelFileDescriptor.class,
                    String.class, data, Bundle.class);
            gates = new Gates(service);
            lock = field(service, "mLock", Object.class);
            lockWallpapers = field(service, "mLockWallpaperMap", SparseArray.class);
            pending = field(data, "imageWallpaperPending", boolean.class);
            whichPending = field(data, "whichPending", int.class);
            complete = field(data, "setComplete", callback);
            fromForeground = field(data, "fromForegroundApp", boolean.class);
            crop = field(data, "cropHint", Rect.class);
            backup = field(data, "allowBackup", boolean.class);
        }

        Object set(Object owner, Object[] args) throws Throwable {
            // Mirrors the supplied DEX body, omitting only its Settings package comparison.
            String name = (String) args[0];
            String pkg = (String) args[1];
            Rect hint = (Rect) args[2];
            int which = (Integer) args[5];
            int user = (Integer) call(incomingUser, null, Binder.getCallingPid(), Binder.getCallingUid(),
                    args[7], false, true, "changing wallpaper", null);
            call(permission, owner, "android.permission.SET_WALLPAPER");
            if ((which & 3) == 0) throw new IllegalArgumentException("Must specify a valid wallpaper category to set");
            if (!gates.allowed(owner, pkg)) return null;
            if (hint == null) hint = new Rect(0, 0, 0, 0);
            else if (hint.width() < 0 || hint.height() < 0 || hint.left < 0 || hint.top < 0) {
                throw new IllegalArgumentException("Invalid crop rect supplied: " + hint);
            }
            boolean inForeground;
            long identity = Binder.clearCallingIdentity();
            try { inForeground = (Boolean) call(foreground, owner, pkg); }
            finally { Binder.restoreCallingIdentity(identity); }
            synchronized (lock.get(owner)) {
                if (which == 1 && ((SparseArray<?>) lockWallpapers.get(owner)).get(user) == null) {
                    call(migrate, owner, user);
                }
                Object data = call(dataForUser, owner, user, which);
                identity = Binder.clearCallingIdentity();
                try {
                    Object fd = call(write, owner, name, data, args[4]);
                    if (fd != null) {
                        pending.setBoolean(data, true);
                        whichPending.setInt(data, which);
                        complete.set(data, args[6]);
                        fromForeground.setBoolean(data, inForeground);
                        ((Rect) crop.get(data)).set(hint);
                        backup.setBoolean(data, (Boolean) args[3]);
                    }
                    return fd;
                } finally { Binder.restoreCallingIdentity(identity); }
            }
        }
    }

    private static Method require(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method method = Reflect.findMethodExact(owner, name, args);
        if (method == null || method.getReturnType() != result) throw new NoSuchMethodException(owner.getName() + "." + name);
        return method;
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type) throw new NoSuchFieldException(owner.getName() + "." + name);
        field.setAccessible(true);
        return field;
    }

    private static Object call(Method method, Object owner, Object... args) throws Throwable {
        try { return method.invoke(owner, args); }
        catch (InvocationTargetException error) { throw error.getCause(); }
    }
}
