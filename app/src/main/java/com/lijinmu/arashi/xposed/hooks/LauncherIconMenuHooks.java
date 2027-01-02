package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;

import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedModule;

/** Connects the launcher popup to the workspace drag flow used by Launcher3 and Lawnchair. */
public final class LauncherIconMenuHooks {
    private static final String TAG = "[Arashi-LauncherIconMenu]";
    private static final String PREFIX = "com.android.launcher3.";

    private LauncherIconMenuHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader, Object appInfo) {
        try {
            var features = LauncherDexFeatures.find(appInfo);
            if (features == null || features.iconMenu() == null) {
                Log.w(TAG, "Native workspace drag fingerprint unavailable");
                return;
            }
            install(module, loader, features.iconMenu());
        } catch (java.io.IOException | ReflectiveOperationException | RuntimeException | LinkageError error) {
            Log.w(TAG, "Unable to connect native app popup and drag", error);
        }
    }

    private static void install(XposedModule module, ClassLoader loader, LauncherMaskLocator.IconMenu layout)
            throws ReflectiveOperationException {
        Class<?> item = loader.loadClass(layout.itemOwner());
        Class<?> launcher = loader.loadClass(layout.launcherOwner());
        Class<?> dragOptions = loader.loadClass(layout.dragOptionsOwner());
        Class<?> workspace = loader.loadClass(PREFIX + "Workspace");
        Class<?> hotseat = loader.loadClass(PREFIX + "Hotseat");
        Class<?> bubble = loader.loadClass(PREFIX + "BubbleTextView");
        Class<?> popup = loader.loadClass(PREFIX + "popup.PopupContainerWithArrow");
        Method dragEntry = loader.loadClass(layout.dragOwner()).getDeclaredMethod(layout.dragMethod(),
                View.class, launcher, item, dragOptions);
        Method showPopup = popup.getDeclaredMethod("showForIcon", bubble);
        Method closePopup = popup.getMethod("close", boolean.class);
        if (!Activity.class.isAssignableFrom(launcher) || !Modifier.isStatic(dragEntry.getModifiers())
                || dragEntry.getReturnType() != void.class || !Modifier.isStatic(showPopup.getModifiers())
                || showPopup.getReturnType() != popup) {
            throw new NoSuchMethodException("native app popup or workspace drag entry");
        }
        dragEntry.setAccessible(true);
        showPopup.setAccessible(true);
        Field itemType = item.getDeclaredField(layout.typeField());
        if (itemType.getType() != int.class || Modifier.isStatic(itemType.getModifiers())) {
            throw new NoSuchFieldException("app item type");
        }
        itemType.setAccessible(true);

        DeferredDrag deferred = new DeferredDrag(module, loader, closePopup, dragEntry);

        module.hook(dragEntry).intercept(chain -> {
            View icon = (View) chain.getArg(0);
            Object info = chain.getArg(2);
            Object options = chain.getArg(3);
            if (!enabled() || !bubble.isInstance(icon) || icon.getTag() != info
                    || !item.isInstance(info) || !isOnHome(icon, workspace, hotseat)
                    || options == null) return chain.proceed();

            try {
                if (itemType.getInt(info) == 0
                        && deferred.show(icon, showPopup, chain.getArgs().toArray())) return null;
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "App popup setup failed", error);
            }
            return chain.proceed();
        });
        Log.i(TAG, "Workspace app popup hook installed: " + dragEntry.getDeclaringClass().getName());
    }

    private static boolean isOnHome(View icon, Class<?> workspace, Class<?> hotseat) {
        for (ViewParent parent = icon.getParent(); parent != null; parent = parent.getParent()) {
            if (workspace.isInstance(parent) || hotseat.isInstance(parent)) return true;
        }
        return false;
    }

    private static boolean enabled() {
        return ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_ICON_MENU);
    }

    /** Delays the workspace drag callback until the pointer moves after the popup opens. */
    private static final class DeferredDrag {
        private final Class<?> dragLayer;
        private final Method dragEntry;
        private final Method closePopup;
        private final Field dragController;
        private final Method handleDragTouch;
        private final WeakHashMap<View, Gesture> gestures = new WeakHashMap<>();

        DeferredDrag(XposedModule module, ClassLoader loader, Method closePopup, Method dragEntry)
                throws ReflectiveOperationException {
            this.dragEntry = dragEntry;
            dragLayer = loader.loadClass(PREFIX + "dragndrop.DragLayer");
            this.closePopup = closePopup;
            Class<?> baseDragLayer = loader.loadClass(PREFIX + "views.BaseDragLayer");
            Method dispatch = baseDragLayer.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            dragController = dragLayer.getDeclaredField("mDragController");
            handleDragTouch = dragController.getType().getMethod("onControllerTouchEvent", MotionEvent.class);
            if (!View.class.isAssignableFrom(baseDragLayer) || !baseDragLayer.isAssignableFrom(dragLayer)
                    || dispatch.getReturnType() != boolean.class || handleDragTouch.getReturnType() != boolean.class
                    || Modifier.isStatic(dragController.getModifiers())) {
                throw new NoSuchMethodException("launcher drag touch dispatch");
            }
            dragController.setAccessible(true);
            handleDragTouch.setAccessible(true);

            // BaseDragLayer receives coordinates after DragLayer applies its translation.
            module.hook(dispatch).intercept(chain -> {
                if (!dragLayer.isInstance(chain.getThisObject())) return chain.proceed();
                View layer = (View) chain.getThisObject();
                MotionEvent event = (MotionEvent) chain.getArg(0);
                Gesture gesture = trackTouch(layer, event);
                if (gesture == null) return chain.proceed();
                if (gesture.controller != null) {
                    deliverDragTouch(gesture.controller, event);
                    return true;
                }

                // While the popup is waiting for a drag, keep MOVE away from the paging view.
                if (Math.hypot(event.getX() - gesture.x, event.getY() - gesture.y) <= gesture.threshold) {
                    return true;
                }
                View icon = (View) gesture.dragArgs[0];
                gestures.remove(layer);
                if (!icon.isAttachedToWindow() || icon.getTag() != gesture.dragArgs[2]) {
                    dismiss(gesture);
                    return chain.proceed();
                }

                Object controller;
                try {
                    controller = dragController.get(layer);
                } catch (IllegalAccessException | RuntimeException error) {
                    Log.w(TAG, "Unable to read workspace drag controller", error);
                    controller = null;
                }
                if (controller == null) {
                    dismiss(gesture);
                    return chain.proceed();
                }
                // Release the workspace's original touch target before taking over the stream.
                MotionEvent cancel = MotionEvent.obtain(event);
                try {
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    chain.proceed(new Object[] { cancel });
                } finally {
                    cancel.recycle();
                }
                dismiss(gesture);
                try {
                    dragEntry.invoke(null, gesture.dragArgs);
                    gesture.dragArgs = null;
                    gesture.popup = null;
                    gesture.controller = controller;
                    gestures.put(layer, gesture);
                    deliverDragTouch(controller, event);
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Unable to resume workspace drag", error);
                }
                return true;
            });
        }

        boolean show(View icon, Method showPopup, Object[] args) throws ReflectiveOperationException {
            ViewParent parent = icon.getParent();
            while (parent != null && !dragLayer.isInstance(parent)) parent = parent.getParent();
            if (parent == null) return false;
            Gesture gesture = gestures.get((View) parent);
            if (gesture == null || gesture.controller != null) return false;
            if (gesture.dragArgs != null) return gesture.dragArgs[0] == icon;
            int thresholdId = icon.getResources().getIdentifier("deep_shortcuts_start_drag_threshold",
                    "dimen", icon.getContext().getPackageName());
            int touchSlop = ViewConfiguration.get(icon.getContext()).getScaledTouchSlop();
            gesture.threshold = thresholdId == 0 ? touchSlop
                    : Math.max(touchSlop, icon.getResources().getDimensionPixelSize(thresholdId));
            Object shown = showPopup.invoke(null, icon);
            if (shown == null) return false;
            gesture.popup = shown;
            gesture.dragArgs = args;
            return true;
        }

        private Gesture trackTouch(View layer, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                gestures.remove(layer);
                if (enabled()) gestures.put(layer, new Gesture(event));
                return null;
            }

            Gesture gesture = gestures.get(layer);
            if (gesture == null) return null;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                gestures.remove(layer);
                if (gesture.controller != null) return gesture;
                if (action == MotionEvent.ACTION_CANCEL) dismiss(gesture);
                return null;
            }
            if (gesture.controller != null) return gesture;
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                gestures.remove(layer);
                dismiss(gesture);
                return null;
            }
            if (action != MotionEvent.ACTION_MOVE) return null;
            if (gesture.dragArgs != null) return gesture;
            gesture.updatePosition(event);
            return null;
        }

        private void deliverDragTouch(Object controller, MotionEvent event) {
            try {
                handleDragTouch.invoke(controller, event);
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Unable to deliver workspace drag touch", error);
            }
        }

        private void dismiss(Gesture gesture) {
            if (gesture.popup == null) return;
            try {
                closePopup.invoke(gesture.popup, false);
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Unable to close app popup", error);
            }
        }
    }

    private static final class Gesture {
        float x;
        float y;
        int threshold;
        Object popup;
        Object[] dragArgs;
        Object controller;

        Gesture(MotionEvent down) {
            updatePosition(down);
        }

        void updatePosition(MotionEvent event) {
            x = event.getX();
            y = event.getY();
        }
    }
}
