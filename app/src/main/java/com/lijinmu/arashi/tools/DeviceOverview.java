package com.lijinmu.arashi.tools;

import android.content.Context;

/** Read-only device properties for the home screen. Call from a background thread. */
public final class DeviceOverview {
    private DeviceOverview() {}

    public static String modelName() {
        return applicationProperty("persist.sys.zyb_name");
    }

    public static String osVersion() {
        return applicationProperty("ro.build.version.os");
    }

    public static String serialNumber(Context context) {
        String serial = applicationProperty("ro.boot.serialno");
        if (!serial.isEmpty()) return serial;

        WorkMode mode = WorkMode.get(context);
        // Return a failing status for an empty property so Shell mode can fall back to Root.
        String bootSerialCommand = "serial=$(getprop ro.boot.serialno) && [ -n \"$serial\" ]"
                + " && printf '%s\\n' \"$serial\"";
        serial = value(mode.execute(context, bootSerialCommand));
        if (serial.isEmpty() && mode == WorkMode.ROOT && WorkMode.shellReady()) {
            serial = value(ShizukuCommands.run(context, bootSerialCommand));
        }
        return serial.isEmpty() ? applicationProperty("persist.sys.serialno") : serial;
    }

    private static String applicationProperty(String name) {
        return value(RootShell.runProcess("sh", "-c", "getprop " + name));
    }

    private static String value(RootShell.Result result) {
        return result.ok ? result.output.trim() : "";
    }
}
