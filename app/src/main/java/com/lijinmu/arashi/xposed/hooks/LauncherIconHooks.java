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
    private static final java.util.Map<Drawable, Artwork> ARTWORK = new java.util.WeakHashMap<>();
    private static final class Artwork {
        final android.content.ComponentName component;
        final android.os.UserHandle user;
        final Bitmap bitmap;
        final int generation;
        final IosIconDrawable icon;
        Artwork(android.content.ComponentName component, android.os.UserHandle user, Bitmap bitmap, Drawable source) {
            this.component = component;
            this.user = user;
            this.bitmap = bitmap;
            this.generation = bitmap.getGenerationId();
            this.icon = new IosIconDrawable(source, null);
        }
    }
    private static final java.util.Map<Object, Float> CARD_RADII = new java.util.WeakHashMap<>();
    private static final ThreadLocal<Boolean> STYLING = new ThreadLocal<>();
    private static final String DOCK = "com.zuoyebang.iot.pad.launcher.mysubject.presentation.view.dock.DockView";
    private static final String PRESET = "com.zuoyebang.iot.pad.launcher.preset.view.PresetAppAdaptiveView";
    private LauncherIconHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        hookLauncher(module, loader, false);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader, boolean launcher3) {
        for (String name : new String[]{"setImageDrawable", "setImageBitmap", "setImageResource"}) {
            try {
                Class<?> arg = name.equals("setImageDrawable") ? Drawable.class
                        : name.equals("setImageBitmap") ? Bitmap.class : int.class;
                Method method = ImageView.class.getDeclaredMethod(name, arg);
                module.hook(method).intercept(chain -> {
                    Object result = chain.proceed();
                    if (Boolean.TRUE.equals(STYLING.get()) || !ConfigManager.isEnabledCached(HookConfig.KEY_IOS_SYSTEM_ICON_MASK)) return result;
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
                        if (ConfigManager.isEnabledCached(HookConfig.KEY_IOS_SYSTEM_ICON_MASK)) {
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
        for (String renderer : new String[] {
                "g8.v", "g8.p0", "g8.o", "g8.m0", // launcher14 7.10.2
                "b8.x", "b8.a1", "b8.p", "b8.x0", // launcher14 9.1.2
                "d8.q" // older launcher3
        }) try {
            Class<?> fastIcon = Class.forName(renderer, false, loader);
            if (!Drawable.class.isAssignableFrom(fastIcon)) continue;
            Method draw = Reflect.findMethodExact(fastIcon, "a", Canvas.class, Rect.class);
            if (draw == null) continue;
            module.hook(draw).intercept(chain -> {
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_IOS_SYSTEM_ICON_MASK)) return chain.proceed();
                Rect bounds = (Rect) chain.getArg(1);
                if (bounds.isEmpty()) return chain.proceed();
                Canvas canvas = (Canvas) chain.getArg(0);
                // A flattened icon already has the vendor mask baked in. An
                // outer clip cannot recover those pixels. Resolve ONLY the exact
                // currently bound activity, and expire with the native artwork.
                Drawable target = (Drawable) chain.getThisObject();
                String type = target.getClass().getName();
                if (type.equals("g8.v") || type.equals("b8.x") || type.equals("d8.q")) {
                    try {
                        Artwork artwork = currentArtwork(target);
                        if (artwork != null) {
                            artwork.icon.setBounds(bounds);
                            android.graphics.Paint paint = (android.graphics.Paint) field(target, "a");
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
            // Other sampled launcher versions use a different class name.
        } catch (Throwable error) { Log.w("[Arashi-Icons]", "Launcher icon renderer unavailable: " + renderer, error); }
        LauncherIconDetailsHooks.hookLauncher(module, loader, launcher3);
        Log.i("[Arashi-Icons]", "Launcher icon hooks registered");
    }

    private static Artwork currentArtwork(Drawable target) throws Exception {
        Object callback = target.getCallback();
        if (!(callback instanceof View)) return null;
        View view = (View) callback;
        Object tag = view.getTag();
        android.content.ComponentName component = null;
        android.os.UserHandle user = android.os.Process.myUserHandle();
        if (tag != null) {
            for (Class<?> type = tag.getClass(); type != null; type = type.getSuperclass()) {
                for (Field member : type.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(member.getModifiers())) continue;
                    if (member.getType() == android.content.Intent.class) {
                        member.setAccessible(true);
                        android.content.Intent intent = (android.content.Intent) member.get(tag);
                        if (intent != null && intent.getComponent() != null) component = intent.getComponent();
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
        if (component == null) return null;
        Bitmap bitmap = (Bitmap) field(target, "b");
        if (bitmap == null) return null;
        synchronized (ARTWORK) {
            Artwork previous = ARTWORK.get(target);
            if (previous != null && previous.component.equals(component) && previous.user.equals(user)
                    && previous.bitmap == bitmap && previous.generation == bitmap.getGenerationId()) return previous;
            // LauncherApps resolves the enabled activity/alias for the item's user.
            // Never fall back to ApplicationInfo's default icon or another alias.
            android.content.pm.LauncherApps apps = view.getContext().getSystemService(android.content.pm.LauncherApps.class);
            android.content.pm.LauncherActivityInfo activity = apps == null ? null : apps.resolveActivity(
                    new android.content.Intent().setComponent(component), user);
            if (activity == null || !component.equals(activity.getComponentName())) {
                ARTWORK.remove(target);
                return null;
            }
            Artwork fresh = new Artwork(component, user, bitmap, activity.getIcon(0));
            ARTWORK.put(target, fresh);
            return fresh;
        }
    }

    private static void styleImage(ImageView image) throws Exception {
        Drawable drawable = image.getDrawable();
        if (drawable == null) return;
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
