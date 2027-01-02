"""Exercise the actual Xposed entrypoint and shared brand check without Android."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app/src/main/java"
ENTRY = JAVA / "com/lijinmu/arashi/xposed/HookEntry.java"
CHECK = JAVA / "com/lijinmu/arashi/security/SystemBrandCheck.java"
entry_source = ENTRY.read_text()
assert "SystemBrandCheck.isSupported()" in (JAVA / "com/lijinmu/arashi/Main.java").read_text()

sources = {
    "android/os/SystemProperties.java": """package android.os;
public class SystemProperties {
 public static String brand, flag;
 public static boolean fail, flagFail;
 public static int brandReads;
 public static String get(String key) {
  if("persist.sys.lijinmu_flag".equals(key)) {
   if(flagFail) throw new SecurityException("Flag inaccessible");
   return flag;
  }
  if(!"ro.product.system.brand".equals(key)) throw new AssertionError(key);
  brandReads++;
  if(fail) throw new SecurityException("Property inaccessible");
  return brand;
 }
}""",
    "android/content/SharedPreferences.java": """package android.content;
public interface SharedPreferences {boolean getBoolean(String key,boolean fallback);}""",
    "android/content/pm/PackageManager.java": """package android.content.pm;
public class PackageManager {
 public static boolean installed, unavailable;
 public static final int PERMISSION_GRANTED=0;
 public static class NameNotFoundException extends Exception {}
 public Object getPackageInfo(String pkg,int flags)throws NameNotFoundException{
  if(!"io.Haomiao.arash.fork".equals(pkg))throw new AssertionError(pkg);
  if(unavailable)throw new SecurityException();
  if(!installed)throw new NameNotFoundException();
  return new Object();
 }
}""",
    "android/os/Process.java": """package android.os;
public class Process {public static final int SYSTEM_UID=1000;public static int uid=1000;
 public static int myUid(){return uid;}public static int myPid(){return 42;}}""",
    "android/os/UserManager.java": """package android.os;
public class UserManager {public static boolean unlocked=true;public boolean isUserUnlocked(){return unlocked;}}""",
    "android/os/Bundle.java": """package android.os;
public class Bundle extends java.util.HashMap<String,Boolean>{
 public boolean getBoolean(String key,boolean fallback){return getOrDefault(key,fallback);}
 public boolean getBoolean(String key){return getBoolean(key,false);}
}""",
    "android/content/ContentResolver.java": """package android.content;
public class ContentResolver {public static android.os.Bundle result;
 public android.os.Bundle call(Object uri,String method,String arg,Object extras){return result;}}""",
    "android/content/Context.java": """package android.content;
public class Context {
 public static final int MODE_PRIVATE=0;
 public static boolean canSeeAll=true;
 public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}
 public SharedPreferences getSharedPreferences(String n,int m){return (key,fallback)->fallback;}
 public int checkPermission(String permission,int pid,int uid){return canSeeAll?0:-1;}
 public ContentResolver getContentResolver(){return new ContentResolver();}
 public <T> T getSystemService(Class<T> cls){return cls.cast(new android.os.UserManager());}
}""",
    "android/app/ActivityThread.java": """package android.app;
public class ActivityThread {
 public static android.content.Context currentApplication(){return null;}
 public static ActivityThread currentActivityThread(){return new ActivityThread();}
 public android.content.Context getSystemContext(){return new android.content.Context();}
}""",
    "com/lijinmu/arashi/xposed/HookConfig.java": """package com.lijinmu.arashi.xposed;
public class HookConfig {public static final String PREF_NAME="hook_settings";}""",
    "com/lijinmu/arashi/xposed/SettingsProvider.java": """package com.lijinmu.arashi.xposed;
public class SettingsProvider {public static final Object URI=new Object();
 public static final String METHOD_GET_CONFLICT="get_hook_conflict";}""",
    "android/util/Log.java": """package android.util;
