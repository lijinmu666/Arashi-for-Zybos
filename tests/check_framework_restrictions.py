"""Exercise actual restriction hooks, including vendor-only wallpaper bypass and optional targets."""
from pathlib import Path
import ast
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
module = ast.parse((ROOT / 'tests/check_behavior_hooks.py').read_text())
base = ast.literal_eval(next(n.value for n in module.body if isinstance(n, ast.Assign)
                            and any(isinstance(t, ast.Name) and t.id == 'SOURCES' for t in n.targets)))
stubs = {'io/github/libxposed/api/XposedModule.java': base['io/github/libxposed/api/XposedModule.java']}
stubs.update({
'android/util/Log.java': '''package android.util; public class Log {
 public static void i(String t,String m){} public static void w(String t,String m){}
 public static void w(String t,String m,Throwable e){} }''',
'android/content/Intent.java': 'package android.content; public class Intent {}',
'com/lijinmu/arashi/xposed/ConfigManager.java': '''package com.lijinmu.arashi.xposed;
 public class ConfigManager {public static boolean enabled;public static boolean isEnabled(String k){return enabled;}}''',
'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed;
 public class HookConfig {public static String KEY_ALLOW_USB="usb",KEY_ALLOW_WALLPAPER="wallpaper",KEY_CLEAR_DETAIL_BLACK="detail";}''',
'com/android/server/ZybosSysApiService.java': '''package com.android.server;
 public class ZybosSysApiService {public boolean isDisallowUSB(){return true;}}''',
'com/android/server/wallpaper/ZybWallpaperInjector.java': '''package com.android.server.wallpaper;
 public class ZybWallpaperInjector {public static boolean allowedSetWallpaper(String p){return false;}}''',
'com/android/server/wallpaper/WallpaperManagerService.java': '''package com.android.server.wallpaper;
 public class WallpaperManagerService {public boolean isSetWallpaperAllowed(String p){return false;}
 public void setWallpaper(){} public void clearWallpaper(){} public void setWallpaperComponentChecked(){} }''',
'com/android/server/wm/ActivityTaskManagerService.java': '''package com.android.server.wm;
 public class ActivityTaskManagerService {
 private boolean isDisabledDetailApp(String p,android.content.Intent i){return true;}
 public int startActivityAsUser(){return 102;} }''',
'Check.java': '''import java.lang.reflect.*;import io.github.libxposed.api.XposedModule;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.RestrictionHooks;
public class Check {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args)throws Throwable {
  for(boolean missing:new boolean[]{false,true}) {
   XposedModule m=new XposedModule();
   ClassLoader loader=new ClassLoader(Check.class.getClassLoader()) {
    protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
     if(missing&&name.endsWith("ZybWallpaperInjector"))throw new ClassNotFoundException(name);
     return super.loadClass(name,resolve);
    }};
   RestrictionHooks.hookSystemServer(m,loader);
   check(m.hooks.size()==(missing?2:3));
   Method serviceGate=com.android.server.wallpaper.WallpaperManagerService.class
       .getDeclaredMethod("isSetWallpaperAllowed",String.class);
   check(!m.hooks.containsKey(serviceGate));
   // Native UID/package and user-policy refusals must survive an enabled switch.
   ConfigManager.enabled=true;
   check(m.call(serviceGate,null,new Object[]{"spoofed.package"},()->false).equals(false));
   check(m.call(serviceGate,null,new Object[]{"valid.package"},()->true).equals(true));
   for(Executable target:m.hooks.keySet()) {
    boolean wallpaper=target.getName().contains("Wallpaper");
    Object[] values=target.getParameterCount()==0?new Object[0]:
      target.getParameterCount()==1?new Object[]{"test"}:new Object[]{"test",null};
    ConfigManager.enabled=false;check(m.call(target,null,values,()->!wallpaper).equals(!wallpaper));
    ConfigManager.enabled=true;check(m.call(target,null,values,()->{throw new AssertionError();}).equals(wallpaper));
   }
   check(m.deoptimized.contains(com.android.server.wm.ActivityTaskManagerService.class.getDeclaredMethod("startActivityAsUser")));
   for(String name:new String[]{"setWallpaper","clearWallpaper","setWallpaperComponentChecked"})
    check(m.deoptimized.contains(com.android.server.wallpaper.WallpaperManagerService.class.getDeclaredMethod(name)));
  }
  System.out.println("Restriction gates, switch restoration and optional targets passed");
 }}''',
})
with tempfile.TemporaryDirectory() as directory:
    base = Path(directory)
    for name, source in stubs.items():
        path = base / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source)
    sources = list(base.rglob('*.java')) + [ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java',
        ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks/RestrictionHooks.java']
    subprocess.run(['javac', '-d', str(base / 'classes'), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', str(base / 'classes'), 'Check'], check=True)
