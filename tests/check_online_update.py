"""JVM checks for online update version policy, validation and persisted throttling."""
from pathlib import Path
import subprocess
import shutil
import tempfile

ROOT = Path(__file__).resolve().parents[1]
stubs = {
    "android/content/Context.java": """package android.content;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public Context getApplicationContext() { return this; }
    public final SharedPreferences prefs = new SharedPreferences();
    public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
}""",
    "android/content/SharedPreferences.java": """package android.content;
import java.util.concurrent.ConcurrentHashMap;
public class SharedPreferences {
    private final ConcurrentHashMap<String, Object> values = new ConcurrentHashMap<>();
    public boolean getBoolean(String k, boolean d) { return (Boolean) values.getOrDefault(k,d); }
    public long getLong(String k,long d) { return (Long) values.getOrDefault(k,d); }
    public int getInt(String k,int d) { return (Integer) values.getOrDefault(k,d); }
    public String getString(String k,String d) { return (String) values.getOrDefault(k,d); }
    public SharedPreferences edit() { return this; }
    public SharedPreferences putBoolean(String k,boolean v) { values.put(k,v); return this; }
    public SharedPreferences putLong(String k,long v) { values.put(k,v); return this; }
    public SharedPreferences putInt(String k,int v) { values.put(k,v); return this; }
    public SharedPreferences putString(String k,String v) { values.put(k,v); return this; }
    public void apply() {}
}""",
    "android/util/Log.java": """package android.util;
public class Log { public static int w(String t,String m,Throwable e) {return 0;} }""",
    "com/lijinmu/arashi/BuildConfig.java": """package com.lijinmu.arashi;
public class BuildConfig { public static final int VERSION_CODE = 421; }""",
    # Test the application's schema validation against typed JSON values; Android supplies
    # the real JSONObject parser at runtime.
    "org/json/JSONObject.java": """package org.json;
import java.util.Map;
public class JSONObject {
    private final Map<String,Object> values;
    public JSONObject(String s) { throw new UnsupportedOperationException(); }
    public JSONObject(Map<String,Object> m) { values=m; }
    public Object get(String k) {
        if (!values.containsKey(k)) throw new IllegalArgumentException(k);
        return values.get(k);
    }
}""",
    "com/lijinmu/arashi/tools/Check.java": """package com.lijinmu.arashi.tools;
import java.util.Map;
import android.content.Context;
import org.json.JSONObject;
public class Check {
    static void check(boolean pass) { if (!pass) throw new AssertionError(); }
    static JSONObject json(Object name,Object code,Object url) {
        return new JSONObject(Map.of("versionName",name,"versionCode",code,"downloadUrl",url));
    }
    static void reject(JSONObject json) throws Exception {
        try { OnlineUpdateChecker.parse(json); } catch (IllegalArgumentException expected) {return;}
        throw new AssertionError("Invalid metadata accepted");
    }
    public static void main(String[] args) throws Exception {
        var context = new Context();
        var prefs = OnlineUpdateChecker.preferences(context);
        String url = "https://github.com/lijinmu666/Arashi-for-Zybos/releases";
        var info = OnlineUpdateChecker.parse(json("1.6.1",422,url));
        check(info.versionCode==422 && info.versionName.equals("1.6.1") && info.downloadUrl.equals(url));
        for (Object invalid : new Object[]{0,-1,1.5,2147483648L,"422"})
            reject(json("1.6.1",invalid,url));
        reject(json("",422,url));
        reject(json("1.6.1",422,"intent://test"));
        reject(json("1.6.1",422,"https://"));
        reject(json("1.6.1",422,"https://name@host.com"));
        reject(new JSONObject(Map.of("versionName","1.6.1","versionCode",422)));
        check(OnlineUpdateChecker.isEnabled(prefs));
        check(OnlineUpdateChecker.available(prefs)==null);
        prefs.putString("version_name","1.6.1").putString("download_url",url);
        for (int code : new int[]{420,421,422}) {
            prefs.putInt("version_code",code);
            check((OnlineUpdateChecker.available(prefs)!=null)==(code>421));
        }
        prefs.putBoolean(OnlineUpdateChecker.ENABLED,false);
        check(OnlineUpdateChecker.available(prefs)==null);
        OnlineUpdateChecker.checkIfDue(context);
        check(prefs.getLong("last_check",0)==0);
        long now = 2000000;
        check(OnlineUpdateChecker.due(now,0));
        check(!OnlineUpdateChecker.due(now,now));
        check(!OnlineUpdateChecker.due(now,now-1799999));
        check(OnlineUpdateChecker.due(now,now-1800000));
        check(OnlineUpdateChecker.due(now,now+1));
        prefs.putBoolean(OnlineUpdateChecker.ENABLED,true).putLong("last_check",System.currentTimeMillis());
        long previous = prefs.getLong("last_check",0);
        OnlineUpdateChecker.checkIfDue(context);
        check(prefs.getLong("last_check",0)==previous);
        check(OnlineUpdateChecker.available(prefs).versionCode==422);
        System.out.println("PASS: metadata, versionCode comparison, enabled switch, 30-minute throttle and cache");
    }
}""",
}
with tempfile.TemporaryDirectory() as directory:
    temp = Path(directory)
    for filename, source in stubs.items():
        path = temp / filename
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source)
    checker = ROOT / "app/src/main/java/com/lijinmu/arashi/tools/OnlineUpdateChecker.java"
    compiler = ["javac"] if shutil.which("javac") else ["java", "com.sun.tools.javac.Main"]
    subprocess.run([*compiler, "-d", str(temp / "classes"), *map(str, temp.rglob("*.java")), str(checker)], check=True)
    subprocess.run(["java", "-cp", str(temp / "classes"), "com.lijinmu.arashi.tools.Check"], check=True)

ui = ROOT / "app/src/main/kotlin/com/lijinmu/arashi/ui"
home = (ui / "HomePage.kt").read_text()
settings = (ui / "PreferencePages.kt").read_text()
routes = (ui / "ArashiRoutes.kt").read_text()
assert home.index("UpdateNotice(info)") < home.index("ModuleStatus(active")
assert 'TextButton("确定", { showUpdate = false }' in home
assert 'TextButton("下载"' in home and 'Uri.parse(info.downloadUrl)' in home
assert settings.index('title = "自动检查更新"') < settings.index('Link("本地更新"')
assert "Lifecycle.Event.ON_RESUME) OnlineUpdateChecker.checkIfDue(a)" in routes
print("PASS: homepage, settings order and lifecycle wiring")
