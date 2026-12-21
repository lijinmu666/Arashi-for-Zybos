package com.lijinmu.arashi.xposed.hooks;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Dependency-free, read-only DEX fingerprinting. Never loads candidate classes while scanning. */
final class LauncherMaskLocator {
    private static final String WRAPPER = "Landroid/graphics/drawable/DrawableWrapper;";
    private static final String DRAWABLE = "Landroid/graphics/drawable/Drawable;";
    private static final String CANVAS = "Landroid/graphics/Canvas;";
    private static final String RECT = "Landroid/graphics/Rect;";
    private static final String PATH = "Landroid/graphics/Path;";
    private static final String ADAPTIVE = "Landroid/graphics/drawable/AdaptiveIconDrawable;";
    private static final String RESOURCES = "Landroid/content/res/Resources;";
    private static final String STRING = "Ljava/lang/String;";

    record Target(String wrapper, String cacheOwner, String cacheMethod) {}
    record Method(String owner, String name, String args, String result) {}
    record Body(Method method, int code) {}
    record Definition(String owner, String parent, List<Body> bodies) {}
    record Cache(String owner, String name) {}

    static Target find(String... apks) throws IOException {
        List<String> wrappers = new ArrayList<>();
        List<Cache> caches = new ArrayList<>();
        for (String apk : apks) {
            if (apk == null) continue;
            try (ZipFile zip = new ZipFile(apk)) {
                for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
                    ZipEntry e = entries.nextElement();
                    if (!e.getName().matches("classes[0-9]*\\.dex")) continue;
                    if (e.getSize() < 112 || e.getSize() > 64L * 1024 * 1024)
                        throw new IOException("Unexpected DEX size");
                    try (InputStream input = zip.getInputStream(e)) {
                        new Dex(input.readAllBytes()).collect(wrappers, caches);
                    }
                }
            }
        }
        if (wrappers.size() != 1 || caches.size() != 1) return null;
        Cache cache = caches.get(0);
        return new Target(binary(wrappers.get(0)), binary(cache.owner()), cache.name());
    }

    private static String binary(String descriptor) {
        return descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
    }

    private static final class Dex {
        final ByteBuffer b;
        final String[] strings, types;
        final Method[] methods;
        final List<Definition> definitions = new ArrayList<>();

        Dex(byte[] bytes) throws IOException {
            b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (bytes.length < 112 || bytes[0] != 'd' || bytes[1] != 'e' || bytes[2] != 'x'
                    || u(32) != bytes.length || u(40) != 0x12345678)
                throw new IOException("Invalid DEX");
            strings = new String[u(56)];
            for (int i = 0; i < strings.length; i++) {
                int[] pos = {u(u(60) + i * 4)};
                leb(pos);
                int start = pos[0], end = start;
                while (b.get(end) != 0) end++;
                // Only API names, descriptors and ASCII fingerprint strings are compared.
                strings[i] = new String(bytes, start, end - start, StandardCharsets.UTF_8);
            }
            types = new String[u(64)];
            for (int i = 0; i < types.length; i++) types[i] = strings[u(u(68) + i * 4)];
            int protoOffset = u(76);
            methods = new Method[u(88)];
            for (int i = 0; i < methods.length; i++) {
                int p = u(92) + i * 8;
                int proto = protoOffset + h(p + 2) * 12;
                int params = u(proto + 8);
                StringBuilder args = new StringBuilder();
                if (params != 0) {
                    for (int j = 0; j < u(params); j++) args.append(types[h(params + 4 + j * 2)]);
                }
                methods[i] = new Method(types[h(p)], strings[u(p + 4)], args.toString(), types[u(proto + 4)]);
            }
            for (int i = 0; i < u(96); i++) {
                int p = u(100) + i * 32;
                int data = u(p + 24), superIndex = u(p + 8);
                if (data == 0) continue;
                int[] cursor = {data};
                int sf = leb(cursor), inf = leb(cursor), direct = leb(cursor), virtual = leb(cursor);
                for (int j = 0; j < sf + inf; j++) { leb(cursor); leb(cursor); }
                List<Body> bodies = new ArrayList<>(direct + virtual);
                for (int count : new int[]{direct, virtual}) {
                    int index = 0;
                    for (int j = 0; j < count; j++) {
                        index += leb(cursor);
                        leb(cursor);
                        bodies.add(new Body(methods[index], leb(cursor)));
                    }
                }
                definitions.add(new Definition(types[u(p)], superIndex < 0 ? "" : types[superIndex], bodies));
            }
        }

        int u(int p) { return b.getInt(p); }
        int h(int p) { return Short.toUnsignedInt(b.getShort(p)); }
        int leb(int[] p) {
            int out = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int v = Byte.toUnsignedInt(b.get(p[0]++));
                out |= (v & 127) << shift;
                if ((v & 128) == 0) return out;
            }
            throw new IllegalArgumentException("Bad ULEB128");
        }

        void collect(List<String> wrappers, List<Cache> caches) {
            Set<String> candidates = new HashSet<>();
            for (Definition def : definitions) {
                if (WRAPPER.equals(def.parent())) {
                    boolean ctor = false, draw = false, bounds = false;
                    for (Body body : def.bodies()) {
                        Method m = body.method();
                        if ("<init>".equals(m.name()) && (DRAWABLE + "F").equals(m.args())) ctor = true;
                        if ("draw".equals(m.name()) && CANVAS.equals(m.args())) {
                            Set<Method> calls = calls(body);
                            draw = has(calls, CANVAS, "clipPath") && has(calls, WRAPPER, "draw");
                        }
                        if ("onBoundsChange".equals(m.name()) && RECT.equals(m.args())) {
                            Set<Method> calls = calls(body);
                            bounds = has(calls, PATH, "addRoundRect") && has(calls, PATH, "cubicTo");
                        }
                    }
                    if (ctor && draw && bounds) candidates.add(def.owner());
                }
                boolean iconProvider = def.bodies().stream().anyMatch(body ->
                        "<clinit>".equals(body.method().name()) && usesString(body, "config_icon_mask")
                                && has(calls(body), RESOURCES, "getIdentifier"));
                if (iconProvider) {
                    for (Body body : def.bodies()) {
                        Method m = body.method();
                        if (m.args().isEmpty() && STRING.equals(m.result())
                                && has(calls(body), RESOURCES, "getString")) caches.add(new Cache(def.owner(), m.name()));
                    }
                }
            }
            // Only accept wrappers constructed and drawn by an icon factory which also
            // normalizes adaptive icons against the platform mask. Reject unrelated rounded views.
            for (Definition def : definitions) {
                boolean normalizes = false;
                Set<String> createdAndDrawn = new HashSet<>();
                for (Body body : def.bodies()) {
                    Method m = body.method();
                    if (m.args().equals(DRAWABLE + "ZLandroid/graphics/RectF;[F")
                            && m.result().equals(DRAWABLE)) {
                        normalizes |= has(calls(body), ADAPTIVE, "getIconMask");
                    }
                    if ((!m.result().equals("Landroid/graphics/Bitmap;") && !m.result().equals("V"))
                            || !m.args().contains(DRAWABLE) || candidates.isEmpty()) continue;
                    Set<Method> calls = calls(body);
                    for (String c : candidates) {
                        if (has(calls, c, "<init>") && has(calls, c, "draw")) createdAndDrawn.add(c);
                    }
                }
                if (normalizes) wrappers.addAll(createdAndDrawn);
            }
        }

        static boolean has(Set<Method> calls, String owner, String name) {
            for (Method m : calls) if (owner.equals(m.owner()) && name.equals(m.name())) return true;
            return false;
        }

        Set<Method> calls(Body body) {
            Set<Method> out = new HashSet<>();
            scan(body, out, null);
            return out;
        }
        boolean usesString(Body body, String s) { return scan(body, null, s); }

        boolean scan(Body body, Set<Method> calls, String needle) {
            if (body.code() == 0) return false;
            int start = body.code() + 16, size = u(body.code() + 12);
            for (int i = 0; i < size;) {
                int p = start + i * 2, first = h(p), op = first & 255, w = width(op);
                if (op == 0 && (first >>> 8) != 0) {
                    int type = first >>> 8;
                    if (type == 1) w = 4 + 2 * h(p + 2);
                    else if (type == 2) w = 2 + 4 * h(p + 2);
                    else if (type == 3) {
                        long length = (long) h(p + 2) * Integer.toUnsignedLong(u(p + 4));
                        if (length > Integer.MAX_VALUE) throw new IllegalArgumentException("DEX payload");
                        w = 4 + (int) ((length + 1) / 2);
                    } else throw new IllegalArgumentException("DEX payload type");
                }
                if (w <= 0 || w > size - i) throw new IllegalArgumentException("DEX instruction width");
                if (calls != null && ((op >= 0x6e && op <= 0x72) || (op >= 0x74 && op <= 0x78)))
                    calls.add(methods[h(p + 2)]);
                if (needle != null && (op == 0x1a || op == 0x1b)
                        && needle.equals(strings[op == 0x1a ? h(p + 2) : u(p + 2)])) return true;
                i += w;
            }
            return false;
        }
        static int width(int op) {
            if (op == 0x18) return 5;
            if (op == 0xfa || op == 0xfb) return 4;
            if (op == 3 || op == 6 || op == 9 || op == 0x14 || op == 0x17
                    || op == 0x1b || (op >= 0x24 && op <= 0x26)
                    || (op >= 0x2a && op <= 0x2c) || (op >= 0x6e && op <= 0x72)
                    || (op >= 0x74 && op <= 0x78) || op == 0xfc || op == 0xfd) return 3;
            if (op == 2 || op == 5 || op == 8 || op == 0x13 || op == 0x15 || op == 0x16
                    || op == 0x19 || op == 0x1a || op == 0x1c || op == 0x1f || op == 0x20
                    || op == 0x22 || op == 0x23 || op == 0x29 || (op >= 0x2d && op <= 0x3d)
                    || (op >= 0x44 && op <= 0x6d) || (op >= 0x90 && op <= 0xaf)
                    || (op >= 0xd0 && op <= 0xe2) || op == 0xfe || op == 0xff) return 2;
            return 1;
        }
    }
}
