package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.util.ArraySet;
import android.util.Log;

import io.github.libxposed.api.XposedModule;

import com.lijinmu.arashi.xposed.BehaviorCompatibility;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;

public final class InstallHooks {

    private static final String TAG = "[Arashi-Install]";

    private InstallHooks() {
    }

public static void hookSystemServer(XposedModule mod, ClassLoader cl) {
        
        hookInstallerAuthorization(mod, cl);
        hookPackageManagerShellCommand(mod, cl);
        hookShellSessionCreation(mod, cl);

hookZybosNoArg(mod, cl, "isDisallowInstallPackage", false);

hookZybosStringArg(mod, cl, "isSilentInstallDisallow", false);

hookInstallPackageHelper(mod, cl);

hookLegacyPackageManagerBlacklist(mod, cl);


        Log.i(TAG, "system_server hooks initialized");
    }

    /** Only mask the installer name for the vendor authorization branch.
     * The original source and all subsequent installation verification stay intact.
     */
    private static void hookInstallerAuthorization(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> session = Class.forName("com.android.server.pm.PackageInstallerSession", false, cl);
            Method install = Reflect.findMethodExact(session, "handleInstall");
            Method privileged = Reflect.findMethodExact(session, "isZybInstallerPrivileged");
            Method installer = Reflect.findMethodExact(session, "getInstallerPackageName");
            if (install == null || privileged == null || installer == null) {
                Log.i(TAG, "Installer authorization guard absent on this firmware");
                return;
            }
            // The two small vendor methods may have been inlined into handleInstall.
            mod.deoptimize(install);
            ThreadLocal<Object> active = new ThreadLocal<>();
            ThreadLocal<Object> maskNextInstaller = new ThreadLocal<>();
            mod.hook(installer).intercept(chain -> {
                if (chain.getThisObject() == maskNextInstaller.get()) {
                    maskNextInstaller.remove();
                    return null;
                }
                return chain.proceed();
            });
            mod.hook(privileged).intercept(chain -> {
                if (chain.getThisObject() == active.get()) {
                    maskNextInstaller.set(chain.getThisObject());
                    return true;
                }
                return chain.proceed();
            });
            mod.hook(install).intercept(chain -> {
                // Keep the broad feature's version restriction, while Shell enablement
                // independently covers authorization for sessions created by UID 2000.
                if (!ConfigManager.isEnabled(HookConfig.KEY_DISABLE_INSTALLER_AUTH)
                        && !isShellSession(chain.getThisObject())) return chain.proceed();
                Object previous = active.get();
                Object previousMask = maskNextInstaller.get();
                active.set(chain.getThisObject());
                try {
                    return chain.proceed();
                } finally {
                    if (previous == null) active.remove(); else active.set(previous);
                    if (previousMask == null) maskNextInstaller.remove(); else maskNextInstaller.set(previousMask);
                }
            });
            Log.i(TAG, "Installer authorization hooks registered");
        } catch (Throwable t) {
            Log.w(TAG, "Installer authorization hook unavailable: " + t);
        }
    }

    private static boolean isShellSession(Object session) {
        if (session == null || !ConfigManager.isEnabled(HookConfig.KEY_SHELL_INSTALL)) return false;
        try {
            // The installation worker's Binder UID is not the original installer UID.
            return Integer.valueOf(2000).equals(Reflect.callMethod(session, "getInstallerUid"));
        } catch (Throwable error) {
            Log.w(TAG, "Cannot identify Shell installation session", error);
            return false;
        }
    }

    /**
     * Use the PackageManager Shell command dispatcher as the single compatibility
     * point for AIbangOS 7.10 and 7.13. This works whether the vendor gate reads
     * sys.allow.install.package or has already compiled the value to a constant.
     * Only commands blocked by the vendor gate are dispatched directly.
     */
    private static void hookPackageManagerShellCommand(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> shellCommand = Class.forName(
                    "com.android.server.pm.PackageManagerShellCommand", false, cl);
            Method onCommand = Reflect.findMethodExact(shellCommand, "onCommand", String.class);
            if (onCommand == null) {
                Log.w(TAG, "PackageManagerShellCommand.onCommand not found");
                return;
            }
            Map<String, Method> handlers = new LinkedHashMap<>();
            String[][] commands = {
                    {"install", "runInstall"}, {"install-streaming", "runStreamingInstall"},
                    {"install-incremental", "runIncrementalInstall"},
                    {"install-commit", "runInstallCommit"}, {"install-create", "runInstallCreate"}
            };
            for (String[] command : commands) {
                Method method = Reflect.findMethodExact(shellCommand, command[1]);
                if (method != null && method.getReturnType() != int.class) method = null;
                handlers.put(command[0], method);
                if (method == null) Log.w(TAG, command[1] + " handler not found");
            }
            mod.hook(onCommand).intercept(chain -> {
                if (!ConfigManager.isEnabled(HookConfig.KEY_SHELL_INSTALL)) return chain.proceed();
                String command = (String) chain.getArg(0);
                if (!handlers.containsKey(command)) return chain.proceed();
                Method handler = handlers.get(command);
                if (handler == null) {
                    Log.i(TAG, command + " dispatched through session compatibility implementation");
                    return ShellInstallCompat.run(chain.getThisObject(), command);
                }
                try {
                    Log.i(TAG, command + " dispatched through " + handler.getName());
                    return handler.invoke(chain.getThisObject());
                } catch (Throwable error) {
                    Throwable cause = error instanceof InvocationTargetException
                            ? ((InvocationTargetException) error).getCause() : error;
                    // The handler can consume arguments or create a session before failing.
                    // Do not invoke it again through the original, restricted dispatcher.
                    return reportShellInstallFailure(chain.getThisObject(), command, cause);
                }
            });
            deoptimizeNamed(mod, shellCommand, "onCommand");
            try {
                deoptimizeNamed(mod, Class.forName("com.android.server.pm.PackageManagerService", false, cl),
                        "onShellCommand");
            } catch (Throwable error) { Log.w(TAG, "Shell dispatcher caller unavailable", error); }
            Log.i(TAG, "PackageManagerShellCommand install gate hook registered");
        } catch (Throwable error) { Log.w(TAG, "PackageManagerShellCommand hook failed", error); }
    }

    private static int reportShellInstallFailure(Object shell, String command, Throwable error) {
        Log.w(TAG, command + " direct dispatch failed", error);
        try {
            Object writer = Reflect.callMethod(shell, "getErrPrintWriter");
            if (writer instanceof PrintWriter) {
                ((PrintWriter) writer).println("Arashi: " + command + " failed: " + error);
                ((PrintWriter) writer).flush();
            }
        } catch (Throwable outputError) { Log.w(TAG, "Cannot write Shell error", outputError); }
        return 1;
    }

    /** Vendor firmware rejects Shell before an installation session is created. */
    private static void hookShellSessionCreation(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> service = Class.forName("com.android.server.pm.PackageInstallerService", false, cl);
            boolean registered = false;
            for (Method gate : service.getDeclaredMethods()) {
                if (!"enforceZybInstallerAllowed".equals(gate.getName())
                        || gate.getReturnType() != void.class) continue;
                Class<?>[] parameters = gate.getParameterTypes();
                // 9.1.2 prepends a Computer snapshot; UID remains the first int.
                final int uidIndex;
                if (parameters.length == 4) uidIndex = 0;
                else if (parameters.length == 5
                        && "com.android.server.pm.Computer".equals(parameters[0].getName())) uidIndex = 1;
                else continue;
                if (parameters[uidIndex] != int.class || parameters[uidIndex + 1] != int.class
                        || parameters[uidIndex + 2] != String.class
                        || parameters[uidIndex + 3] != String.class) continue;
                mod.hook(gate).intercept(chain -> {
                    if (ConfigManager.isEnabled(HookConfig.KEY_SHELL_INSTALL)
                            && Integer.valueOf(2000).equals(chain.getArg(uidIndex))) return null;
                    return chain.proceed();
                });
                registered = true;
            }
            if (!registered) {
                Log.i(TAG, "Shell session-creation guard absent on this firmware");
                return;
            }
            deoptimizeNamed(mod, service, "createSessionInternal");
        } catch (Throwable error) { Log.w(TAG, "Shell session-creation hook unavailable", error); }
    }

    private static void deoptimizeNamed(XposedModule mod, Class<?> owner, String name) {
        for (Method method : owner.getDeclaredMethods()) {
            if (name.equals(method.getName())) {
                try { mod.deoptimize(method); }
                catch (Throwable error) { Log.w(TAG, "Cannot deoptimize " + method, error); }
            }
        }
    }

    private static void hookZybosNoArg(XposedModule mod, ClassLoader cl,
            String method, boolean result) {
        try {
            Class<?> clz = Class.forName("com.android.server.ZybosSysApiService", false, cl);
            Method m = Reflect.findMethodExact(clz, method);
            if (m == null) {
                Log.w(TAG, method + " not found");
                return;
            }
            mod.hook(m).intercept(chain -> {
                if (ConfigManager.isEnabled(HookConfig.KEY_SHELL_INSTALL)) {
                    Log.i(TAG, method + " -> " + result);
                    return result;
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            Log.w(TAG, method + " hook failed: " + t);
        }
    }

    private static void hookZybosStringArg(XposedModule mod, ClassLoader cl,
            String method, boolean result) {
        try {
            Class<?> clz = Class.forName("com.android.server.ZybosSysApiService", false, cl);
            Method m = Reflect.findMethodExact(clz, method, String.class);
            if (m == null) {
                Log.w(TAG, method + " not found");
                return;
            }
            mod.hook(m).intercept(chain -> {
                if (ConfigManager.isEnabled(HookConfig.KEY_SHELL_INSTALL)) {
                    Log.i(TAG, method + " -> " + result);
                    return result;
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            Log.w(TAG, method + " hook failed: " + t);
        }
    }

    private static void hookInstallPackageHelper(XposedModule mod, ClassLoader cl) {
        hookBlacklistOwner(mod, cl, "com.android.server.pm.InstallPackageHelper");
    }

    private static void hookLegacyPackageManagerBlacklist(XposedModule mod, ClassLoader cl) {
        // Actual vendor class layout, not SDK level, determines the owner.
        hookBlacklistOwner(mod, cl, "com.android.server.pm.PackageManagerService");
    }

    private static void hookBlacklistOwner(XposedModule mod, ClassLoader cl, String owner) {
        try {
            Class<?> clazz = Class.forName(owner, false, cl);
            Field field = clazz.getDeclaredField("mZybBlacklistApp");
            if (!Modifier.isStatic(field.getModifiers())
                    || !ArraySet.class.isAssignableFrom(field.getType())) return;
            for (Constructor<?> ctor : Reflect.getDeclaredConstructors(clazz)) {
                mod.hook(ctor).intercept(chain -> {
                    Object result = chain.proceed();
                    if (ConfigManager.isEnabled(HookConfig.KEY_CLEAR_BLACKLIST))
                        clearBlacklistField(clazz, "mZybBlacklistApp");
                    return result;
                });
            }
            Log.i(TAG, owner + " blacklist hook registered");
        } catch (ClassNotFoundException | NoSuchFieldException absent) {
            Log.i(TAG, owner + " vendor installation blacklist absent");
        } catch (Throwable error) { Log.w(TAG, owner + " blacklist hook failed", error); }
    }

    public static void hookPackageInstaller(XposedModule mod, ClassLoader cl) {
        hookInstallerPolicy(mod, cl);
        if (BehaviorCompatibility.isPackageInstallerFreshInstallSupported()) {
            hookFreshInstallPolicy(mod, cl);
        }
        hookInstallerErrorText(mod);
        hookInstallerLayoutErrorText(mod);
        Log.i(TAG, "PackageInstaller hooks initialized");
    }

    private static void hookInstallerPolicy(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> activity = Class.forName(
                    "com.android.packageinstaller.PackageInstallerActivity", false, cl);
            Method resume = Reflect.findMethodExact(activity, "onResume");
            if (resume == null) return;

            Method setting = android.provider.Settings.Global.class.getDeclaredMethod(
                    "getInt", android.content.ContentResolver.class, String.class, int.class);
            ThreadLocal<String> operation = new ThreadLocal<>();
            mod.hook(resume).intercept(chain -> {
                String previous = operation.get();
                if (chain.getThisObject() instanceof Activity) {
                    Activity installer = (Activity) chain.getThisObject();
                    operation.set(installerOperation(installer, installerTarget(installer)));
                } else {
                    operation.remove();
                }
                try {
                    return chain.proceed();
                } finally {
                    if (previous == null) operation.remove();
                    else operation.set(previous);
                }
            });
            mod.hook(setting).intercept(chain -> {
                String key = operation.get();
                Object name = chain.getArg(1);
                // Installer 4.3 renamed this vendor policy setting.
                if (key != null && ("special_enable_adb_debug".equals(name)
                        || "zpad_prop_special_settings".equals(name))
                        && ConfigManager.isEnabled(key)) {
                    return 1;
                }
                return chain.proceed();
            });
        } catch (Throwable error) {
            Log.w(TAG, "Installer settings compatibility unavailable", error);
        }
    }

    private static String installerTarget(Activity activity) {
        Object parsed = Reflect.getObjectField(activity, "mPkgInfo");
        return parsed instanceof PackageInfo ? ((PackageInfo) parsed).packageName : null;
    }

    private static String installerOperation(Activity activity, String packageName) {
        if (packageName == null || packageName.isEmpty()) return null;
        try {
            // Use the parsed target and the same user as the installer activity.
            PackageManager pm = activity.getPackageManager();
            String[] currentNames = pm.canonicalToCurrentPackageNames(new String[] { packageName });
            if (currentNames != null && currentNames.length > 0 && currentNames[0] != null) {
                packageName = currentNames[0];
            }
            try {
                ApplicationInfo installed = pm.getApplicationInfo(
                        packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES);
                return (installed.flags & ApplicationInfo.FLAG_INSTALLED) != 0
                        ? HookConfig.KEY_PACKAGE_UPDATE : HookConfig.KEY_PACKAGE_INSTALL;
            } catch (PackageManager.NameNotFoundException absent) {
                return HookConfig.KEY_PACKAGE_INSTALL;
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot determine PackageInstaller operation", error);
            return null;
        }
    }

    private static final class FreshInstall {
        final Activity installer;
        final String target;
        boolean checkedForConflict;

        FreshInstall(Activity installer, String target) {
            this.installer = installer;
            this.target = target;
        }
    }

    private static void hookFreshInstallPolicy(XposedModule mod, ClassLoader cl) {
        try {
            Class<?> activity = Class.forName(
                    "com.android.packageinstaller.PackageInstallerActivity", false, cl);
            Method initiate = Reflect.findMethodExact(activity, "initiateInstall");
            Method conflict = Reflect.findMethodExact(activity, "isConflictedOverlayInstallApk",
                    String.class, String.class);
            Method hasApplication = Reflect.findMethodExact(activity, "hasInstallApplication",
                    String.class);
            if (initiate == null || conflict == null || hasApplication == null
                    || initiate.getReturnType() != void.class
                    || conflict.getReturnType() != boolean.class
                    || hasApplication.getReturnType() != boolean.class) return;

            // Keep the vendor's ordered calls visible even if this path had already been compiled.
            mod.deoptimize(initiate);
            ThreadLocal<FreshInstall> current = new ThreadLocal<>();
            mod.hook(hasApplication).intercept(chain -> {
                FreshInstall request = current.get();
                if (request != null && request.checkedForConflict
                        && request.installer == chain.getThisObject()
                        && request.target.equals(chain.getArg(0))) {
                    request.checkedForConflict = false;
                    return true;
                }
                return chain.proceed();
            });
            mod.hook(conflict).intercept(chain -> {
                Object result = chain.proceed();
                FreshInstall request = current.get();
                // The earlier package lookup inside this check must see the real installed state.
                if (request != null && request.installer == chain.getThisObject()
                        && request.target.equals(chain.getArg(1))) {
                    request.checkedForConflict = Boolean.FALSE.equals(result);
                }
                return result;
            });
            mod.hook(initiate).intercept(chain -> {
                FreshInstall previous = current.get();
                current.remove();
                try {
                    if (chain.getThisObject() instanceof Activity
                            && ConfigManager.isEnabled(HookConfig.KEY_PACKAGE_INSTALL)) {
                        Activity installer = (Activity) chain.getThisObject();
                        String target = installerTarget(installer);
                        if (HookConfig.KEY_PACKAGE_INSTALL.equals(installerOperation(installer, target))) {
                            current.set(new FreshInstall(installer, target));
                        }
                    }
                    return chain.proceed();
                } finally {
                    if (previous == null) current.remove();
                    else current.set(previous);
                }
            });
        } catch (Throwable error) {
            Log.w(TAG, "Fresh install policy compatibility unavailable", error);
        }
    }

    private static void hookInstallerErrorText(XposedModule mod) {
        try {
            Method getText = Resources.class.getDeclaredMethod("getText", int.class);
            mod.hook(getText).intercept(chain -> {
                if (!ConfigManager.isEnabled(HookConfig.KEY_PACKAGE_INSTALLER_ERROR_TEXT)) {
                    return chain.proceed();
                }
                String replacement = installerErrorText((Resources) chain.getThisObject(),
                        (Integer) chain.getArg(0));
                return replacement != null ? replacement : chain.proceed();
            });
        } catch (Throwable error) {
            Log.w(TAG, "Installer error text restoration unavailable", error);
        }
    }

    private static void hookInstallerLayoutErrorText(XposedModule mod) {
        try {
            Method getText = TypedArray.class.getDeclaredMethod("getText", int.class);
            mod.hook(getText).intercept(chain -> {
                Object original = chain.proceed();
                if (original == null
                        || !ConfigManager.isEnabled(HookConfig.KEY_PACKAGE_INSTALLER_ERROR_TEXT)) {
                    return original;
                }
                TypedArray values = (TypedArray) chain.getThisObject();
                int resourceId = values.getResourceId((Integer) chain.getArg(0), 0);
                String replacement = installerErrorText(values.getResources(), resourceId);
                return replacement != null ? replacement : original;
            });
        } catch (Throwable error) {
            Log.w(TAG, "Installer layout error text restoration unavailable", error);
        }
    }

    private static String installerErrorText(Resources resources, int id) {
        if (id == 0) return null;
        try {
            if (!"com.android.packageinstaller".equals(resources.getResourcePackageName(id))) return null;
            switch (resources.getResourceEntryName(id)) {
                case "Parse_error_dlg_text":
                    return "解析软件包时出现问题。";
                case "install_failed_invalid_apk":
                    return "应用未安装：软件包似乎无效。";
                default:
                    return null;
            }
        } catch (Resources.NotFoundException ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static void clearBlacklistField(Class<?> clazz, String fieldName) {
        try {
            ArraySet<String> bl =
                    (ArraySet<String>) Reflect.getStaticObjectField(clazz, fieldName);
            if (bl != null && !bl.isEmpty()) {
                bl.clear();
            }
        } catch (Throwable ignored) {
        }
    }

}
