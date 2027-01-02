package com.lijinmu.arashi.xposed;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam;

import com.lijinmu.arashi.security.SystemBrandCheck;
import com.lijinmu.arashi.xposed.hooks.CaptivePortalHooks;
import com.lijinmu.arashi.xposed.hooks.ControlHooks;
import com.lijinmu.arashi.xposed.hooks.DevOptionsHooks;
import com.lijinmu.arashi.xposed.hooks.AppDetailsHooks;
import com.lijinmu.arashi.xposed.hooks.AppInfoPageHooks;
import com.lijinmu.arashi.xposed.hooks.AppNotificationHooks;
import com.lijinmu.arashi.xposed.hooks.InstallHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherWallpaperHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherIconMenuHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherLongPressHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherDrawerHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherSystemMaskHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherFolderHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherUninstallHooks;
import com.lijinmu.arashi.xposed.hooks.RecentsTaskMenuHooks;
import com.lijinmu.arashi.xposed.hooks.RestrictionHooks;
import com.lijinmu.arashi.xposed.hooks.SystemUIHooks;
import com.lijinmu.arashi.xposed.hooks.UninstallHooks;
import com.lijinmu.arashi.xposed.hooks.TcpLoginHooks;
import com.lijinmu.arashi.xposed.hooks.NavigationAccessHooks;

import java.lang.reflect.Method;

public final class HookEntry extends XposedModule {

    private static final String TAG = "[Arashi]";
    private static final String BUILD_TAG = "v2-libxposed102";
    private static final String PKG_SELF = "com.lijinmu.arashi";
    private static final String PKG_INSTALLER = "com.android.packageinstaller";
    private static final String PKG_CAPTIVE = "com.android.captiveportallogin";
    private static final String PKG_SETTINGS = "com.android.settings";
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private volatile boolean supportedDevice;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        log("=== libxposed102 BUILD " + BUILD_TAG + " ===");
        supportedDevice = SystemBrandCheck.isSupported();
        if (!supportedDevice) {
            log("Unsupported system brand; all hooks disabled");
            return;
        }
        ConfigManager.attach(this, param.isSystemServer());
        try {
            log("module loaded, process=" + param.getProcessName()
                    + " systemServer=" + param.isSystemServer());
        } catch (Throwable t) {
            log("onModuleLoaded param error: " + t);
        }
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        if (!supportedDevice) return;
        if (HookConflictRuntime.shouldBlock(this, "android")) {
            log("Skipping system_server hooks: conflicting Arashi package installed");
            return;
        }
        installSystemServerHooks(param);
    }

    private void installSystemServerHooks(SystemServerStartingParam param) {
        log("onSystemServerStarting");
        ClassLoader cl = param.getClassLoader();
        ConfigManager.init("android");
        com.lijinmu.arashi.xposed.hooks.GlobalIconMaskHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.BehaviorHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.FreeformHooks.hookSystemServer(this, cl);
        InstallHooks.hookSystemServer(this, cl);
        UninstallHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.LockscreenLiveWallpaperHooks.hookSystemServer(this, cl);
        RestrictionHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.LiveWallpaperPickerHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.LegacyWallpaperHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.VendorFrameworkHooks.hookSystemServer(this, cl);
        ControlHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.BootAnimationHooks.hookSystemServer(this, cl);
        SystemUIHooks.hookSystemServer(this, cl);
        log("system_server hooks complete");
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!supportedDevice) return;
        if (HookConflictRuntime.shouldBlock(this, param.getPackageName())) {
            log("Skipping hooks for " + param.getPackageName() + ": conflicting Arashi package installed");
            return;
        }
        installPackageHooks(param);
        log("onPackageReady complete: " + param.getPackageName());
    }

    private void installPackageHooks(PackageReadyParam param) {
        String pkg = param.getPackageName();
        log("onPackageReady: " + pkg);
        if (PKG_SELF.equals(pkg)) {
            hookSelfActivation(param.getClassLoader());
            com.lijinmu.arashi.xposed.hooks.LiveWallpaperPickerHooks.hookSelf(this, param.getClassLoader());
        } else if (PKG_INSTALLER.equals(pkg)) {
            ConfigManager.init(pkg);
            InstallHooks.hookPackageInstaller(this, param.getClassLoader());
        } else if (PKG_CAPTIVE.equals(pkg)) {
            ConfigManager.init(pkg);
            CaptivePortalHooks.hookCaptivePortal(this, param.getClassLoader());
        } else if (PKG_SETTINGS.equals(pkg)) {
            ConfigManager.init(pkg);
            DevOptionsHooks.hookSettings(this, param.getClassLoader());
            AppInfoPageHooks.hookSettings(this, param.getClassLoader());
            AppDetailsHooks.hookSettings(this, param.getClassLoader());
            AppNotificationHooks.hookSettings(this, param.getClassLoader());
        } else if (LauncherTarget.accepts(pkg)) {
            ConfigManager.init(pkg);
            LauncherWallpaperHooks.hookLauncher(this, param.getClassLoader(), param.getApplicationInfo());
            LauncherSystemMaskHooks.hookLauncher(this, param.getClassLoader(), param.getApplicationInfo());
            LauncherFolderHooks.hookLauncher(this, param.getClassLoader(), param.getApplicationInfo());
            LauncherUninstallHooks.hookLauncher(this, param.getClassLoader());
            com.lijinmu.arashi.xposed.hooks.QuickstepOverviewHooks.hookLauncher(this, param.getClassLoader());
            RecentsTaskMenuHooks.hookLauncher(this, param.getClassLoader());
            com.lijinmu.arashi.xposed.hooks.LauncherShortcutRemovalHooks.hookLauncher(this, param.getClassLoader());
            LauncherLongPressHooks.hookLauncher(this, param.getClassLoader());
            LauncherIconMenuHooks.hookLauncher(this, param.getClassLoader(), param.getApplicationInfo());
            LauncherDrawerHooks.hookLauncher(this, param.getClassLoader());
            com.lijinmu.arashi.xposed.hooks.LauncherIconSizeHooks.hookLauncher(this, param.getClassLoader());
            com.lijinmu.arashi.xposed.hooks.LauncherNotificationCountHooks.hookLauncher(
                    this, param.getClassLoader(), param.getApplicationInfo());
            NavigationAccessHooks.hookLauncher(this, param.getClassLoader(), "com.android.launcher3".equals(pkg));
        } else if ("com.zuoyebang.iot.zptcpservice".equals(pkg)) {
            ConfigManager.init(pkg);
            TcpLoginHooks.hookTcpService(this, param.getClassLoader());
        } else if (PKG_SYSTEMUI.equals(pkg)) {
            ConfigManager.init(pkg);
            SystemUIHooks.hookSystemUI(this, param.getClassLoader());
        }
    }

private void hookSelfActivation(ClassLoader cl) {
        try {
            Method m = cl.loadClass("com.lijinmu.arashi.Main")
                    .getDeclaredMethod("isModuleActive");
            m.setAccessible(true);
            hook(m).intercept(chain -> true);
            log("module activation hook installed");
        } catch (Throwable t) {
            log("activation hook failed: " + t);
        }
    }

private void log(String msg) {
        android.util.Log.i(TAG, msg);
        try {
            log(android.util.Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
            
        }
    }
}

