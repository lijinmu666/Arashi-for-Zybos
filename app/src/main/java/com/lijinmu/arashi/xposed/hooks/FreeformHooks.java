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
    private static final ThreadLocal<Boolean> RESTORING_FREEFORM = new ThreadLocal<>();

    private FreeformHooks() {}

    public static void hookSystemServer(XposedModule module, ClassLoader loader) {
        try {
            Class<?> service = Class.forName("com.android.server.wm.ActivityTaskManagerService", false, loader);
            Class<?> root = Class.forName("com.android.server.wm.RootWindowContainer", false, loader);
            Class<?> area = Class.forName("com.android.server.wm.TaskDisplayArea", false, loader);
            Method moveHome = Reflect.findMethodExact(area, "moveHomeRootTaskToFront", String.class);
            if (moveHome != null && moveHome.getReturnType() == void.class) {
                module.hook(moveHome).intercept(chain -> {
                    if (Boolean.TRUE.equals(RESTORING_FREEFORM.get())
                            && "startActivityFromRecents".equals(chain.getArg(0))
                            && ConfigManager.isEnabledCached(HookConfig.KEY_FIX_FREEFORM)) {
                        Log.d(TAG, "Keeping home behind existing freeform windows");
                        return null;
                    }
                    return chain.proceed();
                });
            } else {
                Log.w(TAG, "Home task ordering method unavailable");
            }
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
                boolean restoringFreeform = false;
                try {
                    Bundle original = (Bundle) chain.getArg(1);
                    ActivityOptions options = original == null
                            ? ActivityOptions.makeBasic()
                            : (ActivityOptions) fromBundle.invoke(null, new Bundle(original));
                    // Explicit requests include maximize, split screen and menu actions.
                    int requestedMode = options == null ? 0 : (Integer) getMode.invoke(options);
                    restoringFreeform = requestedMode == FREEFORM;
                    if (options != null && requestedMode == 0) {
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
                            restoringFreeform = true;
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
                Boolean previous = RESTORING_FREEFORM.get();
                RESTORING_FREEFORM.set(restoringFreeform);
                try {
                    return replacement == null ? chain.proceed()
                            : chain.proceed(new Object[] { chain.getArg(0), replacement });
                } finally {
                    if (previous == null) RESTORING_FREEFORM.remove();
                    else RESTORING_FREEFORM.set(previous);
                }
            });
            // The home-ordering call may have been inlined into the supervisor.
            Class<?> supervisor = Class.forName("com.android.server.wm.ActivityTaskSupervisor", false, loader);
            for (Method method : supervisor.getDeclaredMethods()) {
                if ("startActivityFromRecents".equals(method.getName())) module.deoptimize(method);
            }
            Log.i(TAG, "Freeform task restore hook installed");
        } catch (Throwable error) {
            Log.w(TAG, "Freeform task restore hook unavailable", error);
        }
    }
}
