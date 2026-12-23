package com.lijinmu.arashi.xposed;

import android.os.Build;

/** Launcher packages supported by the module on each Android generation. */
public final class LauncherTarget {
    public static final String LEGACY = "com.android.launcher3";
    public static final String ANDROID_14 = "com.zuoyebang.iot.pad.launcher14";

    private LauncherTarget() {}

    public static String forSdk(int sdk) {
        if (sdk == 31 || sdk == 32) return LEGACY;
        if (sdk == 34) return ANDROID_14;
        return null;
    }

    public static boolean accepts(String pkg) {
        if (!LEGACY.equals(pkg) && !ANDROID_14.equals(pkg)) return false;
        if (!ConfigManager.hasBothLauncherScopesAndPackages()) return true;
        String target = forSdk(Build.VERSION.SDK_INT);
        return target == null || target.equals(pkg);
    }
}