public class Log { public static final int INFO=4; public static int i(String tag,String msg){return 0;} }""",
    "io/github/libxposed/api/XposedModuleInterface.java": """package io.github.libxposed.api;
public interface XposedModuleInterface {
 class ModuleLoadedParam {
  public boolean isSystemServer(){return true;}
  public String getProcessName(){return "test";}
 }
 class SystemServerStartingParam {
  public ClassLoader getClassLoader(){return getClass().getClassLoader();}
 }
 class PackageReadyParam {
  private final String pkg;
  public PackageReadyParam(String pkg){this.pkg=pkg;}
  public String getPackageName(){return pkg;}
  public ClassLoader getClassLoader(){return getClass().getClassLoader();}
  public Object getApplicationInfo(){return new Object();}
 }
}""",
    "io/github/libxposed/api/XposedModule.java": """package io.github.libxposed.api;
import java.lang.reflect.Method;
public class XposedModule implements XposedModuleInterface {
 public static int registered;
 public static boolean conflict, ignore;
 public android.content.SharedPreferences getRemotePreferences(String name) {
  return (key,fallback)->key.equals("ignore_hook_version_limits")?ignore:
    key.equals("hook_conflict_package_present")?conflict:fallback;
 }
 public void onModuleLoaded(ModuleLoadedParam param){}
 public void onSystemServerStarting(SystemServerStartingParam param){}
 public void onPackageReady(PackageReadyParam param){}
 public void log(int priority,String tag,String message){}
 public Builder hook(Method method){registered++;return new Builder();}
 public static class Builder {
  public void intercept(java.util.function.Function<Object,Object> fn){}
 }
}""",
    "com/lijinmu/arashi/Main.java": """package com.lijinmu.arashi;
public class Main {public boolean isModuleActive(){return false;}}""",
    "com/lijinmu/arashi/xposed/ConfigManager.java": """package com.lijinmu.arashi.xposed;
import io.github.libxposed.api.XposedModule;
public class ConfigManager {
 public static int attached, initialized;
 public static void attach(XposedModule module,boolean server){attached++;}
 public static void init(String pkg){initialized++;}
}""",
    "com/lijinmu/arashi/xposed/LauncherTarget.java": """package com.lijinmu.arashi.xposed;
public class LauncherTarget {
 public static final String LEGACY="com.android.launcher3", ANDROID_14="com.zuoyebang.iot.pad.launcher14";
 public static boolean accepts(String pkg) {
  return pkg.equals("com.android.launcher3") || pkg.equals("com.zuoyebang.iot.pad.launcher14");
 }
}""",
    "com/lijinmu/arashi/xposed/BrandGateTest.java": r"""package com.lijinmu.arashi.xposed;
