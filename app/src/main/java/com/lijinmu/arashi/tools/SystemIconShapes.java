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
    public record Snapshot(String user, List<Shape> shapes, String selectedPackage) {}

    // Persist the original RRO state before the first change, separately for each user.
    public interface Store {
        String load(String user);
        boolean save(String user, String value);
    }

    private record Session(String selected, Map<String, Boolean> original) {
        String encode() {
            StringBuilder value = new StringBuilder(selected);
            original.forEach((name, enabled) -> value.append('\n').append(name)
                    .append('=').append(enabled ? '1' : '0'));
            return value.toString();
        }

        static Session decode(String value) {
            if (value == null) return null;
            String[] lines = value.split("\\n");
            Map<String, Boolean> original = new HashMap<>();
            for (int i = 1; i < lines.length; i++) {
                String[] pair = lines[i].split("=", -1);
                if (pair.length != 2 || !ROW.matcher("[x] " + pair[0]).matches()
                        || !("0".equals(pair[1]) || "1".equals(pair[1]))) {
                    throw new IllegalStateException("无法读取之前保存的系统遮罩状态");
                }
                original.put(pair[0], "1".equals(pair[1]));
            }
            if (!original.containsKey(lines[0])) {
                throw new IllegalStateException("无法读取之前保存的系统遮罩状态");
            }
            return new Session(lines[0], original);
        }
    }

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

    public static synchronized Snapshot read(Store store) {
        String user = currentUser();
        Session session = Session.decode(store.load(user));
        return new Snapshot(user, readUser(user).shapes(), session == null ? null : session.selected());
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
        return new Snapshot(user, List.copyOf(shapes), null);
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

    /** Null ends Arashi management and restores the state captured before its first change. */
    public static synchronized Snapshot select(Store store, String expectedUser, String selectedPackage) {
        if (!currentUser().equals(expectedUser)) throw new IllegalStateException("系统用户已切换，请重新打开页面");
        String oldValue = store.load(expectedUser);
        Session previous = Session.decode(oldValue);
        // A fresh/default selection must not write to Overlay Manager or preferences.
        if (selectedPackage == null && previous == null) return readUser(expectedUser);

        Snapshot before = readUser(expectedUser);
        if (selectedPackage != null && before.shapes().stream().noneMatch(
                s -> s.packageName().equals(selectedPackage))) {
            throw new IllegalStateException("图标遮罩已不可用，请刷新页面");
        }
        Map<String, Boolean> original = new HashMap<>();
        if (previous != null) original.putAll(previous.original());
        Map<String, Boolean> desired = new HashMap<>();
        for (Shape shape : before.shapes()) {
            if (selectedPackage != null) {
                // Include newly encountered RROs before we modify them, e.g. following OTA.
                original.putIfAbsent(shape.packageName(), shape.enabled());
                desired.put(shape.packageName(), shape.packageName().equals(selectedPackage));
            } else if (original.containsKey(shape.packageName())) {
                // Only restore RROs that Arashi had recorded and could have changed.
                desired.put(shape.packageName(), original.get(shape.packageName()));
            }
        }
        // Journal before changing any RRO, so a process death cannot lose the original state.
        if (selectedPackage != null && !store.save(expectedUser, new Session(selectedPackage, original).encode())) {
            throw new IllegalStateException("无法保存原始系统遮罩状态");
        }
        List<Shape> changed = new ArrayList<>();
        try {
            // Enable requested RROs first, then disable unwanted ones.
            for (boolean enable : new boolean[]{true, false}) {
                for (Shape shape : before.shapes()) {
                    Boolean target = desired.get(shape.packageName());
                    if (target != null && target == enable && shape.enabled() != enable) {
                        changed.add(shape);
                        set(expectedUser, shape, enable);
                    }
                }
            }
            Snapshot after = readUser(expectedUser);
            if (desired.entrySet().stream().anyMatch(entry -> after.shapes().stream().noneMatch(
                    s -> s.packageName().equals(entry.getKey()) && s.enabled() == entry.getValue()))) {
                throw new IllegalStateException("系统没有保留所选遮罩状态");
            }
            if (selectedPackage == null && !store.save(expectedUser, null)) {
                throw new IllegalStateException("无法清除已保存的系统遮罩状态");
            }
            return new Snapshot(expectedUser, after.shapes(), selectedPackage);
        } catch (RuntimeException failure) {
            boolean restored = true;
            for (int i = changed.size() - 1; i >= 0; i--) {
                Shape shape = changed.get(i);
                try { set(expectedUser, shape, shape.enabled()); }
                catch (RuntimeException ignored) { restored = false; }
            }
            // If rollback fails, retain the journal so the user can retry system default.
            if (restored && !store.save(expectedUser, oldValue)) restored = false;
            throw new IllegalStateException("切换失败：" + failure.getMessage()
                    + (restored ? "\n已恢复之前的状态" : "\n恢复未完成，请重新选择系统默认"), failure);
        }
    }

    private static void set(String user, Shape shape, boolean enabled) {
        run("cmd overlay " + (enabled ? "enable" : "disable") + " --user " + user + " " + shape.packageName());
    }
}
