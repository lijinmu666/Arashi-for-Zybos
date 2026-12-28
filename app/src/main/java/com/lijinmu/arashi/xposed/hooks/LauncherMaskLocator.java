package com.lijinmu.arashi.xposed.hooks;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Dependency-free, read-only DEX fingerprinting. Never loads candidate classes while scanning. */
final class LauncherMaskLocator {
    private static final Map<List<String>, Features> CACHE = new HashMap<>();
    private static final String WRAPPER = "Landroid/graphics/drawable/DrawableWrapper;";
    private static final String DRAWABLE = "Landroid/graphics/drawable/Drawable;";
    private static final String CANVAS = "Landroid/graphics/Canvas;";
    private static final String RECT = "Landroid/graphics/Rect;";
    private static final String PATH = "Landroid/graphics/Path;";
    private static final String ADAPTIVE = "Landroid/graphics/drawable/AdaptiveIconDrawable;";
    private static final String RESOURCES = "Landroid/content/res/Resources;";
    private static final String STRING = "Ljava/lang/String;";
    private static final String BITMAP = "Landroid/graphics/Bitmap;";
    private static final String PAINT = "Landroid/graphics/Paint;";
    private static final String VIEW = "Landroid/view/View;";
    private static final String USER = "Landroid/os/UserHandle;";
    private static final String COMPONENT = "Landroid/content/ComponentName;";
    private static final String LAUNCHER_ACTIVITY =
            "Lcom/zuoyebang/iot/pad/launcher/LauncherActivity;";
    private static final String BUBBLE = "Lcom/android/launcher3/BubbleTextView;";
    private static final String FOLDER_ICON = "Lcom/android/launcher3/folder/FolderIcon;";

    record Target(String wrapper, String cacheOwner, String cacheMethod) {}
    record Method(String owner, String name, String args, String result) {}
    record Body(Method method, int code) {}
    record DexField(String owner, String name, String type) {}
    record Token(int offset, String string, DexField field) {}
    record Definition(String owner, String parent, List<DexField> fields, List<Body> bodies) {}
    record Cache(String owner, String name) {}
    record Renderer(String owner, String drawMethod, String paintField, boolean primary) {}
    record Folder(String owner, String drawMethod, String sizeField, String leftField,
                  String topField, String viewField, String scaleField, Method setup) {}
    record IconMenu(String dragOwner, String dragMethod, String launcherOwner, String itemOwner,
                    String typeField, String dragOptionsOwner, String preDragField) {}
    private record WorkspaceDrag(Method entry, String launcher, String item, String options) {}
    private record PopupDrag(String options, DexField preDrag) {}
    record NotificationDot(String dispatch, String infoField, String countMethod,
                           Method draw, DexField bounds, DexField scale, DexField color,
                           List<DexField> positions) {}
    record FolderDot(String dispatch, String infoField, String countField) {}
    record Features(Target mask, List<Renderer> renderers, String iconFactory,
                    Folder folder, String wallpaperSnapshot, String wallpaperCaller,
                    String itemTypeOwner, String itemTypeField, IconMenu iconMenu, NotificationDot notificationDot, FolderDot folderDot) {}

    private static final class Accumulator {
        final List<String> wrappers = new ArrayList<>();
        final List<Cache> caches = new ArrayList<>();
        final List<Renderer> renderers = new ArrayList<>();
        final List<String> iconFactories = new ArrayList<>();
        final List<Folder> folders = new ArrayList<>();
        final List<String> wallpaperSnapshots = new ArrayList<>();
        final List<String> wallpaperCallers = new ArrayList<>();
        final List<DexField> itemTypes = new ArrayList<>();
        final List<DexField> workspaceListeners = new ArrayList<>();
        final List<DexField> menuItemTypes = new ArrayList<>();
        final List<WorkspaceDrag> dragEntries = new ArrayList<>();
        final List<PopupDrag> popupDrags = new ArrayList<>();
        final List<FolderDot> folderDots = new ArrayList<>();
        final List<NotificationDot> notificationDots = new ArrayList<>();
    }

    static Target find(String... apks) throws IOException {
        return findFeatures(apks).mask();
    }

