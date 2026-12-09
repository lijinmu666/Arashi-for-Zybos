package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import com.lijinmu.arashi.xposed.BehaviorCompatibility;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedModule;

public final class LauncherLongPressHooks {
    private static final String TAG = "[Arashi-LauncherLongPress]";
    private static final String PREFIX = "com.android.launcher3.";

    private LauncherLongPressHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        if (Build.VERSION.SDK_INT != 34 || !BehaviorCompatibility.isLauncherLongPressSupported()) return;
        try {
            Class<?> dragLayer = loader.loadClass(PREFIX + "dragndrop.DragLayer");
            Class<?> cellLayout = loader.loadClass(PREFIX + "CellLayout");
            Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
            Class<?> popup = loader.loadClass(PREFIX + "views.OptionsPopupView");
            Class<?> context = loader.loadClass(PREFIX + "views.d");
            Class<?> launcher = loader.loadClass(PREFIX + "e2");
            Class<?> floating = loader.loadClass(PREFIX + "AbstractFloatingView");
            Method dispatch = dragLayer.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            Method intercept = cellLayout.getDeclaredMethod("onInterceptTouchEvent", MotionEvent.class);
            Method children = cellLayout.getMethod("getShortcutsAndWidgets");
            Method switching = workspace.getMethod("isSwitchingState");
            Method getTop = floating.getMethod("getTopOpenView", context);
            Method options = popup.getDeclaredMethod("getOptions", launcher);
            Method show = popup.getDeclaredMethod("show", context, RectF.class, List.class, boolean.class);
            options.setAccessible(true);
            show.setAccessible(true);

            Gesture gesture = new Gesture();
            module.hook(dispatch).intercept(chain -> {
                MotionEvent event = (MotionEvent) chain.getArg(0);
                View layer = (View) chain.getThisObject();
                int action = event.getActionMasked();
                if (action != MotionEvent.ACTION_MOVE || gesture.moved(event, layer)) {
                    gesture.cancel();
                }
                // Only consider a page reached by the launcher's own touch dispatch.
                View previous = gesture.downLayer;
                gesture.downLayer = action == MotionEvent.ACTION_DOWN && enabled() ? layer : null;
                try {
                    return chain.proceed();
                } finally {
                    gesture.downLayer = previous;
                }
            });
            module.hook(intercept).intercept(chain -> {
                View layer = gesture.downLayer;
                View page = (View) chain.getThisObject();
                MotionEvent event = (MotionEvent) chain.getArg(0);
                Object result = chain.proceed();
                if (layer == null || event.getActionMasked() != MotionEvent.ACTION_DOWN
                        || Boolean.TRUE.equals(result) || !workspace.isInstance(page.getParent())
                        || !launcher.isInstance(layer.getContext()) || !context.isInstance(layer.getContext())) {
                    return result;
                }

                float x = event.getRawX();
                float y = event.getRawY();
                View workspaceView = (View) page.getParent();
                Object activity = layer.getContext();
                try {
                    if (!isEmptyCell((ViewGroup) children.invoke(page), x, y)
                            || Boolean.TRUE.equals(switching.invoke(workspaceView))
                            || getTop.invoke(null, activity) != null) return result;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Unable to check workspace long press", error);
                    return result;
                }

                gesture.schedule(x, y, () -> {
                    if (!enabled() || !page.isShown() || !layer.hasWindowFocus()) return;
                    try {
                        if (page.getParent() != workspaceView || Boolean.TRUE.equals(switching.invoke(workspaceView))
                                || getTop.invoke(null, activity) != null
                                || !isEmptyCell((ViewGroup) children.invoke(page), x, y)) return;
                        List<?> items = (List<?>) options.invoke(null, activity);
                        if (items == null || items.isEmpty()) return;
                        int[] origin = new int[2];
                        layer.getLocationOnScreen(origin);
                        float localX = x - origin[0];
                        float localY = y - origin[1];
                        RectF anchor = new RectF(localX, localY, localX + 1, localY + 1);
                        if (show.invoke(null, activity, anchor, items, true) != null) {
                            layer.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        }
                    } catch (ReflectiveOperationException | RuntimeException error) {
                        Log.w(TAG, "Unable to open workspace menu", error);
                    }
                });
                return result;
            });
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Workspace long-press hook unavailable", error);
        }
    }

    private static boolean enabled() {
        return ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_LONG_PRESS);
    }

    private static boolean isEmptyCell(ViewGroup container, float x, float y) {
        Rect bounds = new Rect();
        int[] origin = new int[2];
        container.getLocationOnScreen(origin);
        if (x < origin[0] || y < origin[1]
                || x >= origin[0] + container.getWidth() || y >= origin[1] + container.getHeight()) return false;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (!child.isShown()) continue;
            child.getLocationOnScreen(origin);
            bounds.set(origin[0], origin[1], origin[0] + child.getWidth(), origin[1] + child.getHeight());
            if (bounds.contains((int) x, (int) y)) return false;
        }
        return true;
    }

    private static final class Gesture {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private View downLayer;
        private Runnable pending;
        private float x;
        private float y;

        void schedule(float x, float y, Runnable openMenu) {
            cancel();
            this.x = x;
            this.y = y;
            pending = () -> {
                pending = null;
                openMenu.run();
            };
            handler.postDelayed(pending, ViewConfiguration.getLongPressTimeout());
        }

        boolean moved(MotionEvent event, View layer) {
            if (pending == null) return false;
            int slop = ViewConfiguration.get(layer.getContext()).getScaledTouchSlop();
            float dx = event.getRawX() - x;
            float dy = event.getRawY() - y;
            return dx * dx + dy * dy > slop * slop;
        }

        void cancel() {
            if (pending == null) return;
            handler.removeCallbacks(pending);
            pending = null;
        }
    }
}
