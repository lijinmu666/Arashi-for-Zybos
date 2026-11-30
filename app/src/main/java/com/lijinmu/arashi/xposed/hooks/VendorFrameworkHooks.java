package com.lijinmu.arashi.xposed.hooks;

import android.os.Binder;
import android.util.Log;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/** Optional vendor gates only. No Android permission, owner or signature checks are hooked. */
public final class VendorFrameworkHooks {
    private static final String TAG = "[Arashi-VendorFramework]";

    private VendorFrameworkHooks() {}

    public static void hookSystemServer(XposedModule module, ClassLoader loader) {
        hookDebugApi(module, loader);
        hookSerialPackageFilter(module, loader);
    }

    private static void hookDebugApi(XposedModule module, ClassLoader loader) {
        try {
            Class<?> service = Class.forName("com.android.server.ZybosSysApiService", false, loader);
            Method gate = Reflect.findMethodExact(service, "enforceCallerIsSystem");
            if (gate == null || gate.getReturnType() != void.class) return;
            module.hook(gate).intercept(chain -> {
                int uid = Binder.getCallingUid();
                if ((uid == 0 || uid == 2000)
                        && ConfigManager.isEnabledCached(HookConfig.KEY_ALLOW_ZYB_SYSTEM_API)) return null;
                // Keep the original caller identity throughout the actual Binder transaction.
                // In particular, a later framework permission check must still see Shell.
                return chain.proceed();
            });
            deoptimize(module, service, "onTransact");
        } catch (Throwable error) {
            Log.w(TAG, "Vendor API entry gate unavailable", error);
        }
    }

    private static void hookSerialPackageFilter(XposedModule module, ClassLoader loader) {
        // Android 14 uses InstallPackageHelper; older vendor layouts may keep it on PMS.
        for (String owner : new String[] { "com.android.server.pm.InstallPackageHelper",
                "com.android.server.pm.PackageManagerService" }) {
            try {
                Class<?> type = Class.forName(owner, false, loader);
                Method gate = Reflect.findMethodExact(type, "shouldBlockPackage", String.class, int.class);
                if (gate == null || gate.getReturnType() != boolean.class) continue;
                module.hook(gate).intercept(chain ->
                        ConfigManager.isEnabledCached(HookConfig.KEY_DISABLE_SN_PACKAGE_FILTER)
                                ? false : chain.proceed());
                // Leave scan flags, APK parsing, signing and package reconciliation intact.
                deoptimize(module, type, "addForInitLI");
            } catch (ClassNotFoundException absent) {
                // This layout does not exist on every supported firmware.
            } catch (Throwable error) {
                Log.w(TAG, "Vendor SN scan gate unavailable: " + owner, error);
            }
        }
    }

    private static void deoptimize(XposedModule module, Class<?> type, String name) {
        for (Method method : type.getDeclaredMethods()) {
            if (!method.getName().equals(name)) continue;
            try { module.deoptimize(method); }
            catch (Throwable error) { Log.w(TAG, "Cannot deoptimize " + method, error); }
        }
    }
}
