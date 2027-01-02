package com.lijinmu.arashi.security;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/** Shared device compatibility check for the app and every Xposed process. */
public final class SystemBrandCheck {
    private static final String BRAND_PROPERTY = "ro.product.system.brand";
    private static final String OVERRIDE_PROPERTY = "persist.sys.lijinmu_flag";

    private SystemBrandCheck() {}

    public static boolean isOverrideEnabled() {
        return "yes".equals(readProperty(OVERRIDE_PROPERTY));
    }

    public static boolean isSupported() {
        if (isOverrideEnabled()) return true;
        return isSupportedBrand(readProperty(BRAND_PROPERTY));
    }

    static boolean isSupportedBrand(String brand) {
        if (brand == null) return false;
        String value = brand.trim();
        return "ZYB".equals(value);
    }

    private static String readProperty(String property) {
        // Injected processes can use the property API directly, including system_server
        // before an application Context is available.
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            return (String) properties.getDeclaredMethod("get", String.class)
                    .invoke(null, property);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Regular app processes may have restricted access to hidden APIs.
        }

        Process process = null;
        try {
            process = new ProcessBuilder("/system/bin/getprop", property).start();
            if (!process.waitFor(2, TimeUnit.SECONDS) || process.exitValue() != 0) return null;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                return reader.readLine();
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (process != null) process.destroy();
        }
    }
}
