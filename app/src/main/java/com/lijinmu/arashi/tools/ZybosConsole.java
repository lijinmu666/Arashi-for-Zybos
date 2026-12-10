package com.lijinmu.arashi.tools;

/** Executes vendor Binder transactions in a separate UID 0 process. */
public final class ZybosConsole {
    private ZybosConsole() {}

    public static String call(int transaction, String arguments) {
        String command = "if [ \"$(id -u)\" != 0 ]; then echo '需要 Root 权限'; exit 1; fi\n"
                + "os_version=$(getprop ro.build.version.os)\n"
                + "case \"$os_version\" in 9.1.2|V9.1.2) ;; "
                + "*) echo \"当前系统 $os_version 的接口编号尚未核对，仅支持 9.1.2\"; exit 1;; esac\n"
                + "/system/bin/service call zybos_manager " + transaction + " " + arguments;
        RootShell.Result result = RootShell.run(command);
        if (!result.ok || !result.output.contains("Parcel(")
                || result.output.contains("Exception") || result.output.contains("Permission denied")) {
            throw new IllegalStateException(result.output.trim());
        }
        String parcel = result.output.substring(result.output.indexOf("Parcel(") + 7);
        if (!parcel.trim().startsWith("00000000")) {
            throw new IllegalStateException(result.output.trim());
        }
        return result.output.trim();
    }

    public static String packageArgument(String packageName) {
        if (!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) {
            throw new IllegalArgumentException("无效包名");
        }
        return "s16 '" + packageName + "'";
    }

    public static String classArgument(String packageName, String className) {
        packageArgument(packageName);
        String expanded = className.startsWith(".") ? packageName + className : className;
        if (!expanded.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+")) {
            throw new IllegalArgumentException("请输入完整 Activity 类名，或以 . 开头的相对类名");
        }
        return stringArgument(expanded);
    }

    public static String installArguments(String path, String packageName) {
        if (!path.startsWith("/") || path.endsWith("/") || path.indexOf('\0') >= 0
                || path.indexOf('\n') >= 0 || path.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("请输入 APK 文件的绝对路径");
        }
        String target = packageName.isEmpty() ? stringArgument("") : packageArgument(packageName);
        // 9.1.2: silentInstallApk(path, changePath=false, installPackageName).
        return stringArgument(path) + " i32 0 " + target;
    }

    public static String uninstallArguments(String packageName) {
        // keepData=false: remove app data as well (vendor adds DELETE_ALL_USERS).
        return packageArgument(packageName) + " i32 0";
    }

    private static String stringArgument(String value) {
        return "s16 '" + value.replace("'", "'\"'\"'") + "'";
    }
}
