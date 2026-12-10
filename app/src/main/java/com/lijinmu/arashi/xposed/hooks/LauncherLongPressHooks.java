package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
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
        if (Build.VERSION.SDK_INT < 31 || !BehaviorCompatibility.isLauncherLongPressSupported()) return;
        try {
            Log.i(TAG, "Installing workspace menu hook");
            Class<?> cellLayout = loader.loadClass(PREFIX + "CellLayout");
            Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
            Class<?> popup = loader.loadClass(PREFIX + "views.OptionsPopupView");
            Method options = null;
            Method show = null;
            for (Method method : popup.getDeclaredMethods()) {
                if (method.getName().equals("getOptions") && method.getParameterCount() == 1
                        && java.lang.reflect.Modifier.isStatic(method.getModifiers())
                        && List.class.isAssignableFrom(method.getReturnType())) {
                    if (options != null) throw new NoSuchMethodException("Ambiguous workspace options");
                    options = method;
                }
                Class<?>[] parameters = method.getParameterTypes();
                if (method.getName().equals("show") && parameters.length == 4
                        && parameters[1] == RectF.class && parameters[2] == List.class
                        && parameters[3] == boolean.class
                        && java.lang.reflect.Modifier.isStatic(method.getModifiers())) {
                    if (show != null) throw new NoSuchMethodException("Ambiguous workspace popup");
                    show = method;
                }
            }
            if (options == null || show == null) throw new NoSuchMethodException("Workspace menu signature");
            Method getOptions = options;
            Method showMenu = show;
            Class<?> launcher = getOptions.getParameterTypes()[0];
            Class<?> context = showMenu.getParameterTypes()[0];
            Method dispatch = Activity.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            Method children = cellLayout.getMethod("getShortcutsAndWidgets");
            Method switching = workspace.getMethod("isSwitchingState");
            Method top = null;
            for (Method method : loader.loadClass(PREFIX + "AbstractFloatingView").getMethods()) {
                if (method.getName().equals("getTopOpenView")
                        && java.lang.reflect.Modifier.isStatic(method.getModifiers())
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0].isAssignableFrom(launcher)) {
                    if (top != null) throw new NoSuchMethodException("Ambiguous floating view context");
                    top = method;
                }
            }
            if (top == null) throw new NoSuchMethodException("getTopOpenView");
            Method getTop = top;
            getOptions.setAccessible(true);
            showMenu.setAccessible(true);
            Log.i(TAG, "Menu activity type=" + launcher.getName()
                    + ", activity compatible=" + Activity.class.isAssignableFrom(launcher));

            Gesture gesture = new Gesture();
            module.hook(dispatch).intercept(chain -> {
                // An inherited dispatcher may also serve other activities in this process.
                if (!launcher.isInstance(chain.getThisObject())
                        || !context.isInstance(chain.getThisObject())) return chain.proceed();
                MotionEvent event = (MotionEvent) chain.getArg(0);
                Activity activity = (Activity) chain.getThisObject();
                View layer = activity.getWindow().getDecorView();
                int action = event.getActionMasked();
                if (action != MotionEvent.ACTION_MOVE || gesture.moved(event, layer)) {
                    gesture.cancel();
                }
                Object result = chain.proceed();
                if (action != MotionEvent.ACTION_DOWN) return result;
                Log.d(TAG, "Touch down, enabled=" + enabled());
                if (!enabled()) return result;
                View page = findTouchedPage(layer, cellLayout, event.getRawX(), event.getRawY());
                if (page == null || !workspace.isInstance(page.getParent())) {
                    Log.d(TAG, "Touch outside workspace page");
                    return result;
                }
                View workspaceView = (View) page.getParent();
                // Recents and overview transform the workspace, so accept only its normal position.
                if (workspaceView.getScaleX() != 1f || workspaceView.getScaleY() != 1f
                        || workspaceView.getAlpha() != 1f) {
                    Log.d(TAG, "Workspace transformed");
                    return result;
                }
                float x = event.getRawX();
                float y = event.getRawY();

                try {
                    if (!isEmptyCell((ViewGroup) children.invoke(page), x, y)
                            || Boolean.TRUE.equals(switching.invoke(workspaceView))
                            || getTop.invoke(null, activity) != null) return result;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Unable to check workspace long press", error);
                    return result;
                }

                Log.i(TAG, "Empty workspace press armed");
                gesture.schedule(x, y, () -> {
                    if (!enabled() || !page.isShown() || !layer.hasWindowFocus()) return;
                    try {
                        if (page.getParent() != workspaceView || Boolean.TRUE.equals(switching.invoke(workspaceView))
                                || getTop.invoke(null, activity) != null
                                || !isEmptyCell((ViewGroup) children.invoke(page), x, y)) return;
                        List<?> items = (List<?>) getOptions.invoke(null, activity);
                        if (items == null || items.isEmpty()) return;
                        int[] origin = new int[2];
                        // Popup coordinates are relative to DragLayer.
                        View popupLayer = page;
                        while (popupLayer.getParent() instanceof View
                                && !popupLayer.getClass().getName().equals(PREFIX + "dragndrop.DragLayer")) {
                            popupLayer = (View) popupLayer.getParent();
                        }
                        if (!popupLayer.getClass().getName().equals(PREFIX + "dragndrop.DragLayer")) return;
                        popupLayer.getLocationOnScreen(origin);
                        float localX = x - origin[0];
                        float localY = y - origin[1];
                        RectF anchor = new RectF(localX, localY, localX + 1, localY + 1);
                        if (showMenu.invoke(null, activity, anchor, items, true) != null) {
                            Log.i(TAG, "Workspace menu opened");
                            layer.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        }
                    } catch (ReflectiveOperationException | RuntimeException error) {
                        Log.w(TAG, "Unable to open workspace menu", error);
                    }
                });
                return result;
            });
            module.deoptimize(dispatch);
            Log.i(TAG, "Workspace activity touch hook installed");
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Workspace long-press hook unavailable", error);
        }
    }

    private static View findTouchedPage(View view, Class<?> cellLayout, float x, float y) {
        Rect visible = new Rect();
        if (!view.isShown() || view.getAlpha() == 0f
                || !view.getGlobalVisibleRect(visible) || !visible.contains((int) x, (int) y)) return null;
        if (cellLayout.isInstance(view)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                View page = findTouchedPage(child, cellLayout, x, y);
                if (page != null) return page;
                if (child.isShown() && child.getAlpha() > 0f && child.isClickable()
                        && child.getGlobalVisibleRect(visible) && visible.contains((int) x, (int) y)) return null;
            }
        }
        return null;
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
