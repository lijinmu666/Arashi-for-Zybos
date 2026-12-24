package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewParent;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import io.github.libxposed.api.XposedModule;

public final class LauncherIconSizeHooks {
    private static final String TAG = "[Arashi-LauncherIconSize]";
    private static final String PREFIX = "com.android.launcher3.";
    // AOSP Launcher3 device_profiles.xml, Tablet display option of the 6 x 5 grid.
    private static final float QUICKSTEP_TABLET_ICON_DP = 60f;

    private static volatile int activeSize;

    private LauncherIconSizeHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        if (!ConfigManager.isEnabled(HookConfig.KEY_LAUNCHER_ICON_SIZE)) return;
        boolean small = ConfigManager.isEnabled(HookConfig.KEY_LAUNCHER_ICON_SIZE_SMALL);
        try {
            Class<?> bubble = loader.loadClass(PREFIX + "BubbleTextView");
            Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
            Class<?> hotseat = loader.loadClass(PREFIX + "Hotseat");
            Class<?> folderPage = loader.loadClass(PREFIX + "folder.FolderPagedView");
            Method getIcon = bubble.getMethod("getIcon");
            Class<?> renderer = getIcon.getReturnType();
            if (!Drawable.class.isAssignableFrom(renderer) || renderer == Drawable.class) return;
            // The return type follows the launcher build even when the renderer is renamed.
            Method draw = renderer.getMethod("draw", Canvas.class);
            if (!Drawable.class.isAssignableFrom(draw.getDeclaringClass())
                    || draw.getDeclaringClass().getClassLoader() != bubble.getClassLoader()
                    || Modifier.isAbstract(draw.getModifiers()) || Modifier.isStatic(draw.getModifiers())) return;

            module.hook(draw).intercept(chain -> {
                Drawable icon = (Drawable) chain.getThisObject();
                if (!(icon.getCallback() instanceof View view) || !bubble.isInstance(view)
                        || !isWorkspaceIcon(view, workspace, hotseat, folderPage)) return chain.proceed();
                Rect bounds = icon.getBounds();
                float scale = scaleFor(view, bounds, folderPage);
                if (scale == 1f) return chain.proceed();
                Canvas canvas = (Canvas) chain.getArg(0);
                int save = canvas.save();
                try {
                    canvas.scale(scale, scale, bounds.exactCenterX(), bounds.exactCenterY());
                    return chain.proceed();
                } finally {
                    canvas.restoreToCount(save);
                }
            });
            activeSize = small ? 2 : 1;
            Log.i(TAG, "Workspace icon renderer: " + draw.getDeclaringClass().getName());
            hookHomeAnimation(module, loader, bubble, workspace, hotseat, folderPage, getIcon);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            Log.w(TAG, "Workspace icon drawing hook unavailable", error);
        }
    }

    private static void hookHomeAnimation(XposedModule module, ClassLoader loader, Class<?> bubble,
                                          Class<?> workspace, Class<?> hotseat, Class<?> folderPage,
                                          Method getIcon) throws ReflectiveOperationException {
        Class<?> floating = loader.loadClass(PREFIX + "views.FloatingIconView");
        Method boundsMethod = null;
        for (Method method : floating.getDeclaredMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (!method.getName().equals("getLocationBoundsForView")
                    || method.getReturnType() != void.class || !Modifier.isStatic(method.getModifiers())
                    || parameters.length != 5 || parameters[1] != View.class
                    || parameters[2] != boolean.class || parameters[3] != RectF.class
                    || parameters[4] != Rect.class) continue;
            if (boundsMethod != null) throw new NoSuchMethodException("Ambiguous floating icon bounds");
            boundsMethod = method;
        }
        if (boundsMethod == null) throw new NoSuchMethodException("Floating icon bounds");
        boundsMethod.setAccessible(true);
        module.hook(boundsMethod).intercept(chain -> {
            Object result = chain.proceed();
            if (!Boolean.FALSE.equals(chain.getArg(2))
                    || !(chain.getArg(1) instanceof View target)
                    || !isWorkspaceIcon(target, workspace, hotseat, folderPage)
                    || !(chain.getArg(3) instanceof RectF bounds) || bounds.isEmpty()) return result;
            try {
                View icon = target;
                if (!bubble.isInstance(icon)) {
                    Method getBubbleText = target.getClass().getMethod("getBubbleText");
                    Object child = getBubbleText.invoke(target);
                    if (!bubble.isInstance(child)) return result;
                    icon = (View) child;
                }
                if (getIcon.invoke(icon) instanceof Drawable drawable) {
                    float scale = scaleFor(icon, drawable.getBounds(), folderPage);
                    bounds.inset(bounds.width() * (1f - scale) / 2f,
                            bounds.height() * (1f - scale) / 2f);
                }
            } catch (ReflectiveOperationException | RuntimeException unavailable) {
                // A folder preview or an unrecognized wrapper keeps its native animation bounds.
            }
            return result;
        });
        Class<?> launcher = boundsMethod.getParameterTypes()[0];
        for (String name : new String[] { "getLocationBoundsForView", "matchPositionOf" }) {
            try {
                module.deoptimize(floating.getDeclaredMethod(name, launcher, View.class, boolean.class, RectF.class));
            } catch (NoSuchMethodException ignored) {
                // Some builds call the five-argument bounds method directly.
            }
        }
        Log.i(TAG, "Return-to-home animation uses workspace icon size");
    }

    static float scaleFor(View view, Rect bounds, Class<?> folderPage) {
        int size = activeSize;
        int originalPx = Math.max(bounds.width(), bounds.height());
        if (size == 0 || originalPx <= 0) return 1f;
        if (hasParent(view, folderPage)) return folderScale();
        float smallPx = QUICKSTEP_TABLET_ICON_DP * view.getResources().getDisplayMetrics().density;
        return (size == 2 ? smallPx : (originalPx + smallPx) / 2f) / originalPx;
    }

    static float folderScale() {
        return activeSize == 2 ? 0.82f : activeSize == 1 ? 0.91f : 1f;
    }

    private static boolean hasParent(View view, Class<?> type) {
        for (ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (type.isInstance(parent)) return true;
        }
        return false;
    }

    static boolean isWorkspaceIcon(View view, Class<?> workspace, Class<?> hotseat, Class<?> folderPage) {
        for (ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (workspace.isInstance(parent) || hotseat.isInstance(parent) || folderPage.isInstance(parent)) return true;
        }
        return false;
    }
}
