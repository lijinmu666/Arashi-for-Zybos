package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.util.Log;
import android.view.View;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import io.github.libxposed.api.XposedModule;

public final class LauncherNotificationCountHooks {
    private static final String TAG = "[Arashi-LauncherNotificationCount]";
    private static final String PREFIX = "com.android.launcher3.";

    private LauncherNotificationCountHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader, Object appInfo) {
        try {
            var features = LauncherDexFeatures.find(appInfo);
            if (features == null || features.notificationDot() == null) {
                Log.i(TAG, "No unique notification dot renderer; keeping original dots");
                return;
            }
            install(module, loader, features.notificationDot(), features.folderDot());
        } catch (java.io.IOException | ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "Notification badge hook unavailable", e);
        }
    }

    private static void install(XposedModule module, ClassLoader loader, LauncherMaskLocator.NotificationDot dot, LauncherMaskLocator.FolderDot folderDot)
            throws ReflectiveOperationException {
        Class<?> bubble = loader.loadClass(PREFIX + "BubbleTextView");
        Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
        Class<?> hotseat = loader.loadClass(PREFIX + "Hotseat");
        Class<?> folderPage = loader.loadClass(PREFIX + "folder.FolderPagedView");
        Class<?> renderer = loader.loadClass(LauncherMaskLocator.binary(dot.draw().owner()));
        Class<?> params = loader.loadClass(LauncherMaskLocator.binary(dot.bounds().owner()));
        Method dispatch = method(bubble, dot.dispatch(), void.class, Canvas.class);
        Method draw = method(renderer, dot.draw().name(), void.class, Canvas.class, params);
        Field info = field(bubble, dot.infoField());
        Method count = method(info.getType(), dot.countMethod(), int.class);
        Field bounds = field(params, dot.bounds().name());
        Field scale = field(params, dot.scale().name());
        Field color = field(params, dot.color().name());
        Field[] positions = new Field[dot.positions().size()];
        for (int i = 0; i < positions.length; i++) {
            positions[i] = field(renderer, dot.positions().get(i).name());
        }

        ThreadLocal<BadgeOwner> drawingIcon = new ThreadLocal<>();
        ThreadLocal<BadgePaint> paint = ThreadLocal.withInitial(BadgePaint::new);
        module.hook(draw).intercept(chain -> {
            BadgeOwner owner = drawingIcon.get();
            try {
                if (owner != null) {
                    Object args = chain.getArg(1);
                    int number = owner.count();
                    if (args != null && number > 0) {
                        Rect iconBounds = (Rect) bounds.get(args);
                        float animation = scale.getFloat(args);
                        float[] right = null;
                        for (Field position : positions) {
                            float[] point = (float[]) position.get(chain.getThisObject());
                            if (point != null && point.length >= 2 && point[0] >= 0.5f && point[0] <= 1f
                                    && point[1] >= 0f && point[1] <= 1f
                                    && (right == null || point[0] > right[0])) right = point;
                        }
                        if (iconBounds != null && !iconBounds.isEmpty() && animation > 0 && right != null
                                && paint.get().draw((Canvas) chain.getArg(0), iconBounds, right, animation,
                                        owner.folder() ? 1f : LauncherIconSizeHooks.scaleFor(
                                                owner.view(), iconBounds, folderPage), color.getInt(args), number)) {
                            return null;
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Using original dot after badge draw failed", error);
            }
            return chain.proceed();
        });
        hookDispatch(module, dispatch, drawingIcon, workspace, hotseat, folderPage, false, view -> {
            Object state = info.get(view);
            return state == null ? 0 : (int) count.invoke(state);
        });
        keepDotVisible(module, bubble, workspace, hotseat, folderPage);
        deoptimizeDrawEntry(module, bubble, "onDraw");

        if (folderDot != null) {
            try {
                Class<?> folder = loader.loadClass(PREFIX + "folder.FolderIcon");
                Field folderInfo = field(folder, folderDot.infoField());
                Field folderCount = field(folderInfo.getType(), folderDot.countField());
                hookDispatch(module, method(folder, folderDot.dispatch(), void.class, Canvas.class),
                        drawingIcon, workspace, hotseat, folderPage, true, view -> {
                            Object state = folderInfo.get(view);
                            return state == null ? 0 : folderCount.getInt(state);
                        });
                keepDotVisible(module, folder, workspace, hotseat, folderPage);
                deoptimizeDrawEntry(module, folder, "dispatchDraw");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Log.w(TAG, "Folder count hook unavailable", error);
            }
        }
        Log.i(TAG, "Notification count renderer: " + renderer.getName());
    }

    private record BadgeOwner(View view, int count, boolean folder) {}

    private interface Counter {
        int count(View view) throws ReflectiveOperationException;
    }

    private static void hookDispatch(XposedModule module, Method dispatch, ThreadLocal<BadgeOwner> drawingIcon,
                                     Class<?> workspace, Class<?> hotseat, Class<?> folderPage,
                                     boolean folder, Counter counter) {
        module.hook(dispatch).intercept(chain -> {
            BadgeOwner prior = drawingIcon.get();
            drawingIcon.remove();
            try {
                if (ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_NOTIFICATION_COUNT)
                        && chain.getThisObject() instanceof View view
                        && LauncherIconSizeHooks.isWorkspaceIcon(view, workspace, hotseat, folderPage)) {
                    try {
                        int count = counter.count(view);
                        if (count > 0) drawingIcon.set(new BadgeOwner(view, count, folder));
                    } catch (ReflectiveOperationException | RuntimeException error) {
                        Log.w(TAG, "Keeping original notification dot", error);
                    }
                }
                return chain.proceed();
            } finally {
                if (prior == null) drawingIcon.remove();
                else drawingIcon.set(prior);
            }
        });
        module.deoptimize(dispatch);
    }

    private static void keepDotVisible(XposedModule module, Class<?> owner,
                                       Class<?> workspace, Class<?> hotseat, Class<?> folderPage) {
        Method setter;
        try {
            setter = method(owner, "setForceHideDot", void.class, boolean.class);
        } catch (NoSuchMethodException missing) {
            return;
        }
        module.hook(setter).intercept(chain -> {
            if (Boolean.TRUE.equals(chain.getArg(0))
                    && ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_NOTIFICATION_COUNT)
                    && chain.getThisObject() instanceof View view
                    && LauncherIconSizeHooks.isWorkspaceIcon(view, workspace, hotseat, folderPage)) {
                return chain.proceed(new Object[] { false });
            }
            return chain.proceed();
        });
    }

    private static void deoptimizeDrawEntry(XposedModule module, Class<?> owner, String name) {
        try {
            module.deoptimize(owner.getDeclaredMethod(name, Canvas.class));
        } catch (NoSuchMethodException ignored) {
            // The dispatch is still hooked on builds with a different draw entry.
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        if (Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException(name);
        field.setAccessible(true);
        return field;
    }

    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name, args);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers())) {
            throw new NoSuchMethodException(name);
        }
        method.setAccessible(true);
        return method;
    }

    // Geometry adapted from Lawnchair v12.1.0-alpha.3's Apache-2.0 DotRenderer
    // (AOSP copyright 2017, LawnchairLauncher/platform_frameworks_libs_systemui at 1498fe9).
    private static final class BadgePaint {
        private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect clip = new Rect();
        private final Rect glyph = new Rect();
        private final String[] labels = new String[100];

        BadgePaint() {
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            for (int i = 1; i < labels.length; i++) labels[i] = Integer.toString(i);
        }

        boolean draw(Canvas canvas, Rect icon, float[] position, float animation,
                     float iconScale, int color, int count) {
            if (!canvas.getClipBounds(clip)) return false;
            float diameter = Math.round(icon.width() * iconScale * 0.348f);
            if (diameter < 2 || clip.width() < diameter || clip.height() < diameter) return false;
            float radius = diameter / 2f;
            float x = icon.exactCenterX() + (position[0] - 0.5f) * icon.width() * iconScale;
            float y = icon.exactCenterY() + (position[1] - 0.5f) * icon.height() * iconScale;
            x = Math.max(clip.left + radius, Math.min(x, clip.right - radius));
            y = Math.max(clip.top + radius, Math.min(y, clip.bottom - radius));
            int save = canvas.save();
            try {
                canvas.translate(x, y);
                canvas.scale(animation, animation);
                circle.setColor(color);
                circle.setShadowLayer(diameter * 0.08f, 0, diameter * 0.04f, 0x58000000);
                canvas.drawCircle(0, 0, radius, circle);
                int opaqueColor = color | 0xFF000000;
                text.setColor(Color.luminance(opaqueColor) > 0.179f ? Color.BLACK : Color.WHITE);
                text.setTextSize(diameter * 0.65f);
                String label = labels[Math.min(count, 99)];
                text.getTextBounds(label, 0, label.length(), glyph);
                canvas.drawText(label, -glyph.exactCenterX(), -glyph.exactCenterY(), text);
                return true;
            } finally {
                canvas.restoreToCount(save);
            }
        }
    }
}
