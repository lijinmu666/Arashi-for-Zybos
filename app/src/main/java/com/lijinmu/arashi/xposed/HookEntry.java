package com.lijinmu.arashi.xposed;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam;

import com.lijinmu.arashi.xposed.hooks.CaptivePortalHooks;
import com.lijinmu.arashi.xposed.hooks.ControlHooks;
import com.lijinmu.arashi.xposed.hooks.DevOptionsHooks;
import com.lijinmu.arashi.xposed.hooks.AppDetailsHooks;
import com.lijinmu.arashi.xposed.hooks.AppInfoPageHooks;
import com.lijinmu.arashi.xposed.hooks.AppNotificationHooks;
import com.lijinmu.arashi.xposed.hooks.InstallHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherWallpaperHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherLongPressHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherDrawerHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherIconHooks;
import com.lijinmu.arashi.xposed.hooks.LauncherShortcutBadgeHooks;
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

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        try { com.lijinmu.arashi.logs.HookLogBridge.start(param.getProcessName()); }
        catch (Throwable ignored) {}
        log("=== libxposed102 BUILD " + BUILD_TAG + " ===");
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
        try {
            installSystemServerHooks(param);
        } catch (RuntimeException | Error error) {
            com.lijinmu.arashi.logs.HookLogBridge.error("system_server Hook 加载失败", error);
            throw error;
        }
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
        com.lijinmu.arashi.xposed.hooks.LegacyWallpaperHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.VendorFrameworkHooks.hookSystemServer(this, cl);
        ControlHooks.hookSystemServer(this, cl);
        com.lijinmu.arashi.xposed.hooks.BootAnimationHooks.hookSystemServer(this, cl);
        SystemUIHooks.hookSystemServer(this, cl);
        log("system_server hooks complete");
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        try {
            installPackageHooks(param);
            log("onPackageReady complete: " + param.getPackageName());
        } catch (RuntimeException | Error error) {
            com.lijinmu.arashi.logs.HookLogBridge.error("应用 Hook 加载失败：" + param.getPackageName(), error);
            throw error;
        }
    }

    private void installPackageHooks(PackageReadyParam param) {
        String pkg = param.getPackageName();
        log("onPackageReady: " + pkg);
        if (PKG_SELF.equals(pkg)) {
            hookSelfActivation(param.getClassLoader());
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
        } else if ("com.zuoyebang.iot.pad.launcher14".equals(pkg)
                || "com.android.launcher3".equals(pkg)) {
            ConfigManager.init(pkg);
            LauncherWallpaperHooks.hookLauncher(this, param.getClassLoader(), "com.android.launcher3".equals(pkg));
            LauncherIconHooks.hookLauncher(this, param.getClassLoader(), "com.android.launcher3".equals(pkg));
            LauncherShortcutBadgeHooks.hookLauncher(this, param.getClassLoader());
            LauncherFolderHooks.hookLauncher(this, param.getClassLoader(), "com.android.launcher3".equals(pkg));
            LauncherUninstallHooks.hookLauncher(this, param.getClassLoader());
            com.lijinmu.arashi.xposed.hooks.QuickstepOverviewHooks.hookLauncher(this, param.getClassLoader());
            RecentsTaskMenuHooks.hookLauncher(this, param.getClassLoader());
            com.lijinmu.arashi.xposed.hooks.LauncherShortcutRemovalHooks.hookLauncher(this, param.getClassLoader());
            LauncherLongPressHooks.hookLauncher(this, param.getClassLoader());
            LauncherDrawerHooks.hookLauncher(this, param.getClassLoader());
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
            com.lijinmu.arashi.logs.HookLogBridge.error("激活状态 Hook 安装失败", t);
            log("activation hook failed: " + t);
        }
    }

private void log(String msg) {
        com.lijinmu.arashi.logs.HookLogBridge.info(msg);
        android.util.Log.i(TAG, msg);
        try {
            log(android.util.Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
            
        }
    }
}

