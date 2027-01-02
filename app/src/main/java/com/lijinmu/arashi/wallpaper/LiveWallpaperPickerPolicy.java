package com.lijinmu.arashi.wallpaper;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.service.wallpaper.WallpaperService;

import com.lijinmu.arashi.security.SystemBrandCheck;
import com.lijinmu.arashi.xposed.HookConfig;

import java.util.List;

/** Only advertise the fallback when no other usable change-wallpaper activity exists. */
public final class LiveWallpaperPickerPolicy {
    public static final String ARASHI_PACKAGE = "com.lijinmu.arashi";
    public static final String ALIAS = ARASHI_PACKAGE + ".wallpaper.LiveWallpaperPicker";
    public enum NativePicker { AVAILABLE, MISSING, UNKNOWN }

    private LiveWallpaperPickerPolicy() {}

    public static boolean enabled(Context context) {
        return HookConfig.isEnabled(context.getSharedPreferences(HookConfig.PREF_NAME,
                Context.MODE_PRIVATE).getAll(), HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER)
                && SystemBrandCheck.isSupported();
    }

    private static List<ResolveInfo> nativeHandlers(Context context) {
        return context.getPackageManager().queryIntentActivities(
                new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER),
                PackageManager.MATCH_DEFAULT_ONLY);
    }

    private static ComponentName externalPicker(List<ResolveInfo> handlers) {
        if (handlers == null) throw new IllegalStateException("Picker query unavailable");
        for (ResolveInfo result : handlers) {
            ActivityInfo info = result.activityInfo;
            if (info != null && info.enabled && info.exported
                    && info.applicationInfo != null && info.applicationInfo.enabled
                    && !ARASHI_PACKAGE.equals(info.packageName)) {
                return new ComponentName(info.packageName, info.name);
            }
        }
        return null;
    }

    public static NativePicker nativePicker(Context context) {
        try {
            return externalPicker(nativeHandlers(context)) == null ? NativePicker.MISSING : NativePicker.AVAILABLE;
        } catch (RuntimeException unavailable) {
            return NativePicker.UNKNOWN;
        }
    }

    public static ComponentName nativePickerComponent(Context context) {
        try {
            return externalPicker(nativeHandlers(context));
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    public static NativePicker syncRegistration(Context context) {
        NativePicker nativePicker = nativePicker(context);
        boolean useFallback = enabled(context) && nativePicker == NativePicker.MISSING;
        PackageManager pm = context.getPackageManager();
        ComponentName alias = new ComponentName(context.getPackageName(), ALIAS);
        int desired = useFallback ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        try {
            if (pm.getComponentEnabledSetting(alias) != desired) {
                pm.setComponentEnabledSetting(alias, desired, PackageManager.DONT_KILL_APP);
            }
        } catch (RuntimeException ignored) {
            // The request handler independently rechecks all conditions.
        }
        return nativePicker;
    }

    public static WallpaperInfo wallpaperInfo(Context context, ComponentName component) {
        if (component == null) return null;
        try {
            Intent intent = new Intent(WallpaperService.SERVICE_INTERFACE).setPackage(component.getPackageName());
            for (ResolveInfo result : context.getPackageManager().queryIntentServices(intent,
                    PackageManager.GET_META_DATA)) {
                ServiceInfo info = result.serviceInfo;
                if (info != null && info.enabled && info.exported && info.applicationInfo != null
                        && info.applicationInfo.enabled
                        && component.equals(new ComponentName(info.packageName, info.name))
                        && "android.permission.BIND_WALLPAPER".equals(info.permission)) {
                    // Parsing the same WallpaperInfo metadata used by the platform rejects
                    // a generic Service that merely advertises the wallpaper action.
                    return new WallpaperInfo(context, result);
                }
            }
        } catch (Exception unavailable) {
            return null;
        }
        return null;
    }
}
