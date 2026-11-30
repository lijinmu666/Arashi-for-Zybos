package com.lijinmu.arashi.xposed.hooks;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Restores stripped command plumbing using the firmware's real streaming/incremental loader. */
public final class ShellDataLoaderCompat {
    private static final String LOADER = "com.android.server.pm.PackageManagerShellCommandDataLoader";
    private ShellDataLoaderCompat() {}

    public static int install(Object shell, Object params, String installer, int user,
            List<String> paths, long size, boolean apex, long timeout, boolean incremental) throws Throwable {
        ClassLoader cl = shell.getClass().getClassLoader();
        Class<?> loader = Class.forName(LOADER, false, cl);
        Class<?> command = Class.forName("android.os.ShellCommand", false, cl);
        String factory = incremental ? "getIncrementalDataLoaderParams" : "getStreamingDataLoaderParams";
        Object dataLoader = invokeStatic(loader, factory, new Class<?>[]{command}, shell);
        Class<?> dataParams = Class.forName("android.content.pm.DataLoaderParams", false, cl);
        ShellInstallCompat.call(params, "setDataLoaderParams", new Class<?>[]{dataParams}, dataLoader);
        if ((paths.isEmpty() || "-".equals(paths.get(0))) && size <= 0)
            throw new IllegalArgumentException("Stdin installation requires -S SIZE");
        if (paths.contains("-") && paths.size() > 1)
            throw new IllegalArgumentException("Cannot mix raw stdin and file arguments");
        if (apex && paths.size() > 1)
            throw new IllegalArgumentException("Cannot specify splits for APEX");

        // Parse and validate every descriptor before creating a session.
        List<Entry> entries = new ArrayList<>();
        if (paths.isEmpty() || "-".equals(paths.get(0))) {
            entries.add(new Entry("base." + (apex ? "apex" : "apk"), size,
                    metadata(cl, 0, "base", false), null));
        } else {
            Set<String> names = new HashSet<>();
            for (String path : paths) {
                Entry entry = path.indexOf(':') < 0 ? local(shell, cl, path) : descriptor(cl, path);
                if (!names.add(entry.name)) throw new IllegalArgumentException("Duplicate split name: " + entry.name);
                entries.add(entry);
            }
        }
        // Keep every permission/IncFS/V4/signature/ABI check in PackageInstaller and native IncFS.
        int id = (Integer) ShellInstallCompat.call(shell, "doCreateSession",
                new Class<?>[]{params.getClass(), String.class, int.class}, params, installer, user);
        boolean committed = false;
        try {
            Object binder = ShellInstallCompat.call(ShellInstallCompat.packageInstaller(shell),
                    "openSession", new Class<?>[]{int.class}, id);
            Class<?> binderType = Class.forName("android.content.pm.IPackageInstallerSession", false, cl);
            Class<?> sessionType = Class.forName("android.content.pm.PackageInstaller$Session", false, cl);
            Constructor<?> constructor = sessionType.getDeclaredConstructor(binderType);
            constructor.setAccessible(true);
            Object session = constructor.newInstance(binder);
            try {
                for (Entry entry : entries) {
                    ShellInstallCompat.call(session, "addFile",
                            new Class<?>[]{int.class, String.class, long.class, byte[].class, byte[].class},
                            0, entry.name, entry.size, entry.metadata, entry.signature);
                }
            } finally { ShellInstallCompat.call(session, "close", new Class<?>[0]); }
            int result = ShellInstallCompat.commit(shell, id, timeout);
            committed = result == 0;
            return result;
        } finally {
            if (!committed) {
                try { ShellInstallCompat.call(shell, "doAbandonSession", new Class<?>[]{int.class, boolean.class}, id, false); }
                catch (Throwable ignored) {}
            }
        }
    }

