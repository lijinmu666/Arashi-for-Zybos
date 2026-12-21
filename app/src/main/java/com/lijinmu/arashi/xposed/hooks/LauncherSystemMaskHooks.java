package com.lijinmu.arashi.xposed.hooks;

import android.content.pm.ApplicationInfo;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.util.Log;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

public final class LauncherSystemMaskHooks {
    private static final String TAG = "[Arashi-SystemMask]";
    private LauncherSystemMaskHooks() {}

    private static boolean enabled() {
        // Explicit iOS desktop styling takes precedence if both switches are selected.
        return ConfigManager.isEnabledCached(HookConfig.KEY_RESTORE_SYSTEM_ICON_MASK)
                && !ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader, ApplicationInfo info) {
        if (info == null || (ConfigManager.hasSettingsSnapshot() && !enabled())) return;
        // If settings are not yet available, install safely and evaluate them at draw time.
        try {
            List<String> apks = new ArrayList<>();
            apks.add(info.sourceDir);
            if (info.splitSourceDirs != null) java.util.Collections.addAll(apks, info.splitSourceDirs);
            LauncherMaskLocator.Target target = LauncherMaskLocator.find(apks.toArray(new String[0]));
            if (target == null) {
                Log.w(TAG, "Unknown or ambiguous icon pipeline; keeping OEM rendering");
                return;
            }
            Class<?> wrap = Class.forName(target.wrapper(), false, loader);
            if (wrap.getSuperclass() != DrawableWrapper.class) return;
            wrap.getDeclaredConstructor(Drawable.class, float.class);
            boolean path = false, rect = false;
            for (Field f : wrap.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                path |= f.getType() == Path.class;
                rect |= f.getType() == RectF.class;
            }
            if (!path || !rect) return;
            Method draw = wrap.getDeclaredMethod("draw", Canvas.class);
            Class<?> provider = Class.forName(target.cacheOwner(), false, loader);
            Method state = provider.getDeclaredMethod(target.cacheMethod());
            if (state.getReturnType() != String.class || Modifier.isStatic(state.getModifiers())) return;
            draw.setAccessible(true);
            state.setAccessible(true);
            // Register both or neither. The provider's state is stored by the native icon
            // cache to invalidate stale OEM bitmaps without deleting launcher data.
            var drawHandle = module.hook(draw).intercept(chain -> {
                if (!enabled()) return chain.proceed();
                Drawable original = ((DrawableWrapper) chain.getThisObject()).getDrawable();
                if (original == null) return chain.proceed();
                Canvas canvas = (Canvas) chain.getArg(0);
                if (canvas == null) return chain.proceed();
                int save = canvas.save();
                try {
                    original.draw(canvas);
                } finally {
                    canvas.restoreToCount(save);
                }
                return null;
            });
            try {
                module.hook(state).intercept(chain -> {
                    Object result = chain.proceed();
                    return enabled() && result instanceof String
                            ? result + "|arashi-system-mask-v1" : result;
                });
            } catch (Throwable t) {
                drawHandle.unhook();
                throw t;
            }
            Log.i(TAG, "Native mask hooks registered: " + target.wrapper() + ", cache: " + target.cacheOwner() + "." + target.cacheMethod());
        } catch (Throwable failure) {
            Log.w(TAG, "Icon mask hook unavailable; keeping OEM rendering", failure);
        }
    }
}
