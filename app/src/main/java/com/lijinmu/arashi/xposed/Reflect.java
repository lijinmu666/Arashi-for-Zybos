package com.lijinmu.arashi.xposed;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.ConcurrentHashMap;

public final class Reflect {

private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Holder>> FIELD_CACHE = new ConcurrentHashMap<>();

private static final class Holder {
        final Field field;

        Holder(Field field) {
            this.field = field;
        }
    }

    private Reflect() {
    }

    public static Class<?> findClass(String name, ClassLoader cl) throws ClassNotFoundException {
        return Class.forName(name, false, cl);
    }

    public static Method findMethodExact(Class<?> clazz, String name, Class<?>... params) {
        Class<?> c = clazz;
        while (c != null) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    public static Object getStaticObjectField(Class<?> clazz, String name) {
        Field f = lookupField(clazz, name);
        if (f == null) {
            return null;
        }
        try {
            return f.get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

public static boolean setStaticObjectField(Class<?> clazz, String name, Object value) {
        Field f = lookupField(clazz, name);
        if (f == null) {
            return false;
        }
        try {
            f.set(null, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Object getObjectField(Object instance, String name) {
        if (instance == null) {
            return null;
        }
        Field f = lookupField(instance.getClass(), name);
        if (f == null) {
            return null;
        }
        try {
            return f.get(instance);
        } catch (Throwable ignored) {
            return null;
        }
    }

private static Field lookupField(Class<?> clazz, String name) {
        if (clazz == null || name == null) {
            return null;
        }
        // Class identity includes the defining loader; names alone collide across loaders.
        ConcurrentHashMap<String, Holder> fields = FIELD_CACHE.computeIfAbsent(
                clazz, ignored -> new ConcurrentHashMap<>());
        Holder holder = fields.computeIfAbsent(name, k -> {
            for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return new Holder(f);
                } catch (NoSuchFieldException ignored) {
                } catch (Throwable ignored) {
                    break;
                }
            }
            return new Holder(null);
        });
        return holder.field;
    }

    public static Constructor<?>[] getDeclaredConstructors(Class<?> clazz) {
        try {
            Constructor<?>[] cs = clazz.getDeclaredConstructors();
            for (Constructor<?> c : cs) {
                c.setAccessible(true);
            }
            return cs;
        } catch (Throwable t) {
            return new Constructor<?>[0];
        }
    }

public static Object defaultReturnValue(Class<?> returnType) {
        if (returnType == void.class) {
            return null;
        }
        if (returnType == boolean.class) {
            return Boolean.FALSE;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == float.class) {
            return 0f;
        }
        if (returnType == double.class) {
            return 0d;
        }
        if (returnType == short.class) {
            return (short) 0;
        }
        if (returnType == byte.class) {
            return (byte) 0;
        }
        if (returnType == char.class) {
            return (char) 0;
        }
        return null;
    }

    public static Object callMethod(Object instance, String name, Object... args)
            throws Exception {
        if (instance == null) {
            return null;
        }
        Method m = findMethodByArgs(instance.getClass(), name, args, false);
        if (m == null) {
            throw new NoSuchMethodException(name);
        }
        m.setAccessible(true);
        return m.invoke(instance, args);
    }

public static Object callStaticMethod(Class<?> clazz, String name, Object... args)
            throws Exception {
        Method m = findMethodByArgs(clazz, name, args, true);
        if (m == null) {
            throw new NoSuchMethodException(name);
        }
        m.setAccessible(true);
        return m.invoke(null, args);
    }

    private static Method findMethodByArgs(Class<?> clazz, String name, Object[] args, boolean isStatic) {
        int count = args == null ? 0 : args.length;
        Method best = null;
        int bestScore = Integer.MAX_VALUE;
        for (Class<?> owner = clazz; owner != null; owner = owner.getSuperclass()) {
            for (Method method : owner.getDeclaredMethods()) {
                Class<?>[] parameters = method.getParameterTypes();
                if (!method.getName().equals(name) || parameters.length != count
                        || Modifier.isStatic(method.getModifiers()) != isStatic) continue;
                int score = 0;
                for (int i = 0; i < count; i++) {
                    int match = argumentScore(parameters[i], args[i]);
                    if (match < 0) { score = Integer.MAX_VALUE; break; }
                    score += match;
                }
                if (score < bestScore || (score == bestScore && best != null
                        && moreSpecific(parameters, best.getParameterTypes()))) {
                    best = method;
                    bestScore = score;
                }
            }
        }
        return best;
    }

    private static int argumentScore(Class<?> type, Object value) {
        if (value == null) return type.isPrimitive() ? -1 : 10;
        Class<?> actual = value.getClass();
        if (actual == type) return 0;
        if (!type.isPrimitive()) return type.isAssignableFrom(actual) ? 5 : -1;
        if (type == boolean.class) return actual == Boolean.class ? 1 : -1;
        if (type == char.class) return actual == Character.class ? 1 : -1;
        // Method.invoke permits unboxing followed by primitive widening, never narrowing.
        String targets;
        if (actual == Byte.class) targets = "BSIJFD";
        else if (actual == Short.class) targets = "SIJFD";
        else if (actual == Character.class) targets = "CIJFD";
        else if (actual == Integer.class) targets = "IJFD";
        else if (actual == Long.class) targets = "JFD";
        else if (actual == Float.class) targets = "FD";
        else if (actual == Double.class) targets = "D";
        else return -1;
        char code = type == byte.class ? 'B' : type == short.class ? 'S' : type == int.class ? 'I'
                : type == long.class ? 'J' : type == float.class ? 'F' : type == double.class ? 'D' : '?';
        int distance = targets.indexOf(code);
        return distance < 0 ? -1 : 1 + distance;
    }

    private static boolean moreSpecific(Class<?>[] candidate, Class<?>[] current) {
        boolean strict = false;
        for (int i = 0; i < candidate.length; i++) {
            if (candidate[i] == current[i]) continue;
            if (!current[i].isAssignableFrom(candidate[i])) return false;
            strict = true;
        }
        return strict;
    }
}
