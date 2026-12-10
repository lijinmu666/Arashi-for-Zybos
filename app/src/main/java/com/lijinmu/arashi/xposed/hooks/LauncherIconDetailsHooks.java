package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewParent;
import android.content.ComponentName;
import android.util.Log;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

/** Mask the current task artwork; never reload or cache a package's default icon. */
final class LauncherIconDetailsHooks {
    private static final String TAG = "[Arashi-Icons]";
    private static final Map<View, RecentCard> RECENT_CARDS = new WeakHashMap<>();
    private static final class RecentCard {
        final float radius;
        final android.content.res.ColorStateList color;
        RecentCard(float radius, android.content.res.ColorStateList color) {
            this.radius = radius;
            this.color = color;
        }
    }
    private LauncherIconDetailsHooks() {}

    static void hookLauncher(XposedModule module, ClassLoader loader, boolean launcher3) {
        try {
            Class<?> iconView = Class.forName("com.android.quickstep.views.IconView", false, loader);
            Method draw = Reflect.findMethodExact(iconView, "onDraw", Canvas.class);
            if (draw != null) module.hook(draw).intercept(chain -> {
                View view = (View) chain.getThisObject();
                if (launcher3) updateRecentRadius(view);
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) return chain.proceed();
                Drawable original = (Drawable) Reflect.callMethod(view, "getDrawable");
                if (original == null) return chain.proceed();
                Rect bounds = new Rect(original.getBounds());
                if (bounds.isEmpty()) return chain.proceed();
                Canvas canvas = (Canvas) chain.getArg(0);
                try {
                    Object task = findTask(view, launcher3);
                    ComponentName component = componentOf(task);
                    if (component != null) {
                        Object key = LauncherIconHooks.field(task, "key");
                        int userId = ((Number) LauncherIconHooks.field(key, "userId")).intValue();
                        LauncherIconHooks.bind(original, view.getContext(), new TaskBinding(component, userId));
                        IosIconDrawable styled = LauncherIconHooks.styled(original);
                        if (styled != null) {
                            styled.setBounds(bounds);
                            styled.setAlpha(original.getAlpha());
                            styled.setColorFilter(original.getColorFilter());
                            styled.draw(canvas);
                            return null;
                        }
                    }
                } catch (Exception error) { Log.w(TAG, "Task artwork unavailable", error); }
                int save = canvas.save();
                try {
                    canvas.clipPath(IosIconDrawable.maskFor(new RectF(bounds)));
                    return chain.proceed();
                } finally { canvas.restoreToCount(save); }
            });
        } catch (Throwable error) { Log.w(TAG, "Recent-task icon hook unavailable", error); }
    }

    private static final class TaskBinding {
        final android.content.Intent intent;
        final android.os.UserHandle user;
        TaskBinding(ComponentName component, int userId) {
            intent = new android.content.Intent().setComponent(component);
            // UserHandle.of is hidden from the public Android SDK.
            user = android.os.UserHandle.getUserHandleForUid(Math.multiplyExact(userId, 100000));
        }
    }

    private static Object findTask(View icon, boolean launcher3) throws Exception {
        for (ViewParent parent = icon.getParent(); parent instanceof View; parent = parent.getParent()) {
            if (!isTaskView(parent.getClass())) continue;
            if (!launcher3 && Reflect.findMethodExact(parent.getClass(), "getTaskIdAttributeContainers") != null) {
                Object containers = Reflect.callMethod(parent, "getTaskIdAttributeContainers");
                if (containers instanceof Object[]) {
                    for (Object container : (Object[]) containers) {
                        if (container == null) continue;
                        boolean matches = false;
                        Object task = null;
                        for (java.lang.reflect.Field field : container.getClass().getDeclaredFields()) {
                            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                            field.setAccessible(true);
                            Object value = field.get(container);
                            if (value == icon) matches = true;
                            if (value != null && value.getClass().getName().equals(
                                    "com.android.systemui.shared.recents.model.Task")) task = value;
                        }
                        if (matches) return task;
                    }
                    if (((Object[]) containers).length > 1) return null;
                }
            }
            return Reflect.callMethod(parent, "getTask");
        }
        return null;
    }

    private static void updateRecentRadius(View view) {
        try {
            if (ConfigManager.isEnabledCached(HookConfig.KEY_IOS_ICONS)) {
                float radius = ((Number) Reflect.callMethod(view, "getRadius")).floatValue();
                android.content.res.ColorStateList color = (android.content.res.ColorStateList)
                        Reflect.callMethod(view, "getCardBackgroundColor");
                RecentCard previous = RECENT_CARDS.get(view);
                if (previous == null || radius != 0f) {
                    RECENT_CARDS.put(view, new RecentCard(radius,
                            previous == null ? color : previous.color));
                }
                if (radius != 0f) Reflect.callMethod(view, "setRadius", 0f);
                if (color.getDefaultColor() != 0) view.getClass().getMethod("setCardBackgroundColor", int.class).invoke(view, 0);
            } else {
                RecentCard original = RECENT_CARDS.remove(view);
                if (original != null) {
                    Reflect.callMethod(view, "setRadius", original.radius);
                    view.getClass().getMethod("setCardBackgroundColor",
                            android.content.res.ColorStateList.class).invoke(view, original.color);
                }
            }
        } catch (Exception error) { Log.w(TAG, "Unable to update recent-task corner clipping", error); }
    }
    private static boolean isTaskView(Class<?> type) {
        for (; type != null; type = type.getSuperclass()) {
            if (type.getName().equals("com.android.quickstep.views.TaskView")) return true;
        }
        return false;
    }

    private static ComponentName componentOf(Object task) throws Exception {
        if (task == null) return null;
        Object key = LauncherIconHooks.field(task, "key");
        Object component = key == null ? null : Reflect.callMethod(key, "getComponent");
        if (!(component instanceof ComponentName)) component = Reflect.callMethod(task, "getTopComponent");
        return component instanceof ComponentName ? (ComponentName) component : null;
    }
}
