package com.lijinmu.arashi.xposed;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import java.util.Collections;
import java.util.HashSet;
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
        settingsListener = (prefs, key) -> SYNC_WORKER.execute(() -> {
            XposedService current = service;
            if (current != null) HookSettingsSync.publish(app, current);
        });
        app.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(settingsListener);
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
                Snapshot snapshot = new Snapshot(systemActive, true, new HashSet<>(current.getScope()));
                HookSettingsSync.publish(context, current);
                return snapshot;
            } catch (RuntimeException ignored) {
            }
        }
        return new Snapshot(systemActive, false, Collections.emptySet());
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

    /** User-facing scope labels; never expose package names in availability prompts. */
    private static String scopeName(String pkg) {
        switch (pkg) {
            case "system":
                return "系统框架";
            case "com.android.systemui":
                return "系统界面";
            case "com.android.packageinstaller":
                return "软件包安装程序";
            case "com.android.settings":
                return "设置";
            case "com.zuoyebang.iot.pad.launcher14":
            case "com.android.launcher3":
                return "桌面";
            case "com.zuoyebang.iot.zptcpservice":
                return "ZPTCP 服务";
            case "com.android.captiveportallogin":
                return "网络登录";
            default:
                return pkg;
        }
    }

    private static String scopeNames(String[] packages) {
        StringBuilder names = new StringBuilder();
        for (String pkg : packages) {
            String name = scopeName(pkg);
            if (names.indexOf(name) >= 0) continue;
            if (names.length() > 0) names.append(" 或 ");
            names.append(name);
        }
        return names.toString();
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
        private final Set<String> selected;

        public Snapshot(boolean systemActive, boolean scopeKnown, Set<String> selected) {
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
            if (usesSystemServer(key) && !selected.contains("system")) missing.add("系统框架");
            if (HookConfig.KEY_KEEP_NAVIGATION.equals(key)) {
                if (!selected.contains("com.android.systemui")) missing.add(scopeName("com.android.systemui"));
                if (!hasLauncherScope(selected)) missing.add(scopeName(launcherScopes()[0]));
            } else {
                String[] packages = applicationScopes(key);
                boolean appSelected = packages.length == 0;
                for (String pkg : packages) if (selected.contains(pkg)) appSelected = true;
                if (!appSelected) missing.add(scopeNames(packages));
            }
            if (!missing.isEmpty()) return "请勾选作用域：" + String.join("、", missing);
            if (usesSystemServer(key) && !systemActive) return "系统框架作用域已勾选，请重启设备以激活 Hook";
            return "";
        }
    }
}

