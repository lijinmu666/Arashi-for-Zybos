package com.lijinmu.arashi.xposed;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Firmware requirements for settings availability and initial defaults. */
public final class BehaviorCompatibility {
    public static final String REQUIREMENT = "需要 AIbangOS V7.13.0 及更新版本";
    private static final Pattern VERSION = Pattern.compile(
            "^V([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:[._+\\-].*)?$");
    private static final boolean SUPPORTED = readSupported(13);
    private static final boolean INSTALLER_AUTH_SUPPORTED = readSupported(14);
    public static final String INSTALLER_AUTH_REQUIREMENT = "需要 AIbangOS V7.14.0 及更新版本";

    public static boolean isInstallerAuthSupported() { return INSTALLER_AUTH_SUPPORTED; }

    private static final boolean SCREEN_RECORDING_SUPPORTED = supportsScreenRecordingVersion(readOsVersion());
    public static final String SCREEN_RECORDING_REQUIREMENT = "仅支持 AIbangOS V9.1.2 以下的版本";

    public static boolean isScreenRecordingSupported() { return SCREEN_RECORDING_SUPPORTED; }

    /** V9.1.2 and later provide the audio-source controls natively. Unknown versions stay off. */
    public static boolean supportsScreenRecordingVersion(String value) {
        if (value == null) return false;
        Matcher match = VERSION.matcher(value.trim());
        if (!match.matches()) return false;
        try {
            int major = Integer.parseInt(match.group(1));
            int minor = Integer.parseInt(match.group(2));
            int patch = Integer.parseInt(match.group(3));
            return major < 9 || (major == 9 && (minor < 1 || (minor == 1 && patch < 2)));
        } catch (NumberFormatException error) {
            return false;
        }
    }

    private static final boolean LAUNCHER_LONG_PRESS_SUPPORTED =
            supportsLauncherVersion(readOsVersion());

    public static boolean supportsLauncherVersion(String version) {
        return "V7.10.0".equals(version) || "V7.13.0".equals(version)
                || "V9.1.2".equals(version);
    }

    public static boolean isLauncherLongPressSupported() { return LAUNCHER_LONG_PRESS_SUPPORTED; }

    public static boolean isPackageInstallerFreshInstallSupported() {
        return "V9.1.2".equals(readOsVersion());
    }

    private BehaviorCompatibility() {}

    public static boolean requiresVersion(String key) {
        return HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING.equals(key)
                || HookConfig.KEY_BLOCK_APP_UNINSTALL.equals(key);
    }

    public static boolean isForcedFreezeSupported() { return INSTALLER_AUTH_SUPPORTED; }

    public static boolean isPadMsWatchdogSupported() { return INSTALLER_AUTH_SUPPORTED; }

    public static boolean isSupported() { return SUPPORTED; }

    public static boolean supportsVersion(String value) {
        return supportsVersion(value, 13);
    }

    public static boolean supportsVersion(String value, int minimumMinor) {
        if (value == null) return false;
        Matcher match = VERSION.matcher(value.trim());
        if (!match.matches()) return false;
        try {
            int major = Integer.parseInt(match.group(1));
            int minor = Integer.parseInt(match.group(2));
            Integer.parseInt(match.group(3));
            return major > 7 || (major == 7 && minor >= minimumMinor);
        } catch (NumberFormatException error) {
            return false;
        }
    }

    private static boolean readSupported(int minimumMinor) {
        return supportsVersion(readOsVersion(), minimumMinor);
    }

    private static String readOsVersion() {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            return (String) properties.getDeclaredMethod("get", String.class)
                    .invoke(null, "ro.build.version.os");
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
    }
}
