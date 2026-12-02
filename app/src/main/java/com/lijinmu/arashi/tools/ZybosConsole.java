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
}
