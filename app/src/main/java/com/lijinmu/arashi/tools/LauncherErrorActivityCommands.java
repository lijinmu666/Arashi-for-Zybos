package com.lijinmu.arashi.tools;

/** Component-only commands: never hide or uninstall the launcher package. */
public final class LauncherErrorActivityCommands {
    private LauncherErrorActivityCommands() {}

    public static String command(boolean enabled) {
        String verb = enabled ? "enable" : "disable";
        String state = enabled ? "enabled" : "disabled";
        return "if [ \"$(id -u)\" != 0 ]; then echo '需要 Root 权限'; exit 1; fi\n"
                + "success=0\n"
                + "for target in "
                + "'com.zuoyebang.iot.pad.launcher14/com.zuoyebang.iot.pad.launcher.ErrorActivity' "
                + "'com.android.launcher3/com.zuoyebang.iot.pad.launcher.ErrorActivity'; do\n"
                + "if result=$(pm " + verb + " --user current \"$target\" 2>&1)"
                + " && printf '%s\\n' \"$result\" | grep -q 'new state: " + state + "$'; then\n"
                + "success=1; printf '%s\\n' \"$result\"\nfi\ndone\n"
                + "if [ \"$success\" -eq 0 ]; then echo '未找到可操作的桌面 ErrorActivity，或操作失败'; exit 1; fi";
    }
}
