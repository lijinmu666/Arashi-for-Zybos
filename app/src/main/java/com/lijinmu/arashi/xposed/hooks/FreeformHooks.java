package com.lijinmu.arashi.xposed.hooks;

import android.app.ActivityOptions;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Log;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/** Preserves an existing freeform task when recents launches it without a window mode. */
public final class FreeformHooks {
    private static final String TAG = "[Arashi-Freeform]";
    private static final int FREEFORM = 5;

    private FreeformHooks() {}

    public static void hookSystemServer(XposedModule module, ClassLoader loader) {
        try {
            Class<?> service = Class.forName("com.android.server.wm.ActivityTaskManagerService", false, loader);
            Class<?> root = Class.forName("com.android.server.wm.RootWindowContainer", false, loader);
            Class<?> task = Class.forName("com.android.server.wm.Task", false, loader);
            Method start = Reflect.findMethodExact(service, "startActivityFromRecents", int.class, Bundle.class);
            Method find = Reflect.findMethodExact(root, "anyTaskForId", int.class, int.class);
            Method mode = Reflect.findMethodExact(task, "getWindowingMode");
            Method bounds = Reflect.findMethodExact(task, "getBounds");
            Method fromBundle = Reflect.findMethodExact(ActivityOptions.class, "fromBundle", Bundle.class);
            Method getMode = Reflect.findMethodExact(ActivityOptions.class, "getLaunchWindowingMode");
            Method setMode = Reflect.findMethodExact(ActivityOptions.class, "setLaunchWindowingMode", int.class);
            if (start == null || find == null || mode == null || bounds == null
                    || fromBundle == null || getMode == null || setMode == null) {
                Log.w(TAG, "Freeform task restore methods unavailable");
                return;
            }
            module.hook(start).intercept(chain -> {
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_FIX_FREEFORM)) return chain.proceed();
                Bundle replacement = null;
                try {
                    Bundle original = (Bundle) chain.getArg(1);
                    ActivityOptions options = original == null
                            ? ActivityOptions.makeBasic()
                            : (ActivityOptions) fromBundle.invoke(null, new Bundle(original));
                    // Explicit requests include maximize, split screen and menu actions.
                    if (options != null && ((Integer) getMode.invoke(options)) == 0) {
                        Object owner = chain.getThisObject();
                        Object lock = Reflect.getObjectField(owner, "mGlobalLock");
                        Object container = Reflect.getObjectField(owner, "mRootWindowContainer");
                        Rect savedBounds = null;
                        if (lock != null && container != null) {
                            synchronized (lock) {
                                // Mode 0 only searches live tasks and never restores or reparents one.
                                Object current = find.invoke(container, (Integer) chain.getArg(0), 0);
                                if (current != null && ((Integer) mode.invoke(current)) == FREEFORM) {
                                    savedBounds = new Rect((Rect) bounds.invoke(current));
                                }
                            }
                        }
                        if (savedBounds != null) {
                            setMode.invoke(options, FREEFORM);
                            Rect requested = options.getLaunchBounds();
                            if (!savedBounds.isEmpty() && (requested == null || requested.isEmpty())) {
                                options.setLaunchBounds(savedBounds);
                            }
                            replacement = original == null ? new Bundle() : new Bundle(original);
                            replacement.putAll(options.toBundle());
                            Log.d(TAG, "Preserving freeform task " + chain.getArg(0) + " " + savedBounds);
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Cannot preserve freeform launch options", error);
                }
                if (replacement == null) return chain.proceed();
                return chain.proceed(new Object[] { chain.getArg(0), replacement });
            });
            Log.i(TAG, "Freeform task restore hook installed");
        } catch (Throwable error) {
            Log.w(TAG, "Freeform task restore hook unavailable", error);
        }
    }
}
