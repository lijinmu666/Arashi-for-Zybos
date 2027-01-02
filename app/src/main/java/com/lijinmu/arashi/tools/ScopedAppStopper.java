package com.lijinmu.arashi.tools;

/** Restarts only the application selected by a Hook category, or the Android framework. */
public final class ScopedAppStopper {
    private static final String ROOT_CHECK =
            "if [ \"$(id -u)\" != 0 ]; then echo ROOT_REQUIRED; exit 77; fi; ";
    private ScopedAppStopper() {}

    public static RootResult stop(android.content.Context context, String packageName) {
        String command = buildCommand(packageName);
        if (command == null) return new RootResult(false, "INVALID_SCOPE");
        RootShell.Result result = WorkMode.get(context).execute(context, command);
        return new RootResult(result.ok, result.output);
    }

    static String buildCommand(String packageName) {
        if (packageName == null) return null;
        switch (packageName) {
            case "android":
                // Restart Android userspace without rebooting the kernel.
                return ROOT_CHECK + "setprop ctl.restart zygote";
            case "com.android.systemui":
            case "com.android.settings":
            case "com.zuoyebang.iot.pad.launcher14":
            case "com.android.launcher3":
            case "com.android.packageinstaller":
                break;
            default:
                // Only explicit application categories may request process termination.
                return null;
        }
        String patterns = packageName + "|" + packageName + ":*";
        return ROOT_CHECK
                + "echo ROOT_GRANTED; failed=0; "
                // argv[0] preserves full package names; comm is truncated to 15 characters.
                + "for proc in /proc/[0-9]*; do "
                + "[ -r \"$proc/cmdline\" ] || continue; "
                + "name=$(tr '\\000' '\\n' < \"$proc/cmdline\" 2>/dev/null | head -n 1); "
                + "case \"$name\" in " + patterns
                + ") pid=$" + "{proc##*/}; "
                // Already-exited processes are successful, not a permission failure.
                + "kill -9 \"$pid\" 2>/dev/null || { [ ! -d \"$proc\" ] || failed=1; };; "
                + "esac; done; "
                + "if [ \"$failed\" != 0 ]; then echo APP_KILL_FAILED; exit 1; fi; ";
    }

    public static final class RootResult {
        public final boolean ok;
        public final String output;
        private RootResult(boolean ok, String output) {
            this.ok = ok;
            this.output = output == null ? "" : output;
        }
    }
}
