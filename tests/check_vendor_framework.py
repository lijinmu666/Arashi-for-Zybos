"""Exercise vendor gates and identity/permission boundaries with the real interceptors."""
import ast
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
tree = ast.parse((ROOT / 'tests/check_behavior_hooks.py').read_text())
common = ast.literal_eval(next(n.value for n in tree.body if isinstance(n, ast.Assign)
                              and any(isinstance(t, ast.Name) and t.id == 'SOURCES' for t in n.targets)))
files = {
    'io/github/libxposed/api/XposedModule.java': common['io/github/libxposed/api/XposedModule.java'],
    'android/os/Binder.java': '''package android.os; public class Binder {
public static int uid; public static int getCallingUid(){return uid;}}''',
    'android/util/Log.java': '''package android.util; public class Log {
public static void i(String t,String m){}public static void w(String t,String m){}
public static void w(String t,String m,Throwable e){}}''',
    'com/lijinmu/arashi/xposed/ConfigManager.java': '''package com.lijinmu.arashi.xposed;
import java.util.*;public class ConfigManager {
public static Set<String> enabled=new HashSet<>(),selected=new HashSet<>();
public static boolean isEnabledCached(String k){return enabled.contains(k);}
public static boolean shouldKeepBackground(String p){return enabled.contains("background")&&p!=null&&!p.isEmpty()&&(selected.isEmpty()||selected.contains(p));}}''',
    'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed;
public class HookConfig {public static String KEY_ALLOW_ZYB_SYSTEM_API="api",KEY_DISABLE_SN_PACKAGE_FILTER="sn";}''',
    'com/android/server/ZybosSysApiService.java': '''package com.android.server;
public class ZybosSysApiService {public void enforceCallerIsSystem(){}public void onTransact(){}
public void silentInstallApk(String p,boolean z,String i){}}''',
    'com/android/server/pm/InstallPackageHelper.java': '''package com.android.server.pm;
public class InstallPackageHelper {public boolean shouldBlockPackage(String p,int flags){return true;}
public void addForInitLI(){}public void verifySignatures(){}}''',
    'com/android/server/pm/PackageManagerService.java': '''package com.android.server.pm;
public class PackageManagerService {public void enforceCrossUserPermission(){}}''',
    'com/android/server/ZybosProcessManagerService.java': '''package com.android.server;
public class ZybosProcessManagerService {public void forceStopPackage(String p){}public void screenOffCheck(){}}''',
    'com/android/server/am/ActivityManagerService.java': '''package com.android.server.am;
public class ActivityManagerService {public void forceStopPackage(String p,int u){}
public void killBackgroundProcesses(String p,int u){}
public static class LocalService {public void zybForceStopPackage(String p,int u){}}}''',
    'Check.java': '''import java.lang.reflect.*;import java.util.*;
import io.github.libxposed.api.XposedModule;import com.lijinmu.arashi.xposed.*;
import com.lijinmu.arashi.xposed.hooks.*;
public class Check {
static void check(boolean ok){if(!ok)throw new AssertionError();}
public static void main(String[] args)throws Throwable {
for(boolean missing:new boolean[]{false,true}) {
 XposedModule m=new XposedModule();
 ClassLoader loader=new ClassLoader(Check.class.getClassLoader()) {
 protected Class<?> loadClass(String n,boolean r)throws ClassNotFoundException {
 if(missing&&n.equals("com.android.server.ZybosSysApiService"))throw new ClassNotFoundException(n);
 return super.loadClass(n,r);}};
 VendorFrameworkHooks.hookSystemServer(m,loader);ControlHooks.hookSystemServer(m,loader);
 Class<?> api=com.android.server.ZybosSysApiService.class;
 Method gate=api.getMethod("enforceCallerIsSystem");
 for(boolean enabled:new boolean[]{false,true})for(int uid:new int[]{0,1000,2000,12345,102000}) {
  ConfigManager.enabled.clear();if(enabled)ConfigManager.enabled.add("api");android.os.Binder.uid=uid;
  boolean exempt=enabled&&!missing&&(uid==0||uid==2000);int[] calls={0};
  try {m.call(gate,null,new Object[0],()->{calls[0]++;throw new SecurityException();});check(exempt);}
  catch(SecurityException expected){check(!exempt);}
  check(calls[0]==(exempt?0:1)&&android.os.Binder.uid==uid);
 }
 // Only the vendor entry check is bypassed: the implementation and its checks remain unhooked.
 check(!m.hooks.containsKey(api.getMethod("silentInstallApk",String.class,boolean.class,String.class)));
 Class<?> install=com.android.server.pm.InstallPackageHelper.class;
 Method sn=install.getMethod("shouldBlockPackage",String.class,int.class);
 for(boolean enabled:new boolean[]{false,true}) {
  ConfigManager.enabled.clear();if(enabled)ConfigManager.enabled.add("sn");
  check(m.call(sn,null,new Object[]{"preinstalled.app",65536},()->true).equals(!enabled));
 }
 check(m.deoptimized.contains(install.getMethod("addForInitLI")));
 check(!m.hooks.containsKey(install.getMethod("verifySignatures")));
 check(!m.hooks.containsKey(com.android.server.pm.PackageManagerService.class.getMethod("enforceCrossUserPermission")));
 Method stop=com.android.server.ZybosProcessManagerService.class.getMethod("forceStopPackage",String.class);
 ConfigManager.enabled.clear();ConfigManager.enabled.add("background");ConfigManager.selected.clear();
 ConfigManager.selected.add("example.music");
 m.call(stop,null,new Object[]{"example.music:remote"},()->{throw new AssertionError("protected application stopped");});
 int[] called={0};m.call(stop,null,new Object[]{"example.other"},()->{called[0]++;return null;});check(called[0]==1);
 ConfigManager.selected.clear();m.call(stop,null,new Object[]{"example.other"},()->{throw new AssertionError();});
 ConfigManager.enabled.clear();m.call(stop,null,new Object[]{"example.music"},()->{called[0]++;return null;});check(called[0]==2);
 Class<?> ams=com.android.server.am.ActivityManagerService.class;
 check(!m.hooks.containsKey(ams.getMethod("forceStopPackage",String.class,int.class)));
 check(!m.hooks.containsKey(ams.getMethod("killBackgroundProcesses",String.class,int.class)));
 check(m.deoptimized.contains(com.android.server.ZybosProcessManagerService.class.getMethod("screenOffCheck")));
}
System.out.println("PASS: vendor gates, root/Shell identity, ordinary-app rejection, opt-out and AOSP boundaries");
}}''',
}
with tempfile.TemporaryDirectory() as directory:
    base = Path(directory)
    for name, content in files.items():
        path = base / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    sources = list(base.rglob('*.java')) + [ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java']
    sources += [ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks' / name
                for name in ('VendorFrameworkHooks.java', 'ControlHooks.java')]
    subprocess.run(['javac', '-d', str(base / 'classes'), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', str(base / 'classes'), 'Check'], check=True)
