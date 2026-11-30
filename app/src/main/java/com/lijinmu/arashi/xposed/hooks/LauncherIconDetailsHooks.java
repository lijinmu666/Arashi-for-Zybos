package com.lijinmu.arashi.xposed.hooks;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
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
                if (!ConfigManager.isEnabledCached(HookConfig.KEY_IOS_SYSTEM_ICON_MASK)) return chain.proceed();
                Drawable original = (Drawable) Reflect.callMethod(view, "getDrawable");
                if (original == null) return chain.proceed();
                Rect bounds = new Rect(original.getBounds());
                if (bounds.isEmpty()) return chain.proceed();
                Canvas canvas = (Canvas) chain.getArg(0);
                int save = canvas.save();
                try {
                    canvas.clipPath(IosIconDrawable.maskFor(new RectF(bounds)));
                    return chain.proceed();
                } finally { canvas.restoreToCount(save); }
            });
        } catch (Throwable error) { Log.w(TAG, "Recent-task icon hook unavailable", error); }
    }

    private static void updateRecentRadius(View view) {
        try {
            if (ConfigManager.isEnabledCached(HookConfig.KEY_IOS_SYSTEM_ICON_MASK)) {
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
}
