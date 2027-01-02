package com.lijinmu.arashi.xposed;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;

/** Compatibility policy; detection never changes or removes the other application. */
public final class HookConflictPolicy {
    public static final String CONFLICT_PACKAGE = "io.Haomiao.arash.fork";
    public static final String UI_PREF_NAME = "ui";
    public static final String IGNORE_KEY = "ignore_hook_version_limits";
    public static final String PRESENT_KEY = "hook_conflict_package_present";

    private HookConflictPolicy() {}

    public static boolean isRestrictedScope(String pkg) {
        return "android".equals(pkg) || "com.android.systemui".equals(pkg)
                || LauncherTarget.LEGACY.equals(pkg) || LauncherTarget.ANDROID_14.equals(pkg);
    }

    public static boolean ignored(Context context) {
        return context.getSharedPreferences(UI_PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(IGNORE_KEY, false);
    }

    /** null means the package manager could not be queried, not that the app is absent. */
    public static Boolean installed(Context context) {
        if (context == null) return null;
        try {
            context.getPackageManager().getPackageInfo(CONFLICT_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException absent) {
            return false;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    /** AOSP's packages.list uses the exact package name as its first whitespace-delimited field. */
    static boolean containsPackage(Reader source) throws IOException {
        BufferedReader reader = new BufferedReader(source);
        for (String line; (line = reader.readLine()) != null; ) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && CONFLICT_PACKAGE.equals(trimmed.split("\\s+", 2)[0])) {
                return true;
            }
        }
        return false;
    }
}
