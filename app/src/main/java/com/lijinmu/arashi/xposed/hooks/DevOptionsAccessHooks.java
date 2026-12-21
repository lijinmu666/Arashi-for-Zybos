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
        hookExternalRestrictedPages(mod, cl);
        hookRestrictedFeatureControls(mod, cl);
        hookDeveloperTileRestrictions(mod, cl);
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

    private static void hookExternalRestrictedPages(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> policy = Class.forName("com.android.settings.ZybSecurityPolicy", false, cl);
            Method method = Reflect.findMethodExact(policy,
                    "shouldBlockExternalSettingsFragment", String.class, String.class);
            if (method == null) return;
            mod.hook(method).intercept(chain -> {
                // This method is exclusively the vendor's external Settings-page guard.
                // Every page it rejects is a specially restricted page.
                if (ConfigManager.isEnabled(HookConfig.KEY_DEV_OPTIONS)) {
                    return false;
                }
                return chain.proceed();
            });
            Log.i(TAG, "external restricted page access hook registered");
        } catch (ClassNotFoundException ignored) {
            // Older Settings has no external-fragment policy.
        } catch (Throwable error) {
            Log.w(TAG, "external restricted page access hook failed: " + error);
        }
    }

    private static void hookRestrictedFeatureControls(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> policy = Class.forName("com.android.settings.ZybSecurityPolicy", false, cl);
            for (String name : new String[] {
                    "shouldDisableWifiProxy", "shouldDisableCaCertificateInstall"
            }) {
                Method method = Reflect.findMethodExact(policy, name);
                if (method == null) continue;
                mod.hook(method).intercept(chain -> {
                    if (ConfigManager.isEnabled(HookConfig.KEY_DEV_OPTIONS)) return false;
                    return chain.proceed();
                });
            }
            Log.i(TAG, "restricted Settings feature controls hook registered");
        } catch (ClassNotFoundException ignored) {
            // Older Settings has no shared security policy.
        } catch (Throwable error) {
            Log.w(TAG, "restricted Settings feature controls hook failed: " + error);
        }
    }

    private static void hookDeveloperTileRestrictions(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> policy = Class.forName("com.android.settings.ZybSecurityPolicy", false, cl);
            Method method = Reflect.findMethodExact(policy, "isRestrictionEnabled");
            if (method == null) return;
            mod.hook(method).intercept(chain -> {
                if (ConfigManager.isEnabled(HookConfig.KEY_DEV_OPTIONS)) {
                    for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
                        if (frame.getClassName().startsWith("com.android.settings.development.qstile.")) {
                            return false;
                        }
                    }
                }
                return chain.proceed();
            });
            // These callers can contain an inlined copy of the small policy getter.
            deoptimize(mod, cl,
                    "com.android.settings.development.qstile.DevelopmentTilePreferenceController",
                    "displayPreference");
            deoptimize(mod, cl,
                    "com.android.settings.development.qstile.DevelopmentTiles$WirelessDebugging",
                    "onStartListening", "onClick", "onStopListening");
            Log.i(TAG, "developer tile restriction hook registered");
        } catch (ClassNotFoundException ignored) {
            // Older Settings has no shared security policy.
        } catch (Throwable error) {
            Log.w(TAG, "developer tile restriction hook failed: " + error);
        }
    }

    private static void deoptimize(XposedModule mod, ClassLoader cl, String owner, String... names) {
        try {
            for (Method method : Class.forName(owner, false, cl).getDeclaredMethods()) {
                for (String name : names) {
                    if (!method.getName().equals(name)) continue;
                    try {
                        mod.deoptimize(method);
                    } catch (Throwable error) {
                        Log.w(TAG, "developer caller deoptimization failed: " + method + ": " + error);
                    }
                    break;
                }
            }
        } catch (ClassNotFoundException ignored) {
            // Optional target on older Settings.
        }
    }
}
