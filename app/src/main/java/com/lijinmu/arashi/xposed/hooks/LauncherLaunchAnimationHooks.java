package com.lijinmu.arashi.xposed.hooks;

import android.app.ActivityOptions;
import android.os.Build;
import android.util.Log;
import android.view.View;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import io.github.libxposed.api.XposedModule;

/** Replaces only icon-launch clip reveals; unrelated launcher animations remain intact. */
public final class LauncherLaunchAnimationHooks {
    private static final String TAG = "[Arashi-LaunchAnimation]";
    private static final ThreadLocal<Boolean> ICON_LAUNCH = new ThreadLocal<>();

    private LauncherLaunchAnimationHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        if (Build.VERSION.SDK_INT < 34) return;
        try {
            // Zybos 7.10.0's obfuscated ActivityContext, plus its unobfuscated equivalent.
            Class<?> owner;
            try {
                owner = Class.forName("com.android.launcher3.views.ActivityContext", false, loader);
            } catch (ClassNotFoundException ignored) {
                owner = Class.forName("com.android.launcher3.views.d", false, loader);
            }
            Method factory = null;
            for (Method method : owner.getDeclaredMethods()) {
                Class<?>[] args = method.getParameterTypes();
                if (!Modifier.isStatic(method.getModifiers()) && args.length == 2
                        && args[0] == View.class && !args[1].isPrimitive()
                        && !method.getReturnType().isPrimitive()
                        && ("m".equals(method.getName())
                            || "getActivityLaunchOptions".equals(method.getName()))) {
                    if (factory != null) throw new IllegalStateException("Ambiguous launch factory");
                    factory = method;
                }
            }
            if (factory == null) {
                Log.w(TAG, "Icon launch factory unavailable; keeping launcher behavior");
                return;
            }
            Method clipReveal = ActivityOptions.class.getDeclaredMethod("makeClipRevealAnimation",
                    View.class, int.class, int.class, int.class, int.class);
            module.hook(clipReveal).intercept(chain -> {
                if (!Boolean.TRUE.equals(ICON_LAUNCH.get())
                        || !ConfigManager.isEnabled(HookConfig.KEY_ICON_LAUNCH_ANIMATION)) {
                    return chain.proceed();
                }
                View view = (View) chain.getArg(0);
                int x = (Integer) chain.getArg(1);
                int y = (Integer) chain.getArg(2);
                int width = (Integer) chain.getArg(3);
                int height = (Integer) chain.getArg(4);
                if (view == null || !view.isAttachedToWindow() || width <= 0 || height <= 0) {
                    return chain.proceed();
                }
                try {
                    // Coordinates are relative to the source View, just as in the original call.
                    // Its caller subsequently adds display, splash-screen and launch-cookie options.
                    ActivityOptions options = ActivityOptions.makeScaleUpAnimation(
                            view, x, y, width, height);
                    Log.d(TAG, "Icon scale-up: " + x + "," + y + " " + width + "x" + height);
                    return options;
                } catch (RuntimeException error) {
                    Log.w(TAG, "Scale-up unavailable; keeping original animation", error);
                    return chain.proceed();
                }
            });
            factory.setAccessible(true);
            // The tiny ActivityOptions factory may have been inlined into this method.
            module.deoptimize(factory);
            deoptimizeLaunchCallers(module, loader);
            module.hook(factory).intercept(chain -> {
                Boolean previous = ICON_LAUNCH.get();
                if (!ConfigManager.isEnabled(HookConfig.KEY_ICON_LAUNCH_ANIMATION)) {
                    return chain.proceed();
                }
                ICON_LAUNCH.set(true);
                try {
                    return chain.proceed();
                } finally {
                    if (previous == null) ICON_LAUNCH.remove();
                    else ICON_LAUNCH.set(previous);
                }
            });
            Log.i(TAG, "Icon launch animation hook installed: " + factory);
        } catch (Throwable error) {
            Log.w(TAG, "Icon launch animation hook unavailable; keeping launcher behavior", error);
        }
    }

    private static void deoptimizeLaunchCallers(XposedModule module, ClassLoader loader) {
        for (String name : new String[] {
                "com.android.launcher3.s", "com.android.launcher3.uioverrides.i" }) {
            try {
                for (Method method : Class.forName(name, false, loader).getDeclaredMethods()) {
                    Class<?>[] args = method.getParameterTypes();
                    if ("m".equals(method.getName()) && args.length == 2 && args[0] == View.class) {
                        module.deoptimize(method);
                    }
                }
            } catch (ClassNotFoundException ignored) {
                // Other launcher builds can retain the unobfuscated ActivityContext method.
            }
        }
    }
}
