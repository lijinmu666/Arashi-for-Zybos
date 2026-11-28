import com.lijinmu.arashi.xposed.Reflect;
import java.io.InputStream;

/** Uses real overloads and separately defined classes, not Android test doubles. */
public final class ReflectCheck {
    public static class Fixture {
        private String value;
        private static String shared;
        public Fixture(String value) { this.value = value; shared = value; }
    }
    public static class Parent {
        private String choose(String value) { return "string:" + value; }
    }
    public static class Overloads extends Parent {
        private String choose(Integer value) { return "integer:" + value; }
        private String reference(Object value) { return "object"; }
        private String reference(CharSequence value) { return "sequence"; }
        private String reference(String value) { return "string"; }
        private String number(long value) { return "long:" + value; }
        private String number(boolean value) { return "boolean:" + value; }
        private String primitive(int value) { return "int"; }
        private String primitive(boolean value) { return "boolean"; }
        private String staticOnly(Integer value) { return "instance"; }
        private static String staticOnly(String value) { return "static"; }
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    private static Class<?> separate(byte[] bytes) throws Exception {
        return new ClassLoader(null) {
            Class<?> define() { return defineClass(Fixture.class.getName(), bytes, 0, bytes.length); }
        }.define();
    }
    public static void main(String[] args) throws Exception {
        String resource = "/" + Fixture.class.getName().replace('.', '/') + ".class";
        byte[] bytes;
        try (InputStream input = ReflectCheck.class.getResourceAsStream(resource)) {
            bytes = input.readAllBytes();
        }
        Class<?> first = separate(bytes), second = separate(bytes);
        Object one = first.getConstructor(String.class).newInstance("first");
        Object two = second.getConstructor(String.class).newInstance("second");
        check("first".equals(Reflect.getObjectField(one, "value")));
        check("second".equals(Reflect.getObjectField(two, "value")));
        check("first".equals(Reflect.getStaticObjectField(first, "shared")));
        check("second".equals(Reflect.getStaticObjectField(second, "shared")));
        check(Reflect.setStaticObjectField(second, "shared", "updated"));
        check("first".equals(Reflect.getStaticObjectField(first, "shared")));
        check(Reflect.getObjectField(two, "missing") == null);
        check(Reflect.getObjectField(one, "missing") == null);

        Overloads target = new Overloads();
        check("string:test".equals(Reflect.callMethod(target, "choose", "test")));
        check("integer:2".equals(Reflect.callMethod(target, "choose", 2)));
        check("string".equals(Reflect.callMethod(target, "reference", "test")));
        check("string".equals(Reflect.callMethod(target, "reference", (Object) null)));
        check("long:2".equals(Reflect.callMethod(target, "number", 2)));
        check("boolean:true".equals(Reflect.callMethod(target, "number", true)));
        check("static".equals(Reflect.callStaticMethod(Overloads.class, "staticOnly", "test")));
        for (Object invalid : new Object[] {null, "string", 2.5d}) {
            try {
                Reflect.callMethod(target, "primitive", invalid);
                throw new AssertionError("Incompatible argument accepted");
            } catch (NoSuchMethodException expected) { }
        }
        System.out.println("Reflection: loader isolation, inherited overloads, null, primitives and static calls passed");
    }
}
