package com.lijinmu.arashi.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Select only existing, mutable framework icon-shape RROs; never install or fabricate one. */
public final class SystemIconShapes {
    private static final String CATEGORY = "android.theme.customization.adaptive_icon_shape";
    private static final Pattern ROW = Pattern.compile("^\\[(x| )\\]\\s+([a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)+)$");
    private static final Pattern FIELD = Pattern.compile("^\\s*(m[A-Za-z]+)\\.*:\\s*(.*?)\\s*$");
    private static final Pattern SYSTEM_APK = Pattern.compile("^/(?:system(?:/product|/system_ext|/vendor|/odm)?|product|system_ext|vendor|odm|oem)/.+\\.apk$");
    private SystemIconShapes() {}

    public record Shape(String packageName, boolean enabled) {}
    public record Snapshot(String user, List<Shape> shapes) {}

    private static String run(String command) {
        RootShell.Result result = RootShell.run(command);
        if (!result.ok) throw new IllegalStateException(result.output);
        return result.output;
    }

    private static String currentUser() {
        String user = run("am get-current-user").trim();
        if (!user.matches("[0-9]+")) throw new IllegalStateException("无法识别当前系统用户");
        return user;
    }

    public static synchronized Snapshot read() {
        return readUser(currentUser());
    }

    private static Snapshot readUser(String user) {
        String list = run("cmd overlay list --user " + user + " android");
        List<Shape> shapes = new ArrayList<>();
        for (String line : list.split("\\R")) {
            var row = ROW.matcher(line.trim());
            if (!row.matches()) continue; // Not available, or a named fabricated overlay.
            String name = row.group(2);
            String dump = run("cmd overlay dump --user " + user + " " + name);
            Shape shape = parse(name, row.group(1).equals("x"), dump);
            if (shape != null) shapes.add(shape);
        }
        return new Snapshot(user, List.copyOf(shapes));
    }

    static Shape parse(String name, boolean enabled, String dump) {
        Map<String, String> fields = new HashMap<>();
        for (String line : dump.split("\\R")) {
            var field = FIELD.matcher(line);
            if (field.matches()) fields.putIfAbsent(field.group(1), field.group(2));
        }
        if (!name.equals(fields.get("mPackageName"))
                || !"android".equals(fields.get("mTargetPackageName"))
                || !CATEGORY.equals(fields.get("mCategory"))
                || !"true".equals(fields.get("mIsMutable"))
                || "true".equals(fields.get("mIsFabricated"))
                || !SYSTEM_APK.matcher(fields.getOrDefault("mBaseCodePath", "")).matches()) return null;
        return new Shape(name, enabled);
    }

    /** Null selects the framework's base shape by disabling only these eligible RROs. */
    public static synchronized Snapshot select(String expectedUser, String selectedPackage) {
        if (!currentUser().equals(expectedUser)) throw new IllegalStateException("系统用户已切换，请重新打开页面");
        Snapshot before = readUser(expectedUser);
        if (before.shapes().isEmpty() || (selectedPackage != null
                && before.shapes().stream().noneMatch(s -> s.packageName().equals(selectedPackage)))) {
            throw new IllegalStateException("图标遮罩已不可用，请刷新页面");
        }
        try {
            // Enable the chosen shape first, then disable only other eligible shape RROs.
            for (Shape shape : before.shapes()) {
                if (shape.packageName().equals(selectedPackage) && !shape.enabled()) set(expectedUser, shape, true);
            }
            for (Shape shape : before.shapes()) {
                if (!shape.packageName().equals(selectedPackage) && shape.enabled()) set(expectedUser, shape, false);
            }
            Snapshot after = readUser(expectedUser);
            if (after.shapes().size() != before.shapes().size()
                    || before.shapes().stream().anyMatch(old -> after.shapes().stream().noneMatch(
                            s -> s.packageName().equals(old.packageName())
                                    && s.enabled() == s.packageName().equals(selectedPackage)))) {
                throw new IllegalStateException("系统没有保留所选遮罩状态");
            }
            return after;
        } catch (RuntimeException failure) {
            // Restore the previous enabled state, without touching unrelated overlays.
            boolean restored = true;
            for (Shape shape : before.shapes()) {
                try { set(expectedUser, shape, shape.enabled()); }
                catch (RuntimeException ignored) { restored = false; }
            }
            throw new IllegalStateException("切换失败：" + failure.getMessage()
                    + (restored ? "\n已尝试恢复原状态" : "\n部分原状态恢复失败，请检查系统遮罩"), failure);
        }
    }

    private static void set(String user, Shape shape, boolean enabled) {
        run("cmd overlay " + (enabled ? "enable" : "disable") + " --user " + user + " " + shape.packageName());
    }
}
