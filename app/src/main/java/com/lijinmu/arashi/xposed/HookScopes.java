package com.lijinmu.arashi.xposed;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.lijinmu.arashi.BuildConfig;
import com.lijinmu.arashi.uninstall.UninstallConfig;

import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public final class HookScopes {
    private static volatile XposedService service;
    private static boolean initialized;
    private static volatile boolean systemObserved;
    private static SharedPreferences.OnSharedPreferenceChangeListener settingsListener;
    private static final ExecutorService SYNC_WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "Arashi-RemoteSettings");
        worker.setDaemon(true);
        return worker;
    });

    private HookScopes() {
    }

    private static synchronized void initialize(Context context) {
        if (initialized) return;
        initialized = true;
        Context app = context.getApplicationContext();
        SharedPreferences uiPrefs = app.getSharedPreferences(HookConflictPolicy.UI_PREF_NAME, Context.MODE_PRIVATE);
        settingsListener = (prefs, key) -> {
            if (prefs == uiPrefs && key != null && !HookConflictPolicy.IGNORE_KEY.equals(key)) return;
            SYNC_WORKER.execute(() -> {
                XposedService current = service;
                if (current != null) HookSettingsSync.publish(app, current);
            });
        };
        app.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(settingsListener);
        uiPrefs.registerOnSharedPreferenceChangeListener(settingsListener);
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override public void onServiceBind(XposedService bound) {
                service = bound;
                SYNC_WORKER.execute(() -> HookSettingsSync.publish(app, bound));
            }

            @Override public void onServiceDied(XposedService dead) {
                if (service == dead) service = null;
            }
        });
    }

    public static void refreshConflictSettings(Context context) {
        initialize(context);
        Context app = context.getApplicationContext();
        SYNC_WORKER.execute(() -> {
            XposedService current = service;
            if (current != null) HookSettingsSync.publish(app, current);
        });
    }

    public static boolean isSystemServerActive(Context context) {
        try {
            int boot = Settings.Global.getInt(context.getContentResolver(), "boot_count", -1);
            int reported = context.getSharedPreferences(SettingsProvider.STATUS_PREF_NAME,
                    Context.MODE_PRIVATE).getInt(SettingsProvider.KEY_SYSTEM_SERVER_BOOT, -1);
            if (boot >= 0 && boot == reported) return true;
        } catch (RuntimeException ignored) {
        }
        return systemObserved;
    }

    public static Snapshot read(Context context) {
        initialize(context);
        boolean systemActive = isSystemServerActive(context);
        XposedService current = service;
        if (current != null) {
            try {
                if (current.getApiVersion() >= XposedService.API_102) {
                    for (HookedTarget target : current.getRunningTargets()) {
                        if (("system_server".equals(target.getProcessName())
                                || "system".equals(target.getProcessName()))
                                && target.getUid() == android.os.Process.SYSTEM_UID) {
                            systemActive = true;
                            systemObserved = true;
                            int boot = Settings.Global.getInt(context.getContentResolver(),
                                    "boot_count", -1);
                            if (boot >= 0) {
                                SharedPreferences runtime = context.getSharedPreferences(
                                        SettingsProvider.STATUS_PREF_NAME, Context.MODE_PRIVATE);
                                if (runtime.getInt(SettingsProvider.KEY_SYSTEM_SERVER_BOOT, -1) != boot) {
                                    runtime.edit().putInt(SettingsProvider.KEY_SYSTEM_SERVER_BOOT, boot).apply();
                                }
                            }
                            UninstallConfig.syncActivation(context, true);
                            break;
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
            try {
                Snapshot snapshot = new Snapshot(context, systemActive, true,
                        new HashSet<>(current.getScope()));
                HookSettingsSync.publish(context, current);
                return snapshot;
            } catch (RuntimeException ignored) {
            }
        }
        return new Snapshot(context, systemActive, false, Collections.emptySet());
    }


    /**
     * Use live framework state for the homepage. The boot marker used by other pages
     * cannot distinguish a previous module generation after an APK update.
     */
    public static ModuleRuntimeStatus readModuleStatus(Context context) {
        initialize(context);
        XposedService current = service;
        if (current == null) return ModuleRuntimeStatus.INACTIVE;
        try {
            if (current.getApiVersion() < XposedService.API_102) {
                return ModuleRuntimeStatus.PENDING;
            }
            Set<String> selected = new HashSet<>(current.getScope());
            boolean needsSystem = selected.contains("system") || selected.contains("android");
            boolean needsSystemUi = selected.contains("com.android.systemui");
            if (selected.isEmpty()) return ModuleRuntimeStatus.PENDING;
            ModuleRuntimeStatus.Assessment assessment = new ModuleRuntimeStatus.Assessment(
                    needsSystem, needsSystemUi);
            for (HookedTarget target : current.getRunningTargets()) {
                String process = target.getProcessName();
                // Self injection only enables the manager UI; it is not a feature scope.
                if (BuildConfig.APPLICATION_ID.equals(process)
                        || process.startsWith(BuildConfig.APPLICATION_ID + ":")) continue;
                boolean system = ("system_server".equals(process) || "system".equals(process))
                        && target.getUid() == android.os.Process.SYSTEM_UID;
                boolean systemUi = "com.android.systemui".equals(process);
                // Framework state can also detect replacement APKs with unchanged versionCode.
                long loadedVersion = target.getLoadedVersionCode();
                boolean upToDate = target.getState() == HookedTarget.State.UP_TO_DATE
                        && (loadedVersion <= 0 || loadedVersion == BuildConfig.VERSION_CODE);
                assessment.observe(system, systemUi, upToDate);
            }
            // Ordinary apps that are not running will inject on their next launch.
            // The persistent framework and SystemUI must already be injected if selected.
            return assessment.finish(service == current);
        } catch (RuntimeException ignored) {
            // A connected service with unavailable runtime data is not proof of successful injection.
            return service == current ? ModuleRuntimeStatus.PENDING : ModuleRuntimeStatus.INACTIVE;
        }
    }

    private static boolean usesSystemServer(String key) {
        return !HookConfig.KEY_LAUNCHER_SHORTCUT_REMOVAL.equals(key)
                && !HookConfig.KEY_LAUNCHER_LONG_PRESS.equals(key)
                && !HookConfig.KEY_LAUNCHER_ICON_MENU.equals(key)
                && !HookConfig.KEY_LAUNCHER_DRAWER.equals(key)
                && !HookConfig.KEY_LAUNCHER_ICON_SIZE.equals(key)
                && !HookConfig.KEY_LAUNCHER_NOTIFICATION_COUNT.equals(key)
                && !HookConfig.KEY_AOSP_APP_DETAILS.equals(key)
                && !HookConfig.KEY_UNLIMITED_NOTIFICATION_ICONS.equals(key)
                && !HookConfig.KEY_SYSTEMUI_MONET.equals(key)
                && !HookConfig.KEY_AOSP_STATUS_ICONS.equals(key)
                && !HookConfig.KEY_RESTORE_OVERVIEW.equals(key)
                && !HookConfig.KEY_RECENTS_TASK_MENU.equals(key)
                && !HookConfig.KEY_NOTIFICATION_LONG_PRESS.equals(key)
                && !HookConfig.KEY_NOTIFICATION_REPLY.equals(key)
                && !HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL.equals(key)
                && !HookConfig.KEY_RECORD_INTERNAL_AUDIO.equals(key)
                && !HookConfig.KEY_STATUS_BAR_DATE.equals(key)
                && !HookConfig.KEY_RESTORE_SYSTEM_ICON_MASK.equals(key)
                && !HookConfig.KEY_IOS_ICONS.equals(key)
                && !HookConfig.KEY_HIDE_SHORTCUT_BADGE.equals(key)
                && !usesPackageInstaller(key)
                && !HookConfig.KEY_CAPTIVE_PORTAL.equals(key)
                && !HookConfig.KEY_DEV_OPTIONS.equals(key)
                && !HookConfig.KEY_DEV_OPTIONS_MENU.equals(key);
    }

    private static boolean usesPackageInstaller(String key) {
        return HookConfig.KEY_EXTERNAL_INSTALL.equals(key)
                || HookConfig.KEY_PACKAGE_INSTALL.equals(key)
                || HookConfig.KEY_PACKAGE_UPDATE.equals(key)
                || HookConfig.KEY_PACKAGE_INSTALLER_ERROR_TEXT.equals(key);
    }

    private static String[] launcherScopes() {
        return new String[] { LauncherTarget.ANDROID_14, LauncherTarget.LEGACY };
    }

    private static boolean hasLauncherScope(Set<String> selected) {
        for (String pkg : launcherScopes()) if (selected.contains(pkg)) return true;
        return false;
    }

    private static String launcherLabel(Context context) {
        for (String pkg : launcherScopes()) {
            if (packageLabel(context, pkg) != null) return scopeName(context, pkg);
        }
        return scopeName(context, launcherScopes()[0]);
    }

    private static boolean isLauncherPackage(String pkg) {
        return LauncherTarget.ANDROID_14.equals(pkg) || LauncherTarget.LEGACY.equals(pkg);
    }

    /** Reads the application label from the system instead of keeping a hard-coded name table. */
    private static String packageLabel(Context context, String pkg) {
        if (context == null || pkg == null || "system".equals(pkg) || "android".equals(pkg)) return null;
        try {
            PackageManager manager = context.getPackageManager();
            ApplicationInfo info = manager.getApplicationInfo(pkg, 0);
            CharSequence label = manager.getApplicationLabel(info);
            if (label != null) {
                String name = label.toString().trim();
                if (!name.isEmpty() && !name.equals(pkg)) return name;
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        return null;
    }

    /** Fallback for a launcher package that is not installed on this device. */
    private static String homeLabel(Context context) {
        if (context == null) return null;
        try {
            PackageManager manager = context.getPackageManager();
            ResolveInfo home = manager.resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                    PackageManager.MATCH_DEFAULT_ONLY);
            if (home != null && home.activityInfo != null) {
                return packageLabel(context, home.activityInfo.packageName);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** User-facing scope label; never expose package names in availability prompts. */
    private static String scopeName(Context context, String pkg) {
        if ("system".equals(pkg) || "android".equals(pkg)) return "系统框架";
        String label = packageLabel(context, pkg);
        if (label != null) return label;
        if (isLauncherPackage(pkg)) {
            String home = homeLabel(context);
            if (home != null) return home;
        }
        return pkg;
    }

    /** Public label lookup for UI pages that list the same scope packages. */
    public static String scopeLabel(Context context, String[] packages) {
        return scopeNames(context, packages);
    }

    private static String scopeNames(Context context, String[] packages) {
        Set<String> names = new LinkedHashSet<>();
        for (String pkg : packages) {
            if (pkg == null) continue;
            String name = scopeName(context, pkg);
            if (name != null && !name.isEmpty()) names.add(name);
        }
        return String.join(" 或 ", names);
    }

    private static String[] applicationScopes(String key) {
        if (HookConfig.KEY_RESTORE_OVERVIEW.equals(key) || HookConfig.KEY_LAUNCHER_LONG_PRESS.equals(key) || HookConfig.KEY_LAUNCHER_DRAWER.equals(key)) {
            return launcherScopes();
        }
        if (HookConfig.KEY_KEEP_NAVIGATION.equals(key)) {
            String[] launchers = launcherScopes();
            String[] scopes = new String[launchers.length + 1];
            scopes[0] = "com.android.systemui";
            System.arraycopy(launchers, 0, scopes, 1, launchers.length);
            return scopes;
        }
        if (HookConfig.KEY_LEGACY_POWER_MENU.equals(key)) {
            return new String[] { "com.android.systemui" };
        }
        if (HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL.equals(key)) {
            return new String[] { "com.zuoyebang.iot.zptcpservice" };
        }
        if (usesPackageInstaller(key)) {
            return new String[] { "com.android.packageinstaller" };
        }
        if (HookConfig.KEY_CAPTIVE_PORTAL.equals(key)) {
            return new String[] { "com.android.captiveportallogin" };
        }
        if (HookConfig.KEY_DEV_OPTIONS.equals(key) || HookConfig.KEY_DEV_OPTIONS_MENU.equals(key)
                || HookConfig.KEY_AOSP_APP_DETAILS.equals(key)) {
            return new String[] { "com.android.settings" };
        }
        if (HookConfig.KEY_RESTORE_OVERVIEW.equals(key)
                || HookConfig.KEY_RECENTS_TASK_MENU.equals(key)
                || HookConfig.KEY_LAUNCHER_SHORTCUT_REMOVAL.equals(key)
                || HookConfig.KEY_LAUNCHER_ICON_MENU.equals(key)
                || HookConfig.KEY_LAUNCHER_ICON_SIZE.equals(key)
                || HookConfig.KEY_LAUNCHER_NOTIFICATION_COUNT.equals(key)
                || HookConfig.KEY_ALLOW_WALLPAPER.equals(key)
                || HookConfig.KEY_RESTORE_SYSTEM_ICON_MASK.equals(key)
                || HookConfig.KEY_IOS_ICONS.equals(key)
                || HookConfig.KEY_HIDE_SHORTCUT_BADGE.equals(key)) {
            return launcherScopes();
        }
        if (HookConfig.KEY_NOTIFICATION_LONG_PRESS.equals(key)
                || HookConfig.KEY_NOTIFICATION_REPLY.equals(key)
                || HookConfig.KEY_UNLIMITED_NOTIFICATION_ICONS.equals(key)
                || HookConfig.KEY_SYSTEMUI_MONET.equals(key)
                || HookConfig.KEY_BLOCK_DEFAULT_BROWSER.equals(key)
                || HookConfig.KEY_AOSP_STATUS_ICONS.equals(key)
                || HookConfig.KEY_STATUS_BAR_DATE.equals(key)
                || HookConfig.KEY_RECORD_INTERNAL_AUDIO.equals(key)) {
            return new String[] { "com.android.systemui" };
        }
        return new String[0];
    }

    public static final class Snapshot {
        public final boolean systemActive;
        public final boolean scopeKnown;
        private final Context context;
        private final Set<String> selected;

        public Snapshot(Context context, boolean systemActive, boolean scopeKnown, Set<String> selected) {
            Context app = context == null ? null : context.getApplicationContext();
            this.context = app != null ? app : context;
            this.systemActive = systemActive;
            this.scopeKnown = scopeKnown;
            this.selected = Collections.unmodifiableSet(new HashSet<>(selected));
        }

        public boolean hasSelectedScope(String key) {
            if (!scopeKnown) return false;
            if (usesSystemServer(key) && !selected.contains("system")) return false;
            if (HookConfig.KEY_KEEP_NAVIGATION.equals(key)) {
                return selected.contains("com.android.systemui")
                        && hasLauncherScope(selected);
            }
            String[] packages = applicationScopes(key);
            if (packages.length == 0) return usesSystemServer(key);
            // Launcher package names are alternatives; other multi-process hooks also require system.
            for (String pkg : packages) {
                if (selected.contains(pkg)) return true;
            }
            return false;
        }

        public boolean isAvailable(String key) {
            if ((HookConfig.KEY_RESTORE_OVERVIEW.equals(key) || HookConfig.KEY_LAUNCHER_LONG_PRESS.equals(key) || HookConfig.KEY_LAUNCHER_DRAWER.equals(key))
                    && android.os.Build.VERSION.SDK_INT < 31) return false;
            if (HookConfig.KEY_IOS_SYSTEM_ICON_MASK.equals(key) && android.os.Build.VERSION.SDK_INT < 34) return false;
            if (HookConfig.KEY_RECORD_INTERNAL_AUDIO.equals(key) && !BehaviorCompatibility.isScreenRecordingSupported()) return false;
            if (HookConfig.KEY_DISABLE_FORCED_FREEZE.equals(key) && !BehaviorCompatibility.isForcedFreezeSupported()) return false;
            if (HookConfig.KEY_DISABLE_PADMS_WATCHDOG.equals(key) && !BehaviorCompatibility.isPadMsWatchdogSupported()) return false;
            if (HookConfig.KEY_DISABLE_INSTALLER_AUTH.equals(key) && !BehaviorCompatibility.isInstallerAuthSupported()) return false;
            if (BehaviorCompatibility.requiresVersion(key) && !BehaviorCompatibility.isSupported()) return false;
            return hasSelectedScope(key) && (!usesSystemServer(key) || systemActive);
        }

        public Set<String> getSelectedPackages() {
            return selected;
        }

        public String unavailableReason(String key) {
            if ((HookConfig.KEY_RESTORE_OVERVIEW.equals(key) || HookConfig.KEY_LAUNCHER_LONG_PRESS.equals(key) || HookConfig.KEY_LAUNCHER_DRAWER.equals(key))
                    && android.os.Build.VERSION.SDK_INT < 31) {
                return "支持 Android 12 及以上版本的桌面";
            }
            if (HookConfig.KEY_IOS_SYSTEM_ICON_MASK.equals(key) && android.os.Build.VERSION.SDK_INT < 34) return "系统图标遮罩需要 Android 14 或更新版本";
            if (HookConfig.KEY_RECORD_INTERNAL_AUDIO.equals(key) && !BehaviorCompatibility.isScreenRecordingSupported()) return BehaviorCompatibility.SCREEN_RECORDING_REQUIREMENT;
            if (HookConfig.KEY_DISABLE_FORCED_FREEZE.equals(key) && !BehaviorCompatibility.isForcedFreezeSupported()) return BehaviorCompatibility.INSTALLER_AUTH_REQUIREMENT;
            if (HookConfig.KEY_DISABLE_PADMS_WATCHDOG.equals(key) && !BehaviorCompatibility.isPadMsWatchdogSupported()) return BehaviorCompatibility.INSTALLER_AUTH_REQUIREMENT;
            if (HookConfig.KEY_DISABLE_INSTALLER_AUTH.equals(key) && !BehaviorCompatibility.isInstallerAuthSupported()) return BehaviorCompatibility.INSTALLER_AUTH_REQUIREMENT;
            if (BehaviorCompatibility.requiresVersion(key) && !BehaviorCompatibility.isSupported()) {
                return BehaviorCompatibility.REQUIREMENT;
            }
            if (!scopeKnown) {
                return "无法读取 LSPosed 作用域，请确认模块已启用并返回此页面";
            }
            java.util.List<String> missing = new java.util.ArrayList<>();
            if (usesSystemServer(key) && !selected.contains("system")) {
                missing.add(scopeName(context, "system"));
            }
            if (HookConfig.KEY_KEEP_NAVIGATION.equals(key)) {
                if (!selected.contains("com.android.systemui")) {
                    missing.add(scopeName(context, "com.android.systemui"));
                }
                if (!hasLauncherScope(selected)) missing.add(launcherLabel(context));
            } else {
                String[] packages = applicationScopes(key);
                boolean appSelected = packages.length == 0;
                for (String pkg : packages) if (selected.contains(pkg)) appSelected = true;
                if (!appSelected) missing.add(scopeNames(context, packages));
            }
            if (!missing.isEmpty()) return "请勾选作用域：" + String.join("、", missing);
            if (usesSystemServer(key) && !systemActive) {
                return scopeName(context, "system") + "作用域已勾选，请重启设备以激活 Hook";
            }
            return "";
        }
    }
}

