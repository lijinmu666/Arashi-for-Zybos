package com.lijinmu.arashi.xposed.hooks;

import android.content.ContentResolver;
import android.util.Log;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/** Access checks shared by older Settings and ZPD1321 Settings 4.0.1. */
public final class DevOptionsAccessHooks {
    private static final String TAG = "[Arashi-DevOpt]";

    private DevOptionsAccessHooks() {}

    public static void hookSettings(XposedModule mod, ClassLoader cl) {
        hookAdbVisibility(mod, cl);
        hookExternalDeveloperPages(mod, cl);
    }

    private static void hookAdbVisibility(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> global = Class.forName("android.provider.Settings$Global", false, cl);
            // Both signatures occur in vendor Settings; do not persist a global setting.
            for (Class<?>[] parameters : new Class<?>[][] {
                    {ContentResolver.class, String.class, int.class},
                    {ContentResolver.class, String.class}
            }) {
                Method method = Reflect.findMethodExact(global, "getInt", parameters);
                if (method == null) continue;
                mod.hook(method).intercept(chain -> {
                    Object key = chain.getArg(1);
                    if (("special_enable_adb_debug".equals(key)
                            || "zpad_prop_special_settings".equals(key))
                            && ConfigManager.isEnabled(HookConfig.KEY_DEV_OPTIONS)) {
                        return 1;
                    }
                    return chain.proceed();
                });
            }
        } catch (Throwable error) {
            Log.w(TAG, "developer ADB visibility hook failed: " + error);
        }
    }

    private static void hookExternalDeveloperPages(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> policy = Class.forName("com.android.settings.ZybSecurityPolicy", false, cl);
            Method method = Reflect.findMethodExact(policy,
                    "shouldBlockExternalSettingsFragment", String.class, String.class);
            if (method == null) return;
            mod.hook(method).intercept(chain -> {
                Object fragment = chain.getArg(0);
                // This policy also guards certificates, VPN, proxy and other pages.
                // Exempt only the two developer pages blocked by Settings 4.0.1.
                if (("com.android.settings.development.DevelopmentSettingsDashboardFragment".equals(fragment)
                        || "com.android.settings.development.qstile.DevelopmentTileConfigFragment".equals(fragment))
                        && ConfigManager.isEnabled(HookConfig.KEY_DEV_OPTIONS)) {
                    return false;
                }
                return chain.proceed();
            });
            Log.i(TAG, "external developer page access hook registered");
        } catch (ClassNotFoundException ignored) {
            // Older Settings has no external-fragment policy.
        } catch (Throwable error) {
            Log.w(TAG, "external developer page access hook failed: " + error);
        }
    }
}
