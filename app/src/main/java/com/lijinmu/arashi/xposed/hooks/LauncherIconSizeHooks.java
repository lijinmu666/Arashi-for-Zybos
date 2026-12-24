package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Canvas;
import android.graphics.Rect;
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
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            Log.w(TAG, "Workspace icon drawing hook unavailable", error);
        }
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