import android.os.SystemProperties;
import com.lijinmu.arashi.security.SystemBrandCheck;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.*;
public class BrandGateTest {
 public static final java.util.Set<String> installs = new java.util.HashSet<>();
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static final String[] packages = {"com.lijinmu.arashi","com.android.packageinstaller",
  "com.android.captiveportallogin","com.android.settings","com.android.launcher3",
  "com.zuoyebang.iot.pad.launcher14","com.zuoyebang.iot.zptcpservice","com.android.systemui","unknown"};
 static void callbacks(HookEntry entry){
  entry.onSystemServerStarting(new SystemServerStartingParam());
  for(String pkg:packages)entry.onPackageReady(new PackageReadyParam(pkg));
 }
 static void reset(){installs.clear();ConfigManager.attached=0;ConfigManager.initialized=0;XposedModule.registered=0;}
 static void rejected(String brand,boolean fail){
  reset();SystemProperties.brand=brand;SystemProperties.fail=fail;
  check(!SystemBrandCheck.isSupported(),"UI check accepted invalid brand: "+brand);
  HookEntry entry=new HookEntry();
  callbacks(entry); // Fail closed before onModuleLoaded too.
  entry.onModuleLoaded(new ModuleLoadedParam());
  callbacks(entry);
  check(installs.isEmpty(),"Hook installation on unsupported brand");
  check(ConfigManager.attached==0&&ConfigManager.initialized==0,"Configuration initialized");
  check(XposedModule.registered==0,"Self activation hook registered");
 }
 static void accepted(String brand){
  reset();SystemProperties.brand=brand;SystemProperties.fail=false;
  check(SystemBrandCheck.isSupported(),"Supported brand rejected: "+brand);
  HookEntry entry=new HookEntry();
  entry.onModuleLoaded(new ModuleLoadedParam());
  callbacks(entry);
  check(ConfigManager.attached==1&&ConfigManager.initialized==8,"Normal configuration flow changed");
  check(XposedModule.registered==1,"Self activation hook missing");
  check(installs.size()==EXPECTED_INSTALLS,"A supported hook path was skipped: "+installs);
 }
 static void conflictCheck() throws Exception {
  SystemProperties.flag=null;SystemProperties.flagFail=false;SystemProperties.fail=false;
  SystemProperties.brand="ZYB";
  check(!HookConflictPolicy.containsPackage(new java.io.StringReader(
    "io.Haomiao.arashi.fork 10101 0 /data/foo\nother.io.Haomiao.arash.fork 1 0 /data/foo")),
    "Incorrect or substring package matched");
  check(HookConflictPolicy.containsPackage(new java.io.StringReader(
    "other 10101 0 /data/foo\nio.Haomiao.arash.fork 10102 0 /data/bar")),
    "Exact package missed");
  java.nio.file.Path bootList=java.nio.file.Files.createTempFile("arashi-packages",".list");
  try {
   java.nio.file.Files.writeString(bootList,"io.Haomiao.arash.fork 10101 0 /data/foo");
   XposedModule.conflict=false;
   check(HookConflictRuntime.shouldBlock(new HookEntry(),"android",bootList.toFile()),"Boot list missed conflict");
   XposedModule.ignore=true;
   check(!HookConflictRuntime.shouldBlock(new HookEntry(),"android",bootList.toFile()),"Boot override ignored");
   XposedModule.ignore=false;XposedModule.conflict=true;
   java.nio.file.Files.writeString(bootList,"other 10101 0 /data/foo");
   check(!HookConflictRuntime.shouldBlock(new HookEntry(),"android",bootList.toFile()),"Removal must supersede cached conflict");
  } finally {java.nio.file.Files.deleteIfExists(bootList);}
  XposedModule.conflict=true;
  android.content.pm.PackageManager.installed=true;
  reset();HookEntry entry=new HookEntry();
  entry.onModuleLoaded(new ModuleLoadedParam());callbacks(entry);
  check(ConfigManager.initialized==4&&XposedModule.registered==1,"Unrelated scopes affected");
  check(installs.stream().noneMatch(n->n.contains(".hookSystemServer")||n.contains(".hookSystemUI")
    ||n.contains(".hookLauncher")),"Conflicting scopes installed: "+installs);
  check(installs.contains("InstallHooks.hookPackageInstaller")&&installs.contains("TcpLoginHooks.hookTcpService"),
    "Independent hooks were disabled");
  XposedModule.ignore=true;
  accepted("ZYB");
  XposedModule.ignore=false;
  SystemProperties.flag="yes";
  accepted("mumu_win"); // Personal marker bypasses both brand and conflict checks.
  SystemProperties.flag="no";
  reset();entry=new HookEntry();
  SystemProperties.brand="ZYB";
  entry.onModuleLoaded(new ModuleLoadedParam());callbacks(entry);
  check(ConfigManager.initialized==4,"Non-yes marker must preserve the conflict restriction");
  SystemProperties.flag=null;
  XposedModule.conflict=false;android.content.pm.PackageManager.installed=false;
  accepted("ZYB");
  // If the host cannot see all packages, use the authoritative provider response.
  android.os.Process.uid=10001;android.content.Context.canSeeAll=false;
  android.content.ContentResolver.result=new android.os.Bundle();
  android.content.ContentResolver.result.put(HookConflictPolicy.PRESENT_KEY,true);
  check(HookConflictRuntime.shouldBlock(new HookEntry(),"com.android.systemui"),"Provider fallback missed conflict");
  android.content.ContentResolver.result.put(HookConflictPolicy.IGNORE_KEY,true);
  check(!HookConflictRuntime.shouldBlock(new HookEntry(),"com.android.systemui"),"Provider override ignored");
  android.os.UserManager.unlocked=false;XposedModule.conflict=true;
  check(HookConflictRuntime.shouldBlock(new HookEntry(),"com.android.launcher3"),"Direct boot must use cached state");
  android.os.UserManager.unlocked=true;
  android.content.ContentResolver.result=null;XposedModule.conflict=true;
  check(HookConflictRuntime.shouldBlock(new HookEntry(),"com.android.launcher3"),"Remote fallback missed conflict");
  check(!HookConflictRuntime.shouldBlock(new HookEntry(),"com.android.settings"),"Unrelated scope blocked");
 }
 public static void main(String[] args) throws Exception {
  rejected("google",false);rejected("zyb",false);rejected("",false);
  rejected("  ",false);rejected(null,false);rejected("ZYB-other",false);
  rejected("ZYB",true);
  rejected("mumu_win",false);
  accepted("ZYB");accepted(" ZYB ");
  for(String flag:new String[]{"","no","true","1","YES"," yes "}) {
   SystemProperties.flag=flag;
   rejected("mumu_win",false);
   accepted("ZYB");
  }
  SystemProperties.flag="yes";
  SystemProperties.brandReads=0;
  accepted("mumu_win");accepted(null);accepted("google");
  check(SystemProperties.brandReads==0,"Override must skip brand reads");
  SystemProperties.fail=true;
  check(SystemBrandCheck.isSupported(),"Override must work independently of brand");
  SystemProperties.flagFail=true;
  rejected("mumu_win",false);accepted("ZYB");
  conflictCheck();
 }
}""",
}

# Stub each hook installer called by the actual entry, recording every invocation.
installers = {}
for cls, method in re.findall(r"\b(\w+Hooks)\.(hook\w+)\(", entry_source):
    installers.setdefault(cls, set()).add(method)
for cls, methods in installers.items():
    code = "".join(
        f' public static void {method}(Object... args){{BrandGateTest.installs.add("{cls}.{method}");}}'
        for method in sorted(methods)
    )
    sources[f"com/lijinmu/arashi/xposed/hooks/{cls}.java"] = (
        "package com.lijinmu.arashi.xposed.hooks; import com.lijinmu.arashi.xposed.BrandGateTest;"
        f"public class {cls} {{{code}}}"
    )
test_name = "com/lijinmu/arashi/xposed/BrandGateTest.java"
sources[test_name] = sources[test_name].replace("EXPECTED_INSTALLS", str(sum(map(len, installers.values()))))

with tempfile.TemporaryDirectory(prefix="arashi-brand-check-") as directory:
    temp = Path(directory)
    for relative, source in sources.items():
        path = temp / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source)
    compiler = [shutil.which("javac")] if shutil.which("javac") else ["java", "com.sun.tools.javac.Main"]
    subprocess.run(compiler + ["-d", str(temp)] + [str(p) for p in temp.rglob("*.java")] +
                   [str(ENTRY), str(CHECK),
                    str(JAVA / "com/lijinmu/arashi/xposed/HookConflictPolicy.java"),
                    str(JAVA / "com/lijinmu/arashi/xposed/HookConflictRuntime.java")], check=True)
    subprocess.run(["java", "-cp", str(temp), "com.lijinmu.arashi.xposed.BrandGateTest"], check=True)
print("Brand gate: ZYB default, exact yes override, every hook entrypoint and property read failures, exact fork matching, scope isolation and override passed")
