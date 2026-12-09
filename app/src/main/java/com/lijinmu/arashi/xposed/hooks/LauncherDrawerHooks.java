package com.lijinmu.arashi.xposed.hooks;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.util.Log;
import android.view.View;

import com.lijinmu.arashi.xposed.BehaviorCompatibility;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.HookConfig;
import com.lijinmu.arashi.xposed.Reflect;

import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.WeakHashMap;

/** Reconnect the native HOME -> ALL_APPS gesture without replacing the drawer UI. */
public final class LauncherDrawerHooks {
    private static final String TAG = "[Arashi-Drawer]";
    private LauncherDrawerHooks() {}

    public static void hookLauncher(XposedModule module, ClassLoader loader) {
        if (Build.VERSION.SDK_INT != 34 || !BehaviorCompatibility.isLauncherLongPressSupported()) return;
        try {
            Class<?> layer = loader.loadClass("com.android.launcher3.dragndrop.DragLayer");
            Class<?> drawer = loader.loadClass("com.android.launcher3.allapps.ActivityAllAppsContainerView");
            Method recreate = layer.getDeclaredMethod("recreateControllers");
            Map<Method, Map<Object, WeakReference<Activity>>> registered = new HashMap<>();
            Map<Class<?>, States> states = new HashMap<>();
            module.hook(recreate).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    Context context = ((View) chain.getThisObject()).getContext();
                    while (context instanceof ContextWrapper && !(context instanceof Activity)) {
                        Context base = ((ContextWrapper) context).getBaseContext();
                        if (base == context) break;
                        context = base;
                    }
                    if (!(context instanceof Activity)) return result;
                    Activity activity = (Activity) context;
                    Object[] controllers = (Object[]) Reflect.getObjectField(chain.getThisObject(), "mControllers");
                    if (controllers == null) return result;
                    for (Object controller : controllers) {
                        if (controller == null) continue;
                        for (Class<?> type = controller.getClass(); type != null && type != Object.class;
                                type = type.getSuperclass()) {
                            for (Method method : type.getDeclaredMethods()) {
                                Class<?>[] parameters = method.getParameterTypes();
                                // Obfuscated getTargetState(State, boolean) keeps this signature.
                                if (Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers())
                                        || parameters.length != 2 || parameters[1] != boolean.class
                                        || parameters[0].isPrimitive() || parameters[0] != method.getReturnType()) continue;
                                Map<Object, WeakReference<Activity>> owners = registered.get(method);
                                if (owners == null) {
                                    owners = new WeakHashMap<>();
                                    registered.put(method, owners);
                                    Map<Object, WeakReference<Activity>> targets = owners;
                                    Set<String> routes = new HashSet<>();
                                    Log.i(TAG, "Observing selector " + method);
                                    module.hook(method).intercept(gesture -> {
                                        Object nativeTarget = gesture.proceed();
                                        WeakReference<Activity> reference = targets.get(gesture.getThisObject());
                                        Activity owner = reference == null ? null : reference.get();
                                        Object current = gesture.getArg(0);
                                        boolean enabled = ConfigManager.isEnabledCached(HookConfig.KEY_LAUNCHER_DRAWER);
                                        String route = "Selector " + gesture.getThisObject().getClass().getName()
                                                + ", enabled=" + enabled + ", owner=" + (owner != null)
                                                + ", upward=" + gesture.getArg(1) + ", from=" + stateName(current)
                                                + ", nativeTarget=" + stateName(nativeTarget);
                                        if (routes.size() < 32 && routes.add(route)) {
                                            Log.i(TAG, route);
                                            if (owner != null) logDrawer(owner, drawer);
                                        }
                                        if (owner == null || !enabled
                                                || !Boolean.TRUE.equals(gesture.getArg(1)) || nativeTarget != current) {
                                            return nativeTarget;
                                        }
                                        try {
                                            Class<?> stateType = method.getReturnType();
                                            States resolved = states.get(stateType);
                                            if (resolved == null) {
                                                resolved = resolveStates(stateType, owner, drawer);
                                                states.put(stateType, resolved);
                                                Log.i(TAG, "Native drawer state resolved: " + resolved.allApps.getClass().getName());
                                            }
                                            if (current != resolved.home) return nativeTarget;
                                            // A vertical drawer controller stays in ALL_APPS on upward drag
                                            // and returns HOME on downward drag. Navbar/quick-switch controllers
                                            // can also return HOME when disabled; do not repurpose those.
                                            if (gesture.proceed(new Object[] { resolved.allApps, true }) != resolved.allApps
                                                    || gesture.proceed(new Object[] { resolved.allApps, false }) != resolved.home) {
                                                return nativeTarget;
                                            }
                                            Log.i(TAG, "Routing HOME to ALL_APPS");
                                            return resolved.allApps;
                                        } catch (ReflectiveOperationException | RuntimeException error) {
                                            Log.w(TAG, "Unable to resolve native drawer states", error);
                                            return nativeTarget;
                                        }
                                    });
                                    module.deoptimize(method);
                                }
                                owners.put(controller, new WeakReference<>(activity));
                            }
                            // State selectors can be inlined into the detector and animation setup.
                            for (Method method : type.getDeclaredMethods()) {
                                if (!Modifier.isAbstract(method.getModifiers()) && !Modifier.isNative(method.getModifiers())) {
                                    module.deoptimize(method);
                                }
                            }
                        }
                    }
                    Log.i(TAG, "Native drawer gesture selectors registered: " + registered.size());
                } catch (RuntimeException error) {
                    Log.w(TAG, "Unable to register native drawer gestures", error);
                }
                return result;
            });
            module.deoptimize(recreate);
            Log.i(TAG, "Drawer hook installed");
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Drawer hook unavailable", error);
        }
    }

    private static String stateName(Object state) {
        return state == null ? "null" : state.getClass().getName() + "@"
                + Integer.toHexString(System.identityHashCode(state));
    }

    private static void logDrawer(Object launcher, Class<?> drawerType) {
        try {
            for (Class<?> type = launcher.getClass(); type != null; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || !drawerType.isAssignableFrom(field.getType())) continue;
                    field.setAccessible(true);
                    Object value = field.get(launcher);
                    if (value instanceof View) {
                        View view = (View) value;
                        logDrawerView(view);
                        view.postDelayed(() -> logDrawerView(view), 750);
                    } else {
                        Log.i(TAG, "Drawer field " + field.getName() + "=" + stateName(value));
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Unable to read drawer visibility", error);
        }
    }

    private static void logDrawerView(View view) {
        Log.i(TAG, "Drawer " + view.getClass().getName() + ", visibility=" + view.getVisibility()
                + ", alpha=" + view.getAlpha() + ", y=" + view.getTranslationY()
                + ", size=" + view.getWidth() + "x" + view.getHeight()
                + ", parent=" + (view.getParent() == null ? "null" : view.getParent().getClass().getName()));
    }

    static States resolveStates(Class<?> stateType, Object launcher, Class<?> drawerType)
            throws ReflectiveOperationException {
        Object drawer = null;
        for (Class<?> type = launcher.getClass(); type != null && drawer == null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && drawerType.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    Object value = field.get(launcher);
                    if (value != null) {
                        if (drawer != null && drawer != value) throw new NoSuchFieldException("Ambiguous drawer");
                        drawer = value;
                    }
                }
            }
        }
        if (drawer == null) throw new NoSuchFieldException("Launcher drawer");
        Object description = drawerType.getMethod("getDescription").invoke(drawer);
        if (!(description instanceof String) || ((String) description).isEmpty()) {
            throw new NoSuchMethodException("Drawer description");
        }
        Method describeState = null;
        for (Method method : stateType.getMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) && method.getReturnType() == String.class
                    && method.getParameterCount() == 1 && method.getParameterTypes()[0].isInstance(launcher)) {
                if (describeState != null) throw new NoSuchMethodException("Ambiguous state description");
                describeState = method;
            }
        }
        if (describeState == null) throw new NoSuchMethodException("State description");
        Object allApps = null;
        for (Field field : stateType.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || !stateType.isAssignableFrom(field.getType())) continue;
            field.setAccessible(true);
            Object candidate = field.get(null);
            if (candidate != null && description.equals(describeState.invoke(candidate, launcher))) {
                if (allApps != null && allApps != candidate) throw new NoSuchFieldException("Ambiguous ALL_APPS state");
                allApps = candidate;
            }
        }
        if (allApps == null) throw new NoSuchFieldException("ALL_APPS state");
        Method history = null;
        for (Method method : allApps.getClass().getDeclaredMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) && method.getReturnType() == stateType
                    && method.getParameterCount() == 1 && method.getParameterTypes()[0] == stateType) {
                if (history != null) throw new NoSuchMethodException("Ambiguous state history");
                history = method;
            }
        }
        if (history == null) throw new NoSuchMethodException("ALL_APPS history");
        history.setAccessible(true);
        Object home = history.invoke(allApps, new Object[] { null });
        if (home == null || home == allApps) throw new NoSuchFieldException("HOME state");
        return new States(home, allApps);
    }

    static final class States {
        final Object home;
        final Object allApps;
        States(Object home, Object allApps) {
            this.home = home;
            this.allApps = allApps;
        }
    }
}
