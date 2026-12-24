"""Fixture test for stock RRO discovery, selection, verification and failure restoration."""
from pathlib import Path
import subprocess
import shutil
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/src/main/java/com/lijinmu/arashi/tools/SystemIconShapes.java"
STUB = r'''
package com.lijinmu.arashi.tools;
import java.util.*;
final class RootShell {
    record Data(String category, String path, boolean mutable, boolean fabricated, String target) {}
    static final Map<String, Data> data = new LinkedHashMap<>();
    static final Set<String> enabled = new HashSet<>();
    static final List<String> writes = new ArrayList<>();
    static String fail;
    static final class Result {
        final boolean ok; final String output;
        Result(boolean ok, String output) { this.ok=ok; this.output=output; }
    }
    static Result run(String cmd) {
        if (cmd.equals("am get-current-user")) return new Result(true,"10\n");
        String[] p=cmd.split(" ");
        if (!p[4].equals("10")) throw new AssertionError(cmd);
        if (p[2].equals("list")) {
            StringBuilder b=new StringBuilder("android\n");
            for(String k:data.keySet()) b.append(enabled.contains(k)?"[x] ":"[ ] ").append(k).append('\n');
            b.append("[x] android:ArashiIosIconMask\n--- com.android.theme.icon.unavailable\n");
            return new Result(true,b.toString());
        }
        String name=p[5];
        Data d=data.get(name);
        if (d==null) throw new AssertionError(cmd);
        if(p[2].equals("dump")) return new Result(true,
            "  mPackageName..........: "+name+"\n"+
            "  mTargetPackageName....: "+d.target()+"\n"+
            "  mBaseCodePath.........: "+d.path()+"\n"+
            "  mCategory.............: "+d.category()+"\n"+
            "  mIsMutable............: "+d.mutable()+"\n"+
            "  mIsFabricated.........: "+d.fabricated()+"\n");
        writes.add(cmd);
        if(name.equals(fail)) { fail=null; return new Result(false,"test failure"); }
        if(p[2].equals("enable")) enabled.add(name);
        else if(p[2].equals("disable")) enabled.remove(name);
        else throw new AssertionError(cmd);
        return new Result(true,"");
    }
}
'''
TEST = r'''
package com.lijinmu.arashi.tools;
import java.util.*;
class TestShapes {
    static final String C="android.theme.customization.adaptive_icon_shape";
    static final String CIRCLE="com.android.theme.icon.circle", DROP="com.android.theme.icon.teardrop";
    static void add(String n,String c,String p,boolean m,boolean f,String t) {
        RootShell.data.put(n,new RootShell.Data(c,p,m,f,t));
    }
    static class MemoryStore implements SystemIconShapes.Store {
        final Map<String,String> values = new HashMap<>();
        int saves;
        public String load(String user) { return values.get(user); }
        public boolean save(String user,String value) {
            saves++;
            if(value==null) values.remove(user); else values.put(user,value);
            return true;
        }
    }
    static void check(boolean b) { if(!b) throw new AssertionError(); }
    public static void main(String[] args) {
        add(CIRCLE,C,"/product/overlay/Circle.apk",true,false,"android");
        add(DROP,C,"/system/overlay/Drop.apk",true,false,"android");
        add("vendor.color","android.theme.customization.accent_color","/vendor/overlay/Color.apk",true,false,"android");
        add("vendor.fixed",C,"/vendor/overlay/Fixed.apk",false,false,"android");
        add("third.party",C,"/data/app/Icon.apk",true,false,"android");
        add("third.fabricated",C,"/product/overlay/Fake.apk",true,true,"android");
        add("vendor.other",C,"/product/overlay/Other.apk",true,false,"com.other");
        RootShell.enabled.addAll(List.of(CIRCLE,"vendor.color","vendor.fixed","third.party"));
        var store=new MemoryStore();
        var first=SystemIconShapes.read(store);
        check(first.selectedPackage()==null);
        SystemIconShapes.select(store,"10",null);
        check(RootShell.writes.isEmpty() && store.saves==0 && RootShell.enabled.contains(CIRCLE));
        check(first.user().equals("10") && first.shapes().size()==2);
        check(first.shapes().get(0).enabled() && !first.shapes().get(1).enabled());
        var after=SystemIconShapes.select(store,"10",DROP);
        check(!after.shapes().get(0).enabled() && after.shapes().get(1).enabled());
        check(DROP.equals(SystemIconShapes.read(store).selectedPackage()));
        check(store.load("10")!=null && store.load("0")==null);
        check(RootShell.enabled.containsAll(List.of("vendor.color","vendor.fixed","third.party")));
        RootShell.fail=DROP;
        try { SystemIconShapes.select(store,"10",CIRCLE); throw new AssertionError("expected failure"); }
        catch(IllegalStateException expected) {}
        check(RootShell.enabled.contains(DROP) && !RootShell.enabled.contains(CIRCLE));
        SystemIconShapes.select(store,"10",null);
        check(!RootShell.enabled.contains(DROP) && RootShell.enabled.contains(CIRCLE));
        check(store.load("10")==null && SystemIconShapes.read(store).selectedPackage()==null);
        // An externally enabled original shape is never automatically disabled at default.
        RootShell.enabled.add(DROP);
        int noOpWrites=RootShell.writes.size();
        SystemIconShapes.select(store,"10",null);
        check(RootShell.writes.size()==noOpWrites && RootShell.enabled.contains(DROP));
        // Selecting a shape after default captures the newly observed state.
        SystemIconShapes.select(store,"10",CIRCLE);
        check(!RootShell.enabled.contains(DROP));
        SystemIconShapes.select(store,"10",null);
        check(RootShell.enabled.contains(CIRCLE) && RootShell.enabled.contains(DROP));
        int count=RootShell.writes.size();
        try { SystemIconShapes.select(store,"10","third.party"); throw new AssertionError("expected failure"); }
        catch(IllegalStateException expected) {}
        try { SystemIconShapes.select(store,"0",CIRCLE); throw new AssertionError("expected failure"); }
        catch(IllegalStateException expected) {}
        check(RootShell.writes.size()==count);
        check(RootShell.writes.stream().allMatch(s -> s.endsWith(CIRCLE) || s.endsWith(DROP)));
        RootShell.data.remove(CIRCLE); RootShell.data.remove(DROP);
        check(SystemIconShapes.read(store).shapes().isEmpty());
        System.out.println("Stock shape discovery, selection, default, rollback and exclusions passed");
    }
}
'''
with tempfile.TemporaryDirectory() as temp:
    base = Path(temp)
    (base / "RootShell.java").write_text(STUB)
    (base / "TestShapes.java").write_text(TEST)
    compiler = [shutil.which("javac")] if shutil.which("javac") else ["java", "com.sun.tools.javac.Main"]
    subprocess.run(compiler + ["-d", str(base), str(SOURCE), str(base/"RootShell.java"), str(base/"TestShapes.java")],check=True)
    subprocess.run(["java","-cp",str(base),"com.lijinmu.arashi.tools.TestShapes"],check=True)