    static synchronized Features findFeatures(String... apks) throws IOException {
        List<String> key = List.copyOf(Arrays.asList(Arrays.copyOf(apks, apks.length)));
        Features cached = CACHE.get(key);
        if (cached != null) return cached;
        Features found = scanFeatures(apks);
        CACHE.put(key, found);
        return found;
    }

    private static Features scanFeatures(String... apks) throws IOException {
        Accumulator out = new Accumulator();
        for (String apk : apks) {
            if (apk == null) continue;
            try (ZipFile zip = new ZipFile(apk)) {
                for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
                    ZipEntry e = entries.nextElement();
                    if (!e.getName().matches("classes[0-9]*\\.dex")) continue;
                    if (e.getSize() < 112 || e.getSize() > 64L * 1024 * 1024)
                        throw new IOException("Unexpected DEX size");
                    try (InputStream input = zip.getInputStream(e)) {
                        new Dex(input.readAllBytes()).collect(out);
                    }
                }
            }
        }
        Target mask = null;
        if (unique(out.wrappers) != null && unique(out.caches) != null) {
            Cache cache = unique(out.caches);
            mask = new Target(binary(unique(out.wrappers)), binary(cache.owner()), cache.name());
        }
        List<Renderer> renderers = dedupe(out.renderers);
        Folder folder = unique(out.folders);
        String factory = unique(out.iconFactories);
        String snapshot = unique(out.wallpaperSnapshots);
        String caller = unique(out.wallpaperCallers);
        DexField item = unique(out.itemTypes);
        DexField listener = unique(out.workspaceListeners);
        DexField menuItem = unique(out.menuItemTypes);
        PopupDrag popup = unique(out.popupDrags);
        IconMenu iconMenu = null;
        if (listener != null && menuItem != null && popup != null) {
            WorkspaceDrag drag = unique(out.dragEntries.stream()
                    .filter(entry -> entry.entry().owner().equals(listener.owner())
                            && entry.item().equals(menuItem.owner())
                            && entry.options().equals(popup.options()))
                    .collect(java.util.stream.Collectors.toList()));
            if (drag != null) {
                iconMenu = new IconMenu(binary(drag.entry().owner()), drag.entry().name(),
                        binary(drag.launcher()), binary(menuItem.owner()), menuItem.name(),
                        binary(drag.options()), popup.preDrag() == null ? null : popup.preDrag().name());
            }
        }
        return new Features(mask, renderers,
                factory == null ? null : binary(factory), folder,
                snapshot == null ? null : binary(snapshot),
                caller == null ? null : binary(caller),
                item == null ? null : binary(item.owner()),
                item == null ? null : item.name(), iconMenu, unique(out.notificationDots), unique(out.folderDots));
    }

    private static <T> T unique(Collection<T> values) {
        LinkedHashSet<T> unique = new LinkedHashSet<>(values);
        return unique.size() == 1 ? unique.iterator().next() : null;
    }

    private static <T> List<T> dedupe(Collection<T> values) {
        return List.copyOf(new LinkedHashSet<>(values));
    }

    static String binary(String descriptor) {
        return descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
    }

    private static final class Dex {
        final ByteBuffer b;
        final String[] strings, types;
        final DexField[] fields;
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
            fields = new DexField[u(80)];
            for (int i = 0; i < fields.length; i++) {
                int p = u(84) + i * 8;
                fields[i] = new DexField(types[h(p)], strings[u(p + 4)], types[h(p + 2)]);
            }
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
                List<DexField> declared = new ArrayList<>(sf + inf);
                for (int count : new int[]{sf, inf}) {
                    int index = 0;
                    for (int j = 0; j < count; j++) {
                        index += leb(cursor);
                        leb(cursor);
                        declared.add(fields[index]);
                    }
                }
                List<Body> bodies = new ArrayList<>(direct + virtual);
                for (int count : new int[]{direct, virtual}) {
                    int index = 0;
                    for (int j = 0; j < count; j++) {
                        index += leb(cursor);
                        leb(cursor);
                        bodies.add(new Body(methods[index], leb(cursor)));
                    }
                }
                definitions.add(new Definition(types[u(p)], superIndex < 0 ? "" : types[superIndex],
                        declared, bodies));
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

        void collectIconMenu(Definition def, Accumulator out) {
            if (def.owner().equals("Lcom/android/launcher3/Workspace;")) {
                for (Body body : def.bodies()) {
                    Method m = body.method();
                    if (!m.name().equals("getWorkspaceChildOnLongClickListener") || !m.args().isEmpty()) continue;
                    DexField listener = unique(fieldRefs(body).stream()
                            .filter(f -> f.type().startsWith("L"))
                            .collect(java.util.stream.Collectors.toList()));
                    if (listener != null) out.workspaceListeners.add(listener);
                }
            }
            if (!def.owner().equals("Lcom/android/launcher3/SecondaryDropTarget;")) return;
            for (Body body : def.bodies()) {
                Method m = body.method();
                if (!m.name().equals("getUninstallTarget") || !m.args().matches("L[^;]+;")
                        || !m.result().equals("Landroid/content/ComponentName;")) continue;
                Set<Method> calls = calls(body);
                if (!has(calls, "Landroid/content/pm/LauncherApps;", "resolveActivity")) continue;
                Method intent = unique(calls.stream().filter(c -> c.owner().equals(m.args())
                        && c.args().isEmpty() && c.result().equals("Landroid/content/Intent;"))
                        .collect(java.util.stream.Collectors.toList()));
                List<DexField> modelFields = fieldRefs(body).stream()
                        .filter(f -> f.owner().equals(m.args())).collect(java.util.stream.Collectors.toList());
                DexField user = unique(modelFields.stream()
                        .filter(f -> f.type().equals("Landroid/os/UserHandle;"))
                        .collect(java.util.stream.Collectors.toList()));
                DexField type = unique(modelFields.stream().filter(f -> f.type().equals("I"))
                        .collect(java.util.stream.Collectors.toList()));
                if (intent != null && user != null && type != null) {
                    out.menuItemTypes.add(type);
                }
            }
        }

        private String[] splitTypes(String descriptor) {
            List<String> result = new ArrayList<>();
            for (int i = 0; i < descriptor.length();) {
                int start = i;
                while (descriptor.charAt(i) == '[') i++;
                if (descriptor.charAt(i) == 'L') i = descriptor.indexOf(';', i) + 1;
                else i++;
                result.add(descriptor.substring(start, i));
            }
            return result.toArray(new String[0]);
        }

        void collect(Accumulator out) {
            Map<String, Definition> byName = new HashMap<>();
            for (Definition def : definitions) byName.put(def.owner(), def);
            Set<String> candidates = new HashSet<>();
            for (Definition def : definitions) {
                collectIconMenu(def, out);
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
                                && has(calls(body), RESOURCES, "getString"))
                            out.caches.add(new Cache(def.owner(), m.name()));
                    }
                }
            }
            collectIconMenuDrag(out, byName);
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
                if (normalizes) {
                    out.wrappers.addAll(createdAndDrawn);
                    out.iconFactories.add(def.owner());
                }
            }

            collectNotificationDot(out, byName);
            collectRenderers(out, byName);
            collectFolder(out, byName);
            collectWallpaper(out);
            collectItemType(out, byName);
        }

        private void collectIconMenuDrag(Accumulator out, Map<String, Definition> byName) {
            String workspace = "Lcom/android/launcher3/Workspace;";
            String popup = "Lcom/android/launcher3/popup/PopupContainerWithArrow;";
            Definition popupClass = byName.get(popup);
            if (popupClass != null) {
                List<String> conditions = new ArrayList<>();
                List<String> options = new ArrayList<>();
                for (Body body : popupClass.bodies()) {
                    Method method = body.method();
                    if (method.name().equals("createPreDragCondition")
                            && (method.args().isEmpty() || method.args().equals("Z"))
                            && method.result().startsWith("L")) conditions.add(method.result());
                    if (method.name().equals("onDragStart") && method.result().equals("V")) {
                        String[] args = splitTypes(method.args());
                        if (args.length == 2 && args[1].startsWith("L")) options.add(args[1]);
                    }
                }
                String condition = unique(conditions);
                String option = unique(options);
                if (condition != null && option != null && byName.containsKey(option)) {
                    Definition optionsClass = byName.get(option);
                    List<DexField> fields = optionsClass.fields().stream()
                            .filter(field -> field.type().equals(condition))
                            .collect(java.util.stream.Collectors.toList());
                    if (fields.size() <= 1) out.popupDrags.add(new PopupDrag(option, unique(fields)));
                }
            }

            for (Definition def : definitions) {
                for (Body body : def.bodies()) {
                    Method method = body.method();
                    if (!method.args().startsWith(VIEW) || !method.result().equals("V")) continue;
                    String[] args = splitTypes(method.args());
                    if (args.length != 4 || !args[0].equals(VIEW) || !args[1].startsWith("L")
                            || !args[2].startsWith("L") || !args[3].startsWith("L")) continue;
                    boolean startsWorkspaceDrag = calls(body).stream().anyMatch(call ->
                            call.owner().equals(workspace) && call.name().equals("startDrag")
                                    && call.result().equals("V") && call.args().endsWith(args[3]));
                    if (startsWorkspaceDrag) {
                        out.dragEntries.add(new WorkspaceDrag(method, args[1], args[2], args[3]));
                    }
                }
            }
        }

        private void collectNotificationDot(Accumulator out, Map<String, Definition> byName) {
            Definition bubble = byName.get(BUBBLE);
            if (bubble == null) return;
            for (Body dispatch : bubble.bodies()) {
                if (!dispatch.method().args().equals(CANVAS) || !dispatch.method().result().equals("V")
                        || !has(calls(dispatch), BUBBLE, "getIconBounds")) continue;
                List<DexField> dispatchFields = fieldRefs(dispatch);
                for (Method draw : calls(dispatch)) {
                    if (!draw.args().startsWith(CANVAS) || !draw.result().equals("V")) continue;
                    String params = draw.args().substring(CANVAS.length());
                    if (!params.matches("L[^;]+;")) continue;
                    Definition renderer = byName.get(draw.owner());
                    if (renderer == null || dispatchFields.stream().noneMatch(f ->
                            f.owner().equals(BUBBLE) && f.type().equals(draw.owner()))) continue;
                    Body body = renderer.bodies().stream().filter(b -> b.method().equals(draw))
                            .findFirst().orElse(null);
                    if (body == null || !has(calls(body), CANVAS, "drawCircle")
                            || !has(calls(body), CANVAS, "scale")) continue;

                    List<DexField> fields = fieldRefs(body);
                    DexField bounds = referencedField(fields, params, RECT);
                    DexField scale = referencedField(fields, params, "F");
                    DexField color = referencedField(fields, params, "I");
                    List<DexField> positions = fields.stream()
                            .filter(f -> f.owner().equals(draw.owner()) && f.type().equals("[F"))
                            .distinct().collect(java.util.stream.Collectors.toList());
                    if (bounds == null || scale == null || color == null || positions.isEmpty()
                            || positions.size() > 2) continue;
                    for (Body update : bubble.bodies()) {
                        if (!has(calls(update), "Landroid/widget/TextView;", "setContentDescription")
                                && !has(calls(update), VIEW, "setContentDescription")
                                && !has(calls(update), BUBBLE, "setContentDescription")) continue;
                        List<DexField> updateFields = fieldRefs(update);
                        for (Method count : calls(update)) {
                            if (!count.args().isEmpty() || !count.result().equals("I")
                                    || !byName.containsKey(count.owner())) continue;
                            DexField info = referencedField(updateFields, BUBBLE, count.owner());
                            if (info == null || !isDotCount(byName.get(count.owner()), count)) continue;
                            out.notificationDots.add(new NotificationDot(dispatch.method().name(),
                                    info.name(), count.name(), draw, bounds, scale, color, positions));
                            collectFolderDot(out, byName, draw);
                        }
                    }
                }
            }
        }

        private void collectFolderDot(Accumulator out, Map<String, Definition> byName, Method draw) {
            Definition folder = byName.get(FOLDER_ICON);
            if (folder == null) return;
            for (Body dispatch : folder.bodies()) {
                if (!dispatch.method().args().equals(CANVAS) || !calls(dispatch).contains(draw)) continue;
                List<DexField> fields = fieldRefs(dispatch);
                for (Method call : calls(dispatch)) {
                    if (!call.args().isEmpty() || !call.result().equals("Z")) continue;
                    Definition info = byName.get(call.owner());
                    DexField state = referencedField(fields, FOLDER_ICON, call.owner());
                    if (state == null || info == null) continue;
                    for (Body predicate : info.bodies()) {
                        if (!predicate.method().equals(call)) continue;
                        DexField count = referencedField(fieldRefs(predicate), info.owner(), "I");
                        if (count != null) out.folderDots.add(new FolderDot(
                                dispatch.method().name(), state.name(), count.name()));
                    }
                }
            }
        }

        private boolean isDotCount(Definition info, Method count) {
            for (Body body : info.bodies()) {
                if (!body.method().equals(count)) continue;
                return referencedField(fieldRefs(body), info.owner(), "I") != null
                        && (count.name().equals("getNotificationCount")
                            || has(calls(body), "Ljava/lang/Math;", "min"));
            }
            return false;
        }

        private DexField referencedField(List<DexField> fields, String owner, String type) {
            return unique(fields.stream().filter(f -> f.owner().equals(owner) && f.type().equals(type))
                    .collect(java.util.stream.Collectors.toList()));
        }

        private void collectRenderers(Accumulator out, Map<String, Definition> byName) {
            Definition bubble = byName.get(BUBBLE);
            if (bubble == null) return;
            String primary = null;
            for (Body body : bubble.bodies()) {
                Method m = body.method();
                if ("getIcon".equals(m.name()) && m.args().isEmpty()
                        && m.result().startsWith("L")) {
                    if (primary != null && !primary.equals(m.result())) return;
                    primary = m.result();
                }
            }
            if (primary == null || !byName.containsKey(primary)) return;
            String paint = uniqueField(byName.get(primary), PAINT);
            for (Definition def : definitions) {
                if (!inherits(def.owner(), primary, byName)) continue;
                for (Body body : def.bodies()) {
                    Method m = body.method();
                    if ((CANVAS + RECT).equals(m.args()) && "V".equals(m.result())) {
                        out.renderers.add(new Renderer(binary(def.owner()), m.name(),
                                def.owner().equals(primary) ? paint : null,
                                def.owner().equals(primary)));
                    }
                }
            }
        }

        private void collectFolder(Accumulator out, Map<String, Definition> byName) {
            Definition icon = byName.get(FOLDER_ICON);
            if (icon == null) return;
            String background = null;
            for (Body body : icon.bodies()) {
                Method m = body.method();
                if ("getFolderBackground".equals(m.name()) && m.args().isEmpty()
                        && m.result().startsWith("L")) background = m.result();
            }
            Definition def = byName.get(background);
            if (def == null) return;
            for (Body body : def.bodies()) {
                Method m = body.method();
                if (!CANVAS.equals(m.args()) || !"V".equals(m.result())) continue;
                Set<Method> methodCalls = calls(body);
                if (!has(methodCalls, PATH, "cubicTo") || !has(methodCalls, CANVAS, "clipPath")) continue;
                List<DexField> ints = new ArrayList<>();
                for (DexField field : fieldRefs(body)) {
                    if (def.owner().equals(field.owner()) && "I".equals(field.type())
                            && !ints.contains(field)) ints.add(field);
                }
                List<Method> extents = new ArrayList<>();
                for (Method call : methodCalls) {
                    if (def.owner().equals(call.owner()) && call.args().isEmpty()
                            && "I".equals(call.result())) extents.add(call);
                }
                String view = uniqueField(def, VIEW);
                Method extent = unique(extents);
                if (ints.size() < 3 || extent == null || view == null) continue;
                Body extentBody = null;
                for (Body candidate : def.bodies()) {
                    if (candidate.method().equals(extent)) extentBody = candidate;
                }
                if (extentBody == null) continue;
                List<DexField> scales = new ArrayList<>();
                for (DexField field : fieldRefs(extentBody)) {
                    if (def.owner().equals(field.owner()) && "F".equals(field.type())
                            && !scales.contains(field)) scales.add(field);
                }
                DexField scale = unique(scales);
                if (scale == null) continue;
                Method setup = unique(def.bodies().stream().filter(b -> {
                    Method candidate = b.method();
                    if (!candidate.args().startsWith("Landroid/content/Context;")
                            || !candidate.args().endsWith(VIEW + "II") || !candidate.result().equals("V")) return false;
                    List<DexField> writes = fieldRefs(b);
                    return writes.containsAll(ints.subList(0, 3));
                }).map(Body::method).collect(java.util.stream.Collectors.toList()));
                // The native path is built from top, left and the unscaled side in that order.
                out.folders.add(new Folder(binary(def.owner()), m.name(),
                        ints.get(2).name(), ints.get(1).name(), ints.get(0).name(),
                        view, scale.name(), setup));
            }
        }

        private void collectWallpaper(Accumulator out) {
            for (Definition def : definitions) {
                boolean owner = false;
                boolean root = false;
                for (DexField field : def.fields()) {
                    owner |= "$this_needLoadK12OrPreK12Period".equals(field.name())
                            && LAUNCHER_ACTIVITY.equals(field.type());
                    root |= "$rootView".equals(field.name()) && VIEW.equals(field.type());
                }
                if (!owner) continue;
                boolean coroutine = false;
                for (Body body : def.bodies()) {
                    Method m = body.method();
                    coroutine |= "invokeSuspend".equals(m.name())
                            && "Ljava/lang/Object;".equals(m.args())
                            && "Ljava/lang/Object;".equals(m.result());
                }
                if (!coroutine) continue;
                if (root) out.wallpaperCallers.add(def.owner());
                else out.wallpaperSnapshots.add(def.owner());
            }
        }

        private void collectItemType(Accumulator out, Map<String, Definition> byName) {
            List<DexField> matches = new ArrayList<>();
            for (Definition def : definitions) {
                for (Body body : def.bodies()) {
                    List<Token> tokens = tokens(body);
                    for (int i = 0; i < tokens.size(); i++) {
                        if (!"itemType".equals(tokens.get(i).string())) continue;
                        for (int j = i - 1; j >= 0 && tokens.get(i).offset() - tokens.get(j).offset() <= 12; j--) {
                            DexField field = tokens.get(j).field();
                            if (field == null || !"I".equals(field.type())) continue;
                            Definition owner = byName.get(field.owner());
                            if (owner != null && hasField(owner, COMPONENT) && hasField(owner, USER)) {
                                matches.add(field);
                            }
                            break;
                        }
                    }
                }
            }
            DexField item = unique(matches);
            if (item != null) out.itemTypes.add(item);
        }

        private static boolean hasField(Definition def, String type) {
            for (DexField field : def.fields()) if (type.equals(field.type())) return true;
            return false;
        }

        private static String uniqueField(Definition def, String type) {
            String result = null;
            for (DexField field : def.fields()) {
                if (!type.equals(field.type())) continue;
                if (result != null) return null;
                result = field.name();
            }
            return result;
        }

        private static boolean inherits(String owner, String parent, Map<String, Definition> byName) {
            String current = owner;
            for (int depth = 0; depth < 32; depth++) {
                if (parent.equals(current)) return true;
                Definition def = byName.get(current);
                if (def == null || def.parent().isEmpty() || def.parent().equals(current)) return false;
                current = def.parent();
            }
            return false;
        }

        static boolean has(Set<Method> calls, String owner, String name) {
            for (Method m : calls) if (owner.equals(m.owner()) && name.equals(m.name())) return true;
            return false;
        }

        Set<Method> calls(Body body) {
            Set<Method> out = new HashSet<>();
            scan(body, out, null, null, null);
            return out;
        }
        List<DexField> fieldRefs(Body body) {
            List<DexField> out = new ArrayList<>();
            scan(body, null, out, null, null);
            return out;
        }
        List<Token> tokens(Body body) {
            List<Token> out = new ArrayList<>();
            scan(body, null, null, null, out);
            return out;
        }
        boolean usesString(Body body, String s) { return scan(body, null, null, s, null); }

        boolean scan(Body body, Set<Method> calls, List<DexField> fieldRefs,
                     String needle, List<Token> tokens) {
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
                DexField field = null;
                if (op >= 0x52 && op <= 0x6d) {
                    field = fields[h(p + 2)];
                    if (fieldRefs != null) fieldRefs.add(field);
                }
                String value = null;
                if (op == 0x1a || op == 0x1b)
                    value = strings[op == 0x1a ? h(p + 2) : u(p + 2)];
                if (tokens != null && (field != null || value != null))
                    tokens.add(new Token(i, value, field));
                if (needle != null && needle.equals(value)) return true;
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
