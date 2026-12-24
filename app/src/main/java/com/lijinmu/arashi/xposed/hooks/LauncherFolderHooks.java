package com.lijinmu.arashi.xposed.hooks;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.util.Log;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Adjusts the native folder preview geometry and optionally its background shape. */
public final class LauncherFolderHooks {
    private LauncherFolderHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        hookLauncher(module, loader, null);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader, Object info) {
        try {
            LauncherMaskLocator.Features features = LauncherDexFeatures.find(info);
            LauncherMaskLocator.Folder found = features == null ? null : features.folder();
            if (found == null) return;
            Class<?> background = Class.forName(found.owner(), false, loader);
            Method draw = background.getDeclaredMethod(found.drawMethod(), Canvas.class);
            Field size = declared(background, found.sizeField());
            Field left = declared(background, found.leftField());
            Field top = declared(background, found.topField());
            Field owner = declared(background, found.viewField());
            Field scale = declared(background, found.scaleField());
            if (found.setup() != null && ConfigManager.isEnabled(HookConfig.KEY_LAUNCHER_ICON_SIZE)) {
                Class<?> icon = loader.loadClass("com.android.launcher3.folder.FolderIcon");
                String contextType = "Landroid/content/Context;";
                String setupArgs = found.setup().args();
                int contextEnd = setupArgs.indexOf(';', contextType.length()) + 1;
                Class<?> activityContext = loader.loadClass(LauncherMaskLocator.binary(
                        setupArgs.substring(contextType.length(), contextEnd)));
                for (Method candidate : background.getDeclaredMethods()) {
                    Class<?>[] args = candidate.getParameterTypes();
                    if (!candidate.getName().equals(found.setup().name()) || args.length != 5
                            || args[0] != Context.class || args[1] != activityContext || args[2] != View.class
                            || args[3] != int.class || args[4] != int.class
                            || candidate.getReturnType() != void.class) continue;
                    candidate.setAccessible(true);
                    module.hook(candidate).intercept(chain -> {
                        Object result = chain.proceed();
                        float factor = LauncherIconSizeHooks.folderScale();
                        if (factor != 1f && icon.isInstance(chain.getArg(2))) {
                            Object target = chain.getThisObject();
                            int original = size.getInt(target);
                            if (original > 0) {
                                int resized = Math.max(1, Math.round(original * factor));
                                int inset = (original - resized) / 2;
                                size.setInt(target, resized);
                                left.setInt(target, left.getInt(target) + inset);
                                top.setInt(target, top.getInt(target) + inset);
                            }
                        }
                        return result;
                    });
                    break;
                }
            }
            module.hook(draw).intercept(chain -> {
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) return chain.proceed();
                Object target = chain.getThisObject();
                // Read all state before changing the canvas so fallback stays safe.
                float side = size.getInt(target);
                float factor = scale.getFloat(target);
                if (side <= 0 || factor <= 0 || !Float.isFinite(factor)) return chain.proceed();
                float value = side * factor;
                float x = left.getInt(target) + (side - value) / 2;
                float y = top.getInt(target) + (side - value) / 2;
                Path mask = IosIconDrawable.maskFor(new RectF(x, y, x + value, y + value));
                View view = (View) owner.get(target);
                boolean dark = view != null && (view.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(dark ? 0xb354545f : 0xb3d8d8df);
                Canvas canvas = (Canvas) chain.getArg(0);
                canvas.drawPath(mask, paint);
                // The original method also leaves this clip in place for previews.
                canvas.clipPath(mask);
                return null;
            });
            Log.i("[Arashi-Icons]", "Folder preview background hook registered");
        } catch (Throwable error) {
            Log.w("[Arashi-Icons]", "Folder preview background hook unavailable", error);
        }
    }

    private static Field declared(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
