package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewParent;
import android.widget.ImageView;
import android.util.Log;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class LauncherIconHooks {
    private static final java.util.Map<Bitmap, Bitmap> RAW_SHORTCUTS = new java.util.WeakHashMap<>();
    private static final java.util.Map<Drawable, Binding> BINDINGS = new java.util.WeakHashMap<>();
    private static final class Binding {
        final android.content.Context context;
        final Object item;
        Binding(android.content.Context context, Object item) {
            android.content.Context app = context.getApplicationContext();
            this.context = app == null ? context : app; this.item = item;
        }
    }
    static void bind(Drawable drawable, android.content.Context context, Object item) {
        synchronized (BINDINGS) { BINDINGS.put(drawable, new Binding(context, item)); }
    }
    static IosIconDrawable styled(Drawable drawable) throws Exception {
        Artwork artwork = currentArtwork(drawable);
        return artwork == null ? null : artwork.icon;
    }
    private static final java.util.Map<Drawable, Artwork> ARTWORK = new java.util.WeakHashMap<>();
    private static final class Artwork {
        final android.content.ComponentName component;
        final android.os.UserHandle user;
        final Bitmap bitmap;
        final String shortcut;
        final int generation;
        final IosIconDrawable icon;
        final Drawable source;
        Artwork(android.content.ComponentName component, android.os.UserHandle user, Bitmap bitmap, String shortcut, Drawable source) {
            this.component = component;
            this.user = user;
            this.bitmap = bitmap;
            this.shortcut = shortcut;
            this.generation = bitmap.getGenerationId();
            this.icon = new IosIconDrawable(source, null);
            this.source = source;
        }
    }

    static Drawable unbadgedShortcut(Drawable drawable) throws Exception {
        Binding binding;
        synchronized (BINDINGS) { binding = BINDINGS.get(drawable); }
        if (binding == null || itemType(binding.item) != 6) return null;
        Artwork artwork = currentArtwork(drawable);
        return artwork == null || artwork.shortcut == null ? null : artwork.source;
    }
    private static final java.util.Map<Object, Float> CARD_RADII = new java.util.WeakHashMap<>();
    private static final ThreadLocal<Boolean> STYLING = new ThreadLocal<>();
    private static final String DOCK = "com.zuoyebang.iot.pad.launcher.mysubject.presentation.view.dock.DockView";
    private static final String PRESET = "com.zuoyebang.iot.pad.launcher.preset.view.PresetAppAdaptiveView";
    private LauncherIconHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        hookLauncher(module, loader, null, false);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader, boolean launcher3) {
        hookLauncher(module, loader, null, launcher3);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader,
                                    Object info, boolean launcher3) {
        LauncherMaskLocator.Features features = null;
        try {
            features = LauncherDexFeatures.find(info);
            LauncherItemInfo.configure(features, loader);
        } catch (Throwable error) {
            Log.w("[Arashi-Icons]", "Launcher icon pipeline lookup unavailable", error);
        }
        for (String name : new String[]{"setImageDrawable", "setImageBitmap", "setImageResource"}) {
            try {
                Class<?> arg = name.equals("setImageDrawable") ? Drawable.class
                        : name.equals("setImageBitmap") ? Bitmap.class : int.class;
                Method method = ImageView.class.getDeclaredMethod(name, arg);
                module.hook(method).intercept(chain -> {
                    Object result = chain.proceed();
                    if (Boolean.TRUE.equals(STYLING.get()) || !ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) return result;
                    ImageView image = (ImageView) chain.getThisObject();
                    try {
                        STYLING.set(true);
                        styleImage(image);
                    } catch (Throwable error) {
                        Log.w("[Arashi-Icons]", "Unable to style launcher icon", error);
                    } finally { STYLING.remove(); }
                    return result;
                });
            } catch (Throwable error) { Log.w("[Arashi-Icons]", "Image hook unavailable: " + name, error); }
        }
        try {
            // Image loading can finish before the asynchronous settings read.
            // Recheck at draw time so already-loaded icons also adopt the switch.
            Method onDraw = ImageView.class.getDeclaredMethod("onDraw", Canvas.class);
            module.hook(onDraw).intercept(chain -> {
                ImageView image = (ImageView) chain.getThisObject();
                if (!Boolean.TRUE.equals(STYLING.get())) {
                    try {
                        STYLING.set(true);
                        if (ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) {
                            styleImage(image);
                        } else if (image.getDrawable() instanceof IosIconDrawable) {
                            restoreCardRadius(image);
                            image.setImageDrawable(((IosIconDrawable) image.getDrawable()).original());
                        }
                    } catch (Exception error) {
                        Log.w("[Arashi-Icons]", "Unable to refresh displayed icon", error);
                    } finally { STYLING.remove(); }
                }
                return chain.proceed();
            });
        } catch (Throwable error) { Log.w("[Arashi-Icons]", "Image refresh hook unavailable", error); }
        // Use the launcher's current renderer. Re-fetching ApplicationInfo icons
        // here discards activity aliases, live clocks, themed icons and updates.
        if (features != null) for (LauncherMaskLocator.Renderer renderer : features.renderers()) try {
            Class<?> fastIcon = Class.forName(renderer.owner(), false, loader);
            if (!Drawable.class.isAssignableFrom(fastIcon)) continue;
            Method draw = Reflect.findMethodExact(fastIcon, renderer.drawMethod(), Canvas.class, Rect.class);
            if (draw == null) continue;
            module.hook(draw).intercept(chain -> {
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) return chain.proceed();
                Rect bounds = (Rect) chain.getArg(1);
                if (bounds.isEmpty()) return chain.proceed();
                Canvas canvas = (Canvas) chain.getArg(0);
                // A flattened icon already has the vendor mask baked in. An
                // outer clip cannot recover those pixels. Resolve ONLY the exact
                // currently bound activity, and expire with the native artwork.
                Drawable target = (Drawable) chain.getThisObject();
                if (renderer.primary()) {
                    try {
                        Artwork artwork = currentArtwork(target);
                        if (artwork != null) {
                            artwork.icon.setBounds(bounds);
                            android.graphics.Paint paint = (android.graphics.Paint) field(target, renderer.paintField());
                            int layer = canvas.saveLayer(new android.graphics.RectF(bounds), paint);
                            try { artwork.icon.draw(canvas); }
                            finally { canvas.restoreToCount(layer); }
                            return null;
                        }
                    } catch (Exception error) {
                        Log.w("[Arashi-Icons]", "Current activity artwork unavailable; keeping native icon", error);
                    }
                }
                int save = canvas.save();
                try {
                    canvas.clipPath(IosIconDrawable.maskFor(new android.graphics.RectF(bounds)));
                    return chain.proceed();
                } finally { canvas.restoreToCount(save); }
            });
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable error) { Log.w("[Arashi-Icons]", "Launcher icon renderer unavailable: " + renderer, error); }
        LauncherIconDetailsHooks.hookLauncher(module, loader, launcher3);
        hookUninstallIcons(module, loader);
        hookDragIcons(module, loader);
        hookArtworkFactory(module, loader, features);
        Log.i("[Arashi-Icons]", "Launcher icon hooks registered");
    }

    private static Artwork currentArtwork(Drawable target) throws Exception {
        Object callback = target.getCallback();
        Binding binding;
        synchronized (BINDINGS) { binding = BINDINGS.get(target); }
        if (binding == null && !(callback instanceof View)) return null;
        android.content.Context context = binding != null ? binding.context : ((View) callback).getContext();
        Object tag = binding != null ? binding.item : ((View) callback).getTag();
        String shortcut = null;
        if (tag instanceof android.content.Intent) {
            shortcut = ((android.content.Intent) tag).getStringExtra("shortcut_id");
        }
        android.content.ComponentName component = null;
        android.os.UserHandle user = android.os.Process.myUserHandle();
        if (tag instanceof android.content.Intent) component = ((android.content.Intent) tag).getComponent();
        if (tag != null && !(tag instanceof android.content.Intent)) {
            for (Class<?> type = tag.getClass(); type != null; type = type.getSuperclass()) {
                for (Field member : type.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(member.getModifiers())) continue;
                    if (member.getType() == android.content.Intent.class) {
                        member.setAccessible(true);
                        android.content.Intent intent = (android.content.Intent) member.get(tag);
                        if (intent != null) {
                            if (intent.getComponent() != null) component = intent.getComponent();
                            shortcut = intent.getStringExtra("shortcut_id");
                        }
                    } else if (member.getType() == android.content.ComponentName.class) {
                        member.setAccessible(true);
                        android.content.ComponentName value = (android.content.ComponentName) member.get(tag);
                        if (value != null) component = value;
                    } else if (member.getType() == android.os.UserHandle.class) {
                        member.setAccessible(true);
                        android.os.UserHandle value = (android.os.UserHandle) member.get(tag);
                        if (value != null) user = value;
                    }
                }
            }
        }
        if (component == null && itemType(tag) == 1) {
            component = new android.content.ComponentName(context.getPackageName(), "ArashiLegacyShortcut");
        }
        if (component == null) return null;
        Drawable base = target;
        while (base instanceof android.graphics.drawable.DrawableWrapper) {
            base = ((android.graphics.drawable.DrawableWrapper) base).getDrawable();
        }
        Bitmap bitmap = base instanceof android.graphics.drawable.BitmapDrawable
                ? ((android.graphics.drawable.BitmapDrawable) base).getBitmap() : (Bitmap) bitmapField(base);
        if (bitmap == null) return null;
        synchronized (ARTWORK) {
            Artwork previous = ARTWORK.get(target);
            if (previous != null && previous.component.equals(component) && previous.user.equals(user)
                    && java.util.Objects.equals(previous.shortcut, shortcut)
                    && previous.bitmap == bitmap && previous.generation == bitmap.getGenerationId()) return previous;
            // LauncherApps resolves the enabled activity/alias for the item's user.
            // Never fall back to ApplicationInfo's default icon or another alias.
            android.content.pm.LauncherApps apps = context.getSystemService(android.content.pm.LauncherApps.class);
            Drawable source = null;
            if (shortcut != null && apps != null) {
                android.content.pm.LauncherApps.ShortcutQuery query = new android.content.pm.LauncherApps.ShortcutQuery()
                        .setPackage(component.getPackageName()).setShortcutIds(java.util.Collections.singletonList(shortcut))
                        .setQueryFlags(1 | 2 | 8); // dynamic, pinned, manifest
                java.util.List<android.content.pm.ShortcutInfo> shortcuts = apps.getShortcuts(query, user);
                if (shortcuts != null) for (android.content.pm.ShortcutInfo info : shortcuts) {
                    if (shortcut.equals(info.getId())) { source = apps.getShortcutIconDrawable(info, 0); break; }
                }
                // A missing shortcut must never become its owning app's icon.
                if (source == null) { ARTWORK.remove(target); return null; }
            } else if (tag != null && !(tag instanceof android.content.Intent)
                    && itemType(tag) == 1) {
                Bitmap raw;
                synchronized (RAW_SHORTCUTS) { raw = RAW_SHORTCUTS.get(bitmap); }
                source = new android.graphics.drawable.BitmapDrawable(context.getResources(), raw == null ? bitmap : raw);
            } else {
                android.content.pm.LauncherActivityInfo activity = apps == null ? null : apps.resolveActivity(
                        new android.content.Intent().setComponent(component), user);
                if (activity == null || !component.equals(activity.getComponentName())) {
                    ARTWORK.remove(target); return null;
                }
                source = activity.getIcon(0);
            }
            Artwork fresh = new Artwork(component, user, bitmap, shortcut, source);
            ARTWORK.put(target, fresh);
            return fresh;
        }
    }

    private static int itemType(Object item) { return LauncherItemInfo.type(item); }

    private static void hookArtworkFactory(XposedModule module, ClassLoader loader,
                                           LauncherMaskLocator.Features features) {
        if (features == null || features.iconFactory() == null) return;
        try {
            Class<?> type = Class.forName(features.iconFactory(), false, loader);
            Method selected = null;
            for (Method method : type.getDeclaredMethods()) {
                Class<?>[] args = method.getParameterTypes();
                if (java.lang.reflect.Modifier.isStatic(method.getModifiers())
                        || args.length != 2 || args[0] != Drawable.class
                        || method.getReturnType() == void.class) continue;
                if (selected != null) return;
                selected = method;
            }
            if (selected != null) {
                Method method = selected;
                module.hook(method).intercept(chain -> {
                    Bitmap raw = null;
                    if (ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) {
                        Drawable source = (Drawable) chain.getArg(0);
                        if (source != null) {
                            int width = source.getIntrinsicWidth(), height = source.getIntrinsicHeight();
                            if (width > 0 && height > 0 && width <= 1024 && height <= 1024) {
                                raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                                Rect old = new Rect(source.getBounds());
                                Drawable.Callback callback = source.getCallback();
                                try {
                                    IosIconDrawable mask = new IosIconDrawable(source, null);
                                    mask.setBounds(new Rect(0, 0, width, height)); mask.draw(new Canvas(raw));
                                } finally { source.setBounds(old); source.setCallback(callback); }
                            }
                        }
                    }
                    Object result = chain.proceed();
                    if (raw != null && result != null) {
                        Object bitmap = bitmapField(result);
                        if (bitmap instanceof Bitmap) synchronized (RAW_SHORTCUTS) { RAW_SHORTCUTS.put((Bitmap) bitmap, raw); }
                    }
                    return result;
                });
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Exception error) { Log.w("[Arashi-Icons]", "Raw shortcut artwork capture unavailable", error); }
    }

    private static Object bitmapField(Object result) throws IllegalAccessException {
        Field candidate = null;
        for (Class<?> type = result.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || field.getType() != Bitmap.class) continue;
                field.setAccessible(true);
                if (candidate != null) return null;
                candidate = field;
            }
        }
        return candidate == null ? null : candidate.get(result);
    }

    private static void hookDragIcons(XposedModule module, ClassLoader loader) {
        try {
            Class<?> type = Class.forName("com.android.launcher3.dragndrop.DragView", false, loader);
            for (Method method : type.getDeclaredMethods()) {
                if (!method.getName().equals("setItemInfo") || method.getParameterCount() != 1) continue;
                module.hook(method).intercept(chain -> {
                    Object result = chain.proceed();
                    View drag = (View) chain.getThisObject();
                    Object content = field(drag, "mContent");
                    bindDragContent(content, drag.getContext(), chain.getArg(0));
                    return result;
                });
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Exception error) { Log.w("[Arashi-Icons]", "Drag artwork binding unavailable", error); }
    }

    private static void bindDragContent(Object content, android.content.Context context, Object item) {
        if (content instanceof ImageView) {
            Drawable icon = ((ImageView) content).getDrawable();
            if (icon != null) bind(icon, context, item);
        }
        if (content instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) content;
            for (int i = 0; i < group.getChildCount(); i++) bindDragContent(group.getChildAt(i), context, item);
        }
    }

    private static void hookUninstallIcons(XposedModule module, ClassLoader loader) {
        try {
            Class<?> type = Class.forName("com.android.launcher3.UninstallAppActivity", false, loader);
            Method create = type.getDeclaredMethod("onCreate", android.os.Bundle.class);
            module.hook(create).intercept(chain -> {
                Object result = chain.proceed();
                android.app.Activity activity = (android.app.Activity) chain.getThisObject();
                String pkg = activity.getIntent().getStringExtra("app_package_name");
                if (pkg != null) {
                    android.content.Intent launch = activity.getPackageManager().getLaunchIntentForPackage(pkg);
                    if (launch != null) bindUninstall(activity.getWindow().getDecorView(), activity, launch);
                }
                return result;
            });
        } catch (ClassNotFoundException ignored) {
        } catch (Exception error) { Log.w("[Arashi-Icons]", "Uninstall icon binding unavailable", error); }
    }

    private static void bindUninstall(View view, android.content.Context context, android.content.Intent launch) {
        if (view instanceof ImageView) {
            Drawable icon = ((ImageView) view).getDrawable();
            if (icon != null && isRoundedWrapper(icon)) bind(icon, context, launch);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) bindUninstall(group.getChildAt(i), context, launch);
        }
    }

    private static boolean isRoundedWrapper(Drawable icon) {
        Class<?> type = icon.getClass();
        if (type.getSuperclass() != android.graphics.drawable.DrawableWrapper.class) return false;
        try {
            type.getDeclaredConstructor(Drawable.class, float.class);
            boolean path = false, rect = false;
            for (Field field : type.getDeclaredFields()) {
                path |= field.getType() == android.graphics.Path.class;
                rect |= field.getType() == android.graphics.RectF.class;
            }
            return path && rect;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private static void styleImage(ImageView image) throws Exception {
        Drawable drawable = image.getDrawable();
        if (drawable == null) return;
        Binding binding;
        synchronized (BINDINGS) { binding = BINDINGS.get(drawable); }
        if (binding != null) {
            IosIconDrawable icon = styled(drawable);
            if (icon != null) {
                // Wrap the existing displayed object so switching off can restore it.
                IosIconDrawable replacement = new IosIconDrawable(drawable, null, icon.original());
                image.setImageDrawable(replacement);
            }
            return;
        }
        ViewParent parent = image.getParent();
        for (int depth = 0; parent instanceof View && depth < 8; depth++, parent = parent.getParent()) {
            String type = parent.getClass().getName();
            String identity = null;
            if (PRESET.equals(type)) {
                if (field(parent, "bgKousuanPk") != image) return;
                Object card = field(parent, "cardView");
                if (!CARD_RADII.containsKey(card)) {
                    CARD_RADII.put(card, ((Number) Reflect.callMethod(card, "getRadius")).floatValue());
                }
                if (((Number) Reflect.callMethod(card, "getRadius")).floatValue() != 0f) {
                    Reflect.callMethod(card, "setRadius", 0f);
                }
            } else if (DOCK.equals(type)) {
                if (field(parent, "imageView") != image) return;
                Object element = Reflect.callMethod(parent, "getDockElement");
                if (element != null) identity = (String) Reflect.callMethod(element, "getPackageName");
            } else continue;
            if (!(drawable instanceof IosIconDrawable)) {
                image.setImageDrawable(new IosIconDrawable(drawable, identity));
            }
            return;
        }
    }
    private static void restoreCardRadius(ImageView image) throws Exception {
        ViewParent parent = image.getParent();
        for (int depth = 0; parent instanceof View && depth < 8; depth++, parent = parent.getParent()) {
            if (!PRESET.equals(parent.getClass().getName())) continue;
            Object card = field(parent, "cardView");
            Float radius = CARD_RADII.remove(card);
            if (radius != null) Reflect.callMethod(card, "setRadius", radius);
            return;
        }
    }

    static Object field(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }
}
