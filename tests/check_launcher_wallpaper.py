"""Run the real wallpaper hook against both sampled coroutine layouts and missing targets."""
from pathlib import Path
import ast
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
module = ast.parse((ROOT / 'tests/check_behavior_hooks.py').read_text())
base = ast.literal_eval(next(n.value for n in module.body if isinstance(n, ast.Assign)
                            and any(isinstance(t, ast.Name) and t.id == 'SOURCES' for t in n.targets)))
stubs = {
'io/github/libxposed/api/XposedModule.java': base['io/github/libxposed/api/XposedModule.java'],
'android/util/Log.java': '''package android.util; public class Log {
 public static void i(String t,String m){} public static void w(String t,String m,Throwable e){} }''',
'android/os/Bundle.java': 'package android.os; public class Bundle {}',
'android/content/res/Resources.java': '''package android.content.res;
 public class Resources {public int id=123;
 public int getIdentifier(String n,String t,String p){return id;}}''',
'android/view/View.java': '''package android.view; public class View {
 public Object background=new Object(); public boolean fail;
 public void setBackground(Object d){if(fail)throw new IllegalStateException();background=d;}}''',
'android/view/WindowManager.java': '''package android.view; public class WindowManager {
 public static class LayoutParams {public static final int FLAG_SHOW_WALLPAPER=0x100000;}}''',
'android/view/Window.java': '''package android.view; public class Window {
 public int flags; public void addFlags(int f){flags|=f;}}''',
'android/app/Activity.java': '''package android.app; import android.view.*;
 public class Activity {
 public View container=new View(); public Window window=new Window();
 public android.content.res.Resources resources=new android.content.res.Resources();
 public Window getWindow(){return window;} public View findViewById(int id){return container;}
 public android.content.res.Resources getResources(){return resources;}
 public String getPackageName(){return "com.zuoyebang.iot.pad.launcher14";}
 public void onCreate(android.os.Bundle b){} public void onStart(){} public void onResume(){}
 }''',
'com/lijinmu/arashi/xposed/ConfigManager.java': '''package com.lijinmu.arashi.xposed;
 public class ConfigManager {public static boolean enabled;public static boolean isEnabled(String k){return enabled;}}''',
'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed;
 public class HookConfig {public static String KEY_ALLOW_WALLPAPER="wallpaper";}''',
'com/zuoyebang/iot/pad/launcher/LauncherActivity.java': '''package com.zuoyebang.iot.pad.launcher;
 public class LauncherActivity extends android.app.Activity {
 public void onCreate(android.os.Bundle b){} public void onStart(){} public void onResume(){} }''',
'Check.java': '''import java.lang.reflect.*;import io.github.libxposed.api.XposedModule;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.LauncherWallpaperHooks;
import com.zuoyebang.iot.pad.launcher.LauncherActivity;
public class Check {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static Class<?> cls(String n)throws Exception{return Class.forName("com.zuoyebang.iot.pad.launcher."+n);}
 public static void main(String[] args)throws Throwable {
  for(boolean launcher3:new boolean[]{false,true}) {
   for(boolean missing:new boolean[]{false,true}) {
    ClassLoader loader=new ClassLoader(Check.class.getClassLoader()) {
     protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
      if(missing&&(name.endsWith(".c1")||name.endsWith(".l1")))throw new ClassNotFoundException(name);
      return super.loadClass(name,resolve);
     }};
    XposedModule m=new XposedModule();LauncherWallpaperHooks.hookLauncher(m,loader,launcher3);
    Method snapshot=cls(args[0]).getDeclaredMethod("invokeSuspend",Object.class);
    Method unrelated=cls(args[1]).getDeclaredMethod("invokeSuspend",Object.class);
    // APK-backed coroutine discovery is covered by check_launcher_dynamic_locator.py.
    // This isolated fixture has no APK, so it must safely skip snapshot interception.
    check(!m.hooks.containsKey(snapshot));check(!m.hooks.containsKey(unrelated));
    check(!m.hooks.containsKey(cls("a1").getDeclaredMethod("invokeSuspend",Object.class)));
    check(!m.hooks.containsKey(cls(args[2]).getDeclaredMethod("invokeSuspend",Object.class)));
    check(m.hooks.size()==3);
    LauncherActivity a=new LauncherActivity();
    Method create=LauncherActivity.class.getDeclaredMethod("onCreate",android.os.Bundle.class);
    Method resume=LauncherActivity.class.getDeclaredMethod("onResume");
    ConfigManager.enabled=false; Object background=a.container.background;
    m.call(create,a,new Object[]{null},()->null);
    check(a.container.background==background&&a.window.flags==0);
    ConfigManager.enabled=true;
    m.call(create,a,new Object[]{null},()->{a.container.background=new Object();return null;});
    check(a.container.background==null&&a.window.flags==0x100000);
    a.resources.id=0;a.window.flags=0;
    m.call(resume,a,new Object[0],()->null);check(a.window.flags==0x100000);
    a.resources.id=123;a.container.fail=true;
    Object result=new Object();check(m.call(resume,a,new Object[0],()->result)==result);
    try {m.call(resume,a,new Object[0],()->{throw new IllegalStateException();});
     throw new AssertionError();}catch(IllegalStateException expected){}
   }
  }
  // A snapshot registration error must not disable the other layout or lifecycle hooks.
  XposedModule broken=new XposedModule(){public Builder hook(Executable e){
   if(e.getDeclaringClass().getSimpleName().equals(args[0]))throw new IllegalStateException();
   return super.hook(e);}};
  LauncherWallpaperHooks.hookLauncher(broken,Check.class.getClassLoader());
  check(broken.hooks.containsKey(LauncherActivity.class.getDeclaredMethod("onResume")));
  System.out.println("Wallpaper layout "+args[0]+": toggle, optional targets, lifecycle and failure isolation passed");
 }}''',
}
# The same obfuscated names have unrelated responsibilities in the other build.
for producer, unrelated, consumer in [('c1', 'l1', 'd1'), ('l1', 'c1', 'm1')]:
    sources = dict(stubs)
    for name in ('c1', 'l1', 'a1', 'd1', 'm1'):
        fields = ''
        if name in (producer, consumer):
            fields = 'public LauncherActivity $this_needLoadK12OrPreK12Period;'
        if name == consumer:
            fields += 'public android.view.View $rootView;'
        sources[f'com/zuoyebang/iot/pad/launcher/{name}.java'] = f'''package com.zuoyebang.iot.pad.launcher;
 public class {name} {{{fields}
 public Object invokeSuspend(Object p){{return new Object();}}
 public Object invoke(Object p,Object c){{return invokeSuspend(p);}} }}'''
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        for name, source in sources.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source)
        java = list(work.rglob('*.java')) + [
            ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java',
            ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherMaskLocator.java',
            ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherDexFeatures.java',
            ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherWallpaperHooks.java']
        compiler = [shutil.which('javac')] if shutil.which('javac') else ['java', 'com.sun.tools.javac.Main']
        subprocess.run(compiler + ['-d', str(work / 'classes'), *map(str, java)], check=True)
        subprocess.run(['java', '-cp', str(work / 'classes'), 'Check', producer, unrelated, consumer], check=True)
