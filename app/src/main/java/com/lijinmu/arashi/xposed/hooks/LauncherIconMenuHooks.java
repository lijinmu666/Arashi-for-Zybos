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

        Field preDrag = layout.preDragField() == null ? null : dragOptions.getDeclaredField(layout.preDragField());
        Method createPreDrag = preDrag == null ? null : popup.getDeclaredMethod("createPreDragCondition", boolean.class);
        if (preDrag != null && (Modifier.isStatic(preDrag.getModifiers()) || !preDrag.getType().isInterface()
                || Modifier.isStatic(createPreDrag.getModifiers())
                || createPreDrag.getReturnType() != preDrag.getType())) {
            throw new NoSuchFieldException("native pre-drag condition");
        }
        if (preDrag != null) {
            preDrag.setAccessible(true);
            createPreDrag.setAccessible(true);
        }
        DeferredDrag deferred = preDrag == null ? new DeferredDrag(module, loader, closePopup, dragEntry) : null;

        module.hook(dragEntry).intercept(chain -> {
            View icon = (View) chain.getArg(0);
            Object info = chain.getArg(2);
            Object options = chain.getArg(3);
            if (!enabled() || !bubble.isInstance(icon) || icon.getTag() != info
                    || !item.isInstance(info) || !isOnHome(icon, workspace, hotseat)
                    || options == null) return chain.proceed();

            try {
                if (itemType.getInt(info) == 0) {
                    if (deferred != null) {
                        if (deferred.show(icon, showPopup, chain.getArgs().toArray())) return null;
                    } else if (preDrag.get(options) == null) {
                        attachNativePopup(icon, options, showPopup, closePopup, createPreDrag, preDrag);
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "App popup setup failed", error);
            }
            return chain.proceed();
        });
        Log.i(TAG, "Workspace app popup hook installed: " + dragEntry.getDeclaringClass().getName());
    }

    private static void attachNativePopup(View icon, Object options, Method showPopup, Method closePopup,
                                          Method createPreDrag, Field preDrag) throws ReflectiveOperationException {
        Object popup = showPopup.invoke(null, icon);
        if (popup == null) return;
        try {
            Object condition = createPreDrag.invoke(popup, true);
            if (condition != null) {
                preDrag.set(options, condition);
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            closePopup.invoke(popup, false);
            throw error;
        }
        closePopup.invoke(popup, false);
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

    /** Older builds narrow the options field to the pinned-widget drag condition. */
    private static final class DeferredDrag {
        private final Class<?> dragLayer;
        private final Method dragEntry;
        private final Method closePopup;
        private final WeakHashMap<View, Gesture> gestures = new WeakHashMap<>();

        DeferredDrag(XposedModule module, ClassLoader loader, Method closePopup, Method dragEntry)
                throws ReflectiveOperationException {
            this.dragEntry = dragEntry;
            dragLayer = loader.loadClass(PREFIX + "dragndrop.DragLayer");
            this.closePopup = closePopup;
            Method dispatch = dragLayer.getMethod("dispatchTouchEvent", MotionEvent.class);
            if (!View.class.isAssignableFrom(dragLayer) || dispatch.getDeclaringClass() == View.class
                    || !dispatch.getDeclaringClass().getName().startsWith(PREFIX)
                    || dispatch.getReturnType() != boolean.class) {
                throw new NoSuchMethodException("launcher drag layer touch dispatch");
            }

            module.hook(dispatch).intercept(chain -> {
                if (dragLayer.isInstance(chain.getThisObject())) {
                    View layer = (View) chain.getThisObject();
                    onTouch(layer, (MotionEvent) chain.getArg(0));
                }
                return chain.proceed();
            });
        }

        boolean show(View icon, Method showPopup, Object[] args) throws ReflectiveOperationException {
            ViewParent parent = icon.getParent();
            while (parent != null && !dragLayer.isInstance(parent)) parent = parent.getParent();
            if (parent == null) return false;
            Gesture gesture = gestures.get((View) parent);
            if (gesture == null || gesture.dragArgs != null) return false;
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

        private void onTouch(View layer, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                gestures.remove(layer);
                if (enabled()) gestures.put(layer, new Gesture(event));
                return;
            }
            Gesture gesture = gestures.get(layer);
            if (gesture == null) return;
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                    || action == MotionEvent.ACTION_POINTER_DOWN) {
                gestures.remove(layer);
                if (action != MotionEvent.ACTION_UP) dismiss(gesture);
                return;
            }
            if (action != MotionEvent.ACTION_MOVE || gesture.dragArgs == null
                    || Math.hypot(event.getX() - gesture.x, event.getY() - gesture.y) <= gesture.threshold) {
                return;
            }
            View icon = (View) gesture.dragArgs[0];
            // Remove the pending gesture before re-entering the original workspace callback.
            gestures.remove(layer);
            dismiss(gesture);
            try {
                if (icon.isAttachedToWindow() && icon.getTag() == gesture.dragArgs[2]) {
                    dragEntry.invoke(null, gesture.dragArgs);
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Unable to resume workspace drag", error);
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
        final float x;
        final float y;
        int threshold;
        Object popup;
        Object[] dragArgs;

        Gesture(MotionEvent down) {
            x = down.getX();
            y = down.getY();
        }
    }
}
