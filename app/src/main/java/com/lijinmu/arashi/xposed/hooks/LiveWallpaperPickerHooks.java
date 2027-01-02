package com.lijinmu.arashi.xposed.hooks;

import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Binder;
import android.os.UserHandle;
import android.util.Log;

import com.lijinmu.arashi.wallpaper.LiveWallpaperPickerPolicy;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.LiveWallpaperPickerBridge;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

import io.github.libxposed.api.XposedModule;

/** Only the confirmed Arashi fallback request reaches the original privileged wallpaper binder. */
public final class LiveWallpaperPickerHooks {
    private static final String TAG = "[Arashi-LiveWallpaperPicker]";
    private static final String ARASHI = LiveWallpaperPickerPolicy.ARASHI_PACKAGE;
    private LiveWallpaperPickerHooks() {}

    public static void hookSelf(XposedModule module, ClassLoader loader) {
        try {
            Class<?> bridge = Class.forName("com.lijinmu.arashi.xposed.LiveWallpaperPickerBridge", false, loader);
            Method entry = Reflect.findMethodExact(bridge, "apply", Context.class, ComponentName.class, int.class);
            if (entry != null) {
                module.hook(entry).intercept(chain -> LiveWallpaperPickerBridge.invokeManager(
                        (Context) chain.getArg(0), (ComponentName) chain.getArg(1), (Integer) chain.getArg(2)));
            }
            Method capability = Reflect.findMethodExact(bridge, "supportsIndependentLock", Context.class);
            if (capability != null) {
                module.hook(capability).intercept(chain ->
                        LiveWallpaperPickerBridge.queryIndependentLock((Context) chain.getArg(0)));
            }
        } catch (Throwable error) {
            Log.w(TAG, "Fallback picker client bridge unavailable", error);
        }
    }

    public static void hookSystemServer(XposedModule module, ClassLoader loader) {
        try {
            Class<?> service = Class.forName("com.android.server.wallpaper.WallpaperManagerService", false, loader);
            Method supported = Reflect.findMethodExact(service, "isWallpaperSupported", String.class);
            Method allowed = Reflect.findMethodExact(service, "isSetWallpaperAllowed", String.class);
            if (supported == null || allowed == null) return;
            // Android 14 has an additional wallpaper destination argument; Android 12 doesn't.
            Method checked = Reflect.findMethodExact(service, "setWallpaperComponentChecked",
                    ComponentName.class, String.class, int.class, int.class);
            Method setter = Reflect.findMethodExact(service, "setWallpaperComponent",
                    ComponentName.class, String.class, int.class, int.class);
            boolean withFlags = checked != null && setter != null;
            if (!withFlags) {
                checked = Reflect.findMethodExact(service, "setWallpaperComponentChecked",
                        ComponentName.class, String.class, int.class);
                setter = Reflect.findMethodExact(service, "setWallpaperComponent", ComponentName.class, int.class);
            }
            if (checked == null || setter == null || checked.getReturnType() != void.class
                    || (setter.getReturnType() != void.class && setter.getReturnType() != boolean.class)) {
                Log.w(TAG, "Recognizable wallpaper setter unavailable");
                return;
            }
            final Method target = setter;
            final boolean flags = withFlags;
            final Method independent = Reflect.findMethodExact(service, "isLockscreenLiveWallpaperEnabled");
            module.hook(checked).setPriority(XposedModule.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedModule.ExceptionMode.PASSTHROUGH).intercept(chain -> {
                if (!ARASHI.equals(chain.getArg(1))
                        || !ConfigManager.isEnabled(HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER)) {
                    return chain.proceed();
                }
                Object owner = chain.getThisObject();
                Object raw = Reflect.getObjectField(owner, "mContext");
                if (!(raw instanceof Context context)) return chain.proceed();
                int uid = Binder.getCallingUid();
                int userId = (Integer) chain.getArg(flags ? 3 : 2);
                int which = flags ? (Integer) chain.getArg(2) : 3;
                // Only an actual Arashi UID may request its own user's wallpaper; no global
                // permission grant, cross-user call, or generic wallpaper-service bypass.
                if (uid < 10000 || userId != uid / 100000 || which < 1 || which > 3
                        || !isArashiUid(context, uid)
                        || !(chain.getArg(0) instanceof ComponentName component)) {
                    return chain.proceed();
                }
                if (which == WallpaperManager.FLAG_LOCK
                        && (!flags || independent == null || !Boolean.TRUE.equals(invoke(independent, owner)))) {
                    throw new IllegalArgumentException("Independent lock-screen live wallpaper unavailable");
                }
                if (!validFallback(context, uid, component)) {
                    throw new SecurityException("No valid fallback live wallpaper request");
                }
                // Preserve the platform's UID/package, AppOps and device/user policy checks
                // under the caller's original Binder identity.
                if (!Boolean.TRUE.equals(invoke(supported, owner, ARASHI))
                        || !Boolean.TRUE.equals(invoke(allowed, owner, ARASHI))) {
                    throw new SecurityException("Wallpaper setting is not allowed");
                }
                // Perform only this validated request as system; the retained native setter
                // continues to bind and validate the requested WallpaperService.
                long identity = Binder.clearCallingIdentity();
                try {
                    Object result = flags
                            ? invoke(target, owner, component, ARASHI, which, userId)
                            : invoke(target, owner, component, userId);
                    if (Boolean.FALSE.equals(result)) throw new IllegalStateException("Wallpaper service rejected component");
                    return null;
                } finally {
                    Binder.restoreCallingIdentity(identity);
                }
            });
            try {
                Class<?> stub = Class.forName("android.app.IWallpaperManager$Stub", false, loader);
                for (Method method : stub.getDeclaredMethods()) {
                    if ("onTransact".equals(method.getName())) module.deoptimize(method);
                }
            } catch (Throwable error) {
                Log.w(TAG, "Unable to deoptimize wallpaper Binder caller", error);
            }
            Log.i(TAG, "Fallback wallpaper setter hook registered");
        } catch (Throwable error) {
            Log.w(TAG, "Fallback wallpaper setter unavailable", error);
        }
    }

    private static boolean isArashiUid(Context context, int uid) {
        String[] packages = context.getPackageManager().getPackagesForUid(uid);
        return packages != null && Arrays.asList(packages).contains(ARASHI);
    }

    private static boolean validFallback(Context context, int uid, ComponentName component) {
        long identity = Binder.clearCallingIdentity();
        try {
            Context userContext = context;
            if (uid / 100000 != 0) {
                Method asUser = Reflect.findMethodExact(context.getClass(), "createContextAsUser",
                        UserHandle.class, int.class);
                if (asUser == null) return false;
                userContext = (Context) invoke(asUser, context, UserHandle.getUserHandleForUid(uid), 0);
            }
            return LiveWallpaperPickerPolicy.nativePicker(userContext) == LiveWallpaperPickerPolicy.NativePicker.MISSING
                    && LiveWallpaperPickerPolicy.wallpaperInfo(userContext, component) != null;
        } catch (Throwable unavailable) {
            return false;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private static Object invoke(Method method, Object owner, Object... args) throws Throwable {
        try {
            return method.invoke(owner, args);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }
}
