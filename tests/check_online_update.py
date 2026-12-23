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
    public JSONObject(String s) {
        if (!s.equals("fixture")) throw new IllegalArgumentException("bad JSON");
        values = Map.of("versionName","1.6.1","versionCode",422,"downloadUrl","https://example.com/download");
    }
    public JSONObject(Map<String,Object> m) { values=m; }
    public Object get(String k) {
        if (!values.containsKey(k)) throw new IllegalArgumentException(k);
        return values.get(k);
    }
}""",
    "com/lijinmu/arashi/tools/Check.java": """package com.lijinmu.arashi.tools;
import java.util.Map;
import java.net.*;
import java.io.*;
import java.security.cert.Certificate;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.HttpsURLConnection;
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
    static final AtomicInteger requests = new AtomicInteger();
    static volatile CountDownLatch gate = new CountDownLatch(1);
    static volatile boolean fail = false;
    static class FakeConnection extends HttpsURLConnection {
        FakeConnection(URL u) { super(u); requests.incrementAndGet(); }
        public void connect() {}
        public void disconnect() {}
        public boolean usingProxy() { return false; }
        public String getCipherSuite() { return ""; }
        public Certificate[] getLocalCertificates() { return null; }
        public Certificate[] getServerCertificates() { return null; }
        public int getResponseCode() throws IOException {
            try { if (!gate.await(5,TimeUnit.SECONDS)) throw new IOException("timeout"); }
            catch (InterruptedException e) { throw new IOException(e); }
            return fail ? 503 : 200;
        }
        public InputStream getInputStream() { return new ByteArrayInputStream("fixture".getBytes()); }
    }
    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol -> protocol.equals("https") ? new URLStreamHandler() {
            protected URLConnection openConnection(URL u) { return new FakeConnection(u); }
        } : null);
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
        // Manual check works while disabled and despite a fresh automatic timestamp.
        prefs.putBoolean(OnlineUpdateChecker.ENABLED,false);
        var first = new CompletableFuture<OnlineUpdateChecker.UpdateInfo>();
        var second = new CompletableFuture<OnlineUpdateChecker.UpdateInfo>();
        OnlineUpdateChecker.checkNow(context,first::complete);
        OnlineUpdateChecker.checkNow(context,second::complete);
        gate.countDown();
        check(first.get(5,TimeUnit.SECONDS).versionCode==422);
        check(second.get(5,TimeUnit.SECONDS).versionCode==422);
        check(requests.get()==1);
        check(OnlineUpdateChecker.available(prefs)==null);
        // Another explicit check bypasses cooldown; failure isn't mistaken for cached success.
        fail = true;
        var failed = new CompletableFuture<OnlineUpdateChecker.UpdateInfo>();
        OnlineUpdateChecker.checkNow(context,failed::complete);
        check(failed.get(5,TimeUnit.SECONDS)==null);
        check(requests.get()==2);
        prefs.putBoolean(OnlineUpdateChecker.ENABLED,true);
        check(OnlineUpdateChecker.available(prefs).versionCode==422);
        OnlineUpdateChecker.checkIfDue(context);
        check(requests.get()==2);
        System.out.println("PASS: metadata, versionCode comparison, enabled switch, throttle, cache, manual bypass, coalescing and failure");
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
assert home.index("UpdateNotice(info)") < home.index("ModuleStatus(moduleStatus")
assert 'TextButton("确定", onDismiss' in home
assert 'TextButton("下载"' in home
dialog = home.split("internal fun UpdateVersionDialog(", 1)[1].split("@Composable", 1)[0]
assert 'a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl).normalizeScheme()))' in dialog
assert 'selector =' not in dialog and 'Intent.CATEGORY_APP_BROWSER' not in dialog
assert 'ActivityNotFoundException' in dialog and 'SecurityException' in dialog
assert settings.index('title = "自动检查更新"') < settings.index('ManualUpdatePreference(a)') < settings.index('Link("本地更新"')
assert 'title = "立即检查更新"' in settings and 'OnlineUpdateChecker.checkNow(a)' in settings
assert 'UpdateVersionDialog(a, it, showUpdate)' in settings
assert "Lifecycle.Event.ON_RESUME) OnlineUpdateChecker.checkIfDue(a)" in routes
print("PASS: homepage, settings order and lifecycle wiring")
