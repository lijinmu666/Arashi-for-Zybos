package com.lijinmu.arashi.xposed;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;
import android.os.UserManager;
import com.lijinmu.arashi.security.SystemBrandCheck;
import io.github.libxposed.api.XposedModule;

import java.io.File;
import java.io.FileReader;

/** Checked once at scope loading, before any of the affected hooks are installed. */
final class HookConflictRuntime {
    private HookConflictRuntime() {}

    static boolean shouldBlock(XposedModule module, String pkg) {
        return shouldBlock(module, pkg, new File("/data/system/packages.list"));
    }

    static boolean shouldBlock(XposedModule module, String pkg, File bootPackageList) {
        if (!HookConflictPolicy.isRestrictedScope(pkg) || SystemBrandCheck.isOverrideEnabled()) return false;
        SharedPreferences remote = null;
        try {
            remote = module.getRemotePreferences(HookConfig.PREF_NAME);
            if (remote != null && remote.getBoolean(HookConflictPolicy.IGNORE_KEY, false)) return false;
        } catch (RuntimeException ignored) {
            remote = null;
        }

        Boolean present;
        if ("android".equals(pkg)) {
            // The system-server callback runs before PackageManagerService is ready.
            // Read its persisted package list instead of delaying boot-sensitive Hooks.
            present = readBootPackageList(bootPackageList);
        } else {
            Context context = currentContext();
            present = HookConflictPolicy.installed(context);
            // SystemUI and vendor launchers can have different package visibility.
            // When a negative answer might be filtered, ask Arashi's trusted provider,
            // which has QUERY_ALL_PACKAGES, before falling back to the synced snapshot.
            boolean uncertain = present == null
                    || (!Boolean.TRUE.equals(present) && !canSeeAllPackages(context));
            if (uncertain || remote == null) {
                Bundle live = queryArashi(context);
                if (live != null && live.getBoolean(HookConflictPolicy.IGNORE_KEY, false)) return false;
                if (live != null && live.containsKey(HookConflictPolicy.PRESENT_KEY)) {
                    // A positive live package-manager result is already proof of presence.
                    present = Boolean.TRUE.equals(present) || live.getBoolean(HookConflictPolicy.PRESENT_KEY);
                } else if (uncertain) {
                    present = null;
                }
            }
        }
        if (present != null) return present;
        try {
            return remote != null && remote.getBoolean(HookConflictPolicy.PRESENT_KEY, false);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static Boolean readBootPackageList(File file) {
        try (FileReader reader = new FileReader(file)) {
            return HookConflictPolicy.containsPackage(reader);
        } catch (Exception error) {
            return null;
        }
    }

    private static Context currentContext() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object app = activityThread.getDeclaredMethod("currentApplication").invoke(null);
            if (app instanceof Context) return (Context) app;
            Object thread = activityThread.getDeclaredMethod("currentActivityThread").invoke(null);
            if (thread != null) {
                Object context = activityThread.getDeclaredMethod("getSystemContext").invoke(thread);
                if (context instanceof Context) return (Context) context;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return null;
    }

    private static boolean canSeeAllPackages(Context context) {
        if (Process.myUid() == Process.SYSTEM_UID) return true;
        try {
            return context != null && context.checkPermission("android.permission.QUERY_ALL_PACKAGES",
                    Process.myPid(), Process.myUid()) == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static Bundle queryArashi(Context context) {
        try {
            if (context != null) {
                // The manager's provider is not direct-boot aware. Never wait for it
                // while the user is locked and a critical system app is starting.
                UserManager users = context.getSystemService(UserManager.class);
                if (users == null || !users.isUserUnlocked()) return null;
                return context.getContentResolver().call(SettingsProvider.URI,
                        SettingsProvider.METHOD_GET_CONFLICT, null, null);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }
}
