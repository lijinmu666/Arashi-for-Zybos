package com.lijinmu.arashi.tools;

import android.content.Context;

/** Saved preference is independent of temporary Root availability. */
public enum DeviceFreezeMode {
    USER("用户禁用", "重启后可能会恢复", "disable-user", "new state: disabled-user"),
    SYSTEM("禁用", "系统全局禁用", "disable", "new state: disabled"),
    HIDDEN("隐藏", "隐藏整个应用，禁用并从应用列表中隐藏", "hide", "hidden state: true"),
    UNINSTALLED("用户卸载", "只为当前用户卸载，保留安装包并移除当前用户应用列表注册", "uninstall", "Success");

    public final String title, summary, command, resultState;
    DeviceFreezeMode(String title, String summary, String command, String resultState) {
        this.title = title;
        this.summary = summary;
        this.command = command;
        this.resultState = resultState;
    }

    public boolean available(boolean rootAvailable) {
        return this == USER || this == UNINSTALLED || rootAvailable;
    }

    public void save(Context context) {
        context.getSharedPreferences("work_mode", Context.MODE_PRIVATE)
                .edit().putString("device_freeze_mode", name()).apply();
    }

    public static DeviceFreezeMode get(Context context) {
        String value = context.getSharedPreferences("work_mode", Context.MODE_PRIVATE)
                .getString("device_freeze_mode", SYSTEM.name());
        for (DeviceFreezeMode mode : values()) if (mode.name().equals(value)) return mode;
        return SYSTEM;
    }

    public static DeviceFreezeMode effective(Context context, boolean rootAvailable) {
        DeviceFreezeMode saved = get(context);
        return saved.available(rootAvailable) ? saved : USER;
    }

    /** Targets come from the fixed installed component list, never arbitrary shell text. */
    public String attempt(String target, boolean freeze) {
        if (!target.matches("[A-Za-z0-9_.$/]+")) throw new IllegalArgumentException("Invalid target");
        String pkg = target.split("/", 2)[0];
        String action;
        String expected;
        if (freeze && this == UNINSTALLED) {
            action = "pm uninstall --user 0 '" + pkg + "'";
            expected = resultState;
        } else if (freeze) {
            action = "pm " + command + " --user current '" + (this == HIDDEN ? pkg : target) + "'";
            expected = resultState;
        } else {
            action = thaw(pkg, target);
            expected = "new state: default";
        }
        return "if result=$( " + action + " 2>&1) && printf '%s\\n' \"$result\" | grep -q '"
                + expected + "$'; then item_ok=1; else printf '%s\\n' \"$result\"; fi";
    }

    private static String thaw(String pkg, String target) {
        String packageArg = " --user current '" + pkg + "'";
        String listed = " | grep -Fxq 'package:" + pkg + "'";
        String list = "pm list packages" + packageArg;
        // Hidden packages may be missing from the normal list even though still installed.
        // Restore visibility before checking for a separate disabled state.
        String action = "packages=$(" + list + ") || exit 1; "
                + "if ! printf '%s\\n' \"$packages\"" + listed + "; then "
                + "pm unhide" + packageArg + "; "
                + "packages=$(" + list + ") || exit 1; "
                + "if ! printf '%s\\n' \"$packages\"" + listed + "; then "
                + "pm install-existing" + packageArg + " || exit 1; "
                + "packages=$(" + list + ") || exit 1; "
                + "printf '%s\\n' \"$packages\"" + listed + " || { "
                + "printf '%s\\n' '应用解冻后仍不可见：" + pkg + "'; exit 1; }; fi; fi; "
                + "disabled=$(pm list packages -d" + packageArg + ") || exit 1; "
                + "if printf '%s\\n' \"$disabled\"" + listed + "; then pm enable" + packageArg + " || exit 1; fi; "
                + "pm default-state" + packageArg + " || exit 1";
        if (!target.equals(pkg)) {
            String componentArg = " --user current '" + target + "'";
            action += "; pm enable" + componentArg + " && pm default-state" + componentArg;
        }
        return action;
    }
}
