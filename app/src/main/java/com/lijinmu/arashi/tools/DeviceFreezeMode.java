package com.lijinmu.arashi.tools;

import android.content.Context;

/** Saved preference is independent of temporary Root availability. */
public enum DeviceFreezeMode {
    USER("用户禁用", "无需 Root；部分系统重启后会恢复", "disable-user", "new state: disabled-user"),
    SYSTEM("禁用", "需要 Root 权限", "disable", "new state: disabled"),
    HIDDEN("隐藏", "需要 Root 权限；隐藏整个应用", "hide", "hidden state: true"),
    UNINSTALLED("为用户卸载", "使用 pm uninstall --user 0；解冻时恢复安装", "uninstall", "Success");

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
            // Do not report a hidden app as restored just because enable succeeded.
            // Shell can still enable ordinary apps when unhide itself is disallowed.
            action = "if ! pm list packages --user 0 '" + pkg + "' | grep -Fxq 'package:" + pkg + "'; then "
                    + "pm install-existing --user 0 '" + pkg + "' || exit 1; fi; "
                    + "(pm unhide --user current '" + pkg + "' 2>&1 || true) >/dev/null; "
                    + "pm list packages --user current '" + pkg + "' | grep -Fxq 'package:" + pkg + "'"
                    + " && pm enable --user current '" + target + "'";
            expected = "new state: enabled";
        }
        return "if result=$( " + action + " 2>&1) && printf '%s\\n' \"$result\" | grep -q '"
                + expected + "$'; then item_ok=1; else printf '%s\\n' \"$result\"; fi";
    }
}