    private static Entry local(Object shell, ClassLoader cl, String path) throws Throwable {
        String name = new File(path).getName();
        Object fd = ShellInstallCompat.call(shell, "openFileForSystem", new Class<?>[]{String.class, String.class}, path, "r");
        if (fd == null) throw new IllegalArgumentException("Cannot open APK: " + path);
        long size;
        try { size = ((Number) ShellInstallCompat.call(fd, "getStatSize", new Class<?>[0])).longValue(); }
        finally { ShellInstallCompat.call(fd, "close", new Class<?>[0]); }
        if (size <= 0) throw new IllegalArgumentException("Empty or unknown APK size: " + path);
        byte[] signature = null;
        Object sigFd = ShellInstallCompat.call(shell, "openFileForSystem",
                new Class<?>[]{String.class, String.class}, path + ".idsig", "r");
        if (sigFd != null) {
            try {
                Class<?> v4 = Class.forName("android.util.apk.V4Signature", false, cl);
                Class<?> pfd = Class.forName("android.os.ParcelFileDescriptor", false, cl);
                Object parsed = invokeStatic(v4, "readFrom", new Class<?>[]{pfd}, sigFd);
                if (parsed == null) throw new IllegalArgumentException("Invalid V4 signature: " + path);
                signature = (byte[]) ShellInstallCompat.call(parsed, "toByteArray", new Class<?>[0]);
            } finally { ShellInstallCompat.call(sigFd, "close", new Class<?>[0]); }
        }
        return new Entry(name, size, metadata(cl, 1, path, true), signature);
    }

    private static Entry descriptor(ClassLoader cl, String arg) throws Throwable {
        String[] parts = arg.split(":", -1);
        if (parts.length < 2 || parts.length > 5 || parts[0].isEmpty()
                || !new File(parts[0]).getName().equals(parts[0]))
            throw new IllegalArgumentException("Invalid installation file descriptor: " + arg);
        long size = Long.parseLong(parts[1]);
        if (size <= 0) throw new IllegalArgumentException("APK size must be positive");
        String fileId = parts.length > 2 && !parts[2].isEmpty() ? parts[2] : parts[0];
        byte[] sig = parts.length > 3 ? Base64.getDecoder().decode(parts[3]) : null;
        int version = parts.length > 4 ? Integer.parseInt(parts[4]) : 0;
        if (version != 0 && version != 1) throw new IllegalArgumentException("Unsupported streaming version: " + version);
        if (sig != null && sig.length > 0) {
            Class<?> v4 = Class.forName("android.util.apk.V4Signature", false, cl);
            if (invokeStatic(v4, "readFrom", new Class<?>[]{byte[].class}, sig) == null)
                throw new IllegalArgumentException("Invalid V4 signature");
        }
        return new Entry(parts[0], size, metadata(cl, sig == null ? 0 : version == 0 ? 2 : 3, fileId, false), sig);
    }

    private static byte[] metadata(ClassLoader cl, int mode, String data, boolean local) throws Throwable {
        Class<?> metadata = Class.forName(LOADER + "$Metadata", false, cl);
        Object value;
        if (local) {
            value = invokeStatic(metadata, "forLocalFile", new Class<?>[]{String.class}, data);
        } else {
            // 9.1.2 retained the native metadata format but stripped the three convenience factories.
            Constructor<?> constructor = metadata.getDeclaredConstructor(byte.class, String.class, String.class);
            constructor.setAccessible(true);
            value = constructor.newInstance((byte) mode, data, null);
        }
        return (byte[]) ShellInstallCompat.call(value, "toByteArray", new Class<?>[0]);
    }

    private static Object invokeStatic(Class<?> type, String name, Class<?>[] types, Object... args) throws Throwable {
        Method method = type.getDeclaredMethod(name, types);
        method.setAccessible(true);
        try { return method.invoke(null, args); }
        catch (InvocationTargetException error) { throw error.getCause(); }
    }

    private static final class Entry {
        final String name;
        final long size;
        final byte[] metadata, signature;
        Entry(String name, long size, byte[] metadata, byte[] signature) {
            this.name = name; this.size = size; this.metadata = metadata; this.signature = signature;
        }
    }
}
