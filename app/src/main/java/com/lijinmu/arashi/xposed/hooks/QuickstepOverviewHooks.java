package com.lijinmu.arashi.xposed.hooks;

import android.content.res.TypedArray;
import android.content.res.ColorStateList;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import com.lijinmu.arashi.xposed.BehaviorCompatibility;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;
import java.lang.reflect.Method;
import io.github.libxposed.api.XposedModule;

/** Restore retained Quickstep controls; let its tablet layout and animation own their state. */
public final class QuickstepOverviewHooks {
    private static final String TAG = "[Arashi-Overview]";
    private QuickstepOverviewHooks() {}

    static boolean enabled() {
        return ConfigManager.isEnabledCached(HookConfig.KEY_RESTORE_OVERVIEW);
    }

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        if (!BehaviorCompatibility.isLauncherLongPressSupported()) return;
        hookAfter(module, loader, "TaskView", "onFinishInflate", QuickstepOverviewHooks::restoreTask);
        hookAfter(module, loader, "OverviewActionsView", "onFinishInflate", QuickstepOverviewHooks::restoreActions);
        try {
            Class<?> recents = loader.loadClass("com.android.quickstep.views.RecentsView");
            for (Method method : recents.getDeclaredMethods()) {
                if (method.getName().equals("init") && method.getReturnType() == void.class) {
                    module.hook(method).intercept(chain -> {
                        Object result = chain.proceed();
                        if (enabled()) {
                            try { restoreRecents(chain.getThisObject()); }
                            catch (ReflectiveOperationException | RuntimeException error) {
                                Log.w(TAG, "Unable to restore overview controls", error);
                            }
                        }
                        return result;
                    });
                    module.deoptimize(method);
                }
            }
            Method scroll = Reflect.findMethodExact(recents, "setDisallowScrollToClearAll", boolean.class);
            if (scroll != null) {
                module.hook(scroll).intercept(chain -> enabled()
                        ? chain.proceed(new Object[] { false }) : chain.proceed());
                module.deoptimize(scroll);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Overview scroll hook unavailable", error);
        }
    }

    private interface Restore { void apply(Object owner) throws ReflectiveOperationException; }

    private static void hookAfter(XposedModule module, ClassLoader loader, String type,
                                  String name, Restore restore) {
        try {
            Class<?> owner = loader.loadClass("com.android.quickstep.views." + type);
            // Never hook the inherited framework View inflater for the whole process.
            Method method = owner.getDeclaredMethod(name);
            module.hook(method).intercept(chain -> {
                Object result = chain.proceed();
                if (enabled()) {
                    try { restore.apply(chain.getThisObject()); }
                    catch (ReflectiveOperationException | RuntimeException error) {
                        Log.w(TAG, "Unable to restore " + type, error);
                    }
                }
                return result;
            });
            module.deoptimize(method);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Overview view hook unavailable: " + type, error);
        }
    }

    static void restoreTask(Object task) {
        Object title = Reflect.getObjectField(task, "title_tv");
        if (title instanceof View) ((View) title).setVisibility(View.GONE);
    }

    static void restoreActions(Object owner) {
        if (!(owner instanceof View)) return;
        View root = (View) owner;
        visibility(root, "action_buttons", View.VISIBLE);
        visibility(root, "action_screenshot", View.VISIBLE);
        // A12 retains screenshot/share, while A14 retains screenshot/split.
        visibility(root, "action_share", View.VISIBLE);
        visibility(root, "clear_all_btn", View.GONE);
        // Split visibility, disabled flags, content alpha and gesture transitions
        // remain under Quickstep's native state controllers.
    }

    static void restoreRecents(Object recents) throws ReflectiveOperationException {
        Object actions = Reflect.getObjectField(recents, "mActionsView");
        if (actions != null) restoreActions(actions);
        Object clear = Reflect.getObjectField(recents, "mClearAllButton");
        if (clear instanceof TextView) {
            TextView button = (TextView) clear;
            // A14's XML hides the native button; A12 makes its label transparent.
            TypedArray theme = button.getContext().obtainStyledAttributes(new int[] { android.R.attr.textColorPrimary });
            try {
                ColorStateList color = theme.getColorStateList(0);
                if (color != null) button.setTextColor(color);
            } finally { theme.recycle(); }
            button.setVisibility(View.VISIBLE);
        }
        Method scroll = Reflect.findMethodExact(recents.getClass(), "setDisallowScrollToClearAll", boolean.class);
        if (scroll != null) scroll.invoke(recents, false);
    }

    private static void visibility(View root, String name, int value) {
        int id = root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
        View child = id == 0 ? null : root.findViewById(id);
        if (child != null) child.setVisibility(value);
    }
}
