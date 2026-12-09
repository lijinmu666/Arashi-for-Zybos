"""Exercise native drawer routing with obfuscated state names and unrelated gestures."""
from pathlib import Path
import shutil
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
sources = {
'android/content/Context.java':'package android.content; public class Context {}',
'android/content/ContextWrapper.java':'package android.content; public class ContextWrapper extends Context {public Context getBaseContext(){return this;}}',
'android/app/Activity.java':'package android.app; public class Activity extends android.content.Context {}',
'android/view/View.java':'package android.view; public class View {private android.content.Context c;public View(android.content.Context c){this.c=c;}public android.content.Context getContext(){return c;}public int getVisibility(){return 0;}public float getAlpha(){return 1;}public float getTranslationY(){return 0;}public int getWidth(){return 100;}public int getHeight(){return 100;}public Object getParent(){return null;}public boolean postDelayed(Runnable r,long delay){r.run();return true;}}',
'android/os/Build.java':'package android.os; public class Build {public static class VERSION {public static int SDK_INT=34;}}',
'android/util/Log.java':'package android.util;public class Log {public static int i(String t,String m){return 0;}public static int w(String t,String m,Throwable e){throw new AssertionError(m,e);}}',
'com/lijinmu/arashi/xposed/BehaviorCompatibility.java':'package com.lijinmu.arashi.xposed;public class BehaviorCompatibility {public static boolean isLauncherLongPressSupported(){return true;}}',
'com/lijinmu/arashi/xposed/HookConfig.java':'package com.lijinmu.arashi.xposed;public class HookConfig {public static final String KEY_LAUNCHER_DRAWER="drawer";}',
'com/lijinmu/arashi/xposed/ConfigManager.java':'package com.lijinmu.arashi.xposed;public class ConfigManager {public static boolean enabled;public static boolean isEnabledCached(String k){return enabled;}}',
'io/github/libxposed/api/XposedModule.java':"""package io.github.libxposed.api;
import java.lang.reflect.*;import java.util.*;
public class XposedModule {
public interface Chain {Object getThisObject();Object getArg(int i);Object proceed();Object proceed(Object[] args);}
public interface Callback {Object intercept(Chain c)throws Throwable;}
public Map<Method,Callback> callbacks=new HashMap<>();
public class Builder {Method method;Builder(Method m){method=m;}public void intercept(Callback c){callbacks.put(method,c);}}
public Builder hook(Method m){return new Builder(m);}public void deoptimize(Method m){}
}""",
'com/android/launcher3/dragndrop/DragLayer.java':"""package com.android.launcher3.dragndrop;
public class DragLayer extends android.view.View {
public Object[] mControllers;
public DragLayer(android.content.Context a,Object... c){super(a);mControllers=c;}
public void recreateControllers(){}
}""",
'com/android/launcher3/allapps/ActivityAllAppsContainerView.java':"""package com.android.launcher3.allapps;
public class ActivityAllAppsContainerView {public String getDescription(){return "All applications";}}
""",
'com/lijinmu/arashi/xposed/hooks/CheckDrawer.java':"""package com.lijinmu.arashi.xposed.hooks;
import java.lang.reflect.*;import com.lijinmu.arashi.xposed.*;import io.github.libxposed.api.*;
import com.android.launcher3.dragndrop.*;import com.android.launcher3.allapps.*;
public class CheckDrawer {
public static class Desktop extends android.app.Activity {private ActivityAllAppsContainerView renamed=new ActivityAllAppsContainerView();}
public static class State {
 private static final State q7=new State(), b2=new Apps(), w8=new State();
 public String localized(Desktop a){return this==q7?"Home":"Overview";}
}
public static class Apps extends State {
 @Override public String localized(Desktop a){return a.renamed.getDescription();}
 public State arbitraryHistory(State previous){return previous==State.w8?State.w8:State.q7;}
}
public static class Vertical {
 public State obfuscated(State current,boolean positive){
  return current==State.b2&&!positive?State.q7:current;
 }
}
public static class Horizontal extends Vertical {
 @Override public State obfuscated(State current,boolean positive){return positive?State.w8:current;}
}
public static class DisabledNavbar extends Vertical {
 @Override public State obfuscated(State current,boolean positive){return State.q7;}
}
static Object call(XposedModule m,Method method,Object self,Object... args)throws Throwable{
 return m.callbacks.get(method).intercept(new XposedModule.Chain(){
 public Object getThisObject(){return self;}public Object getArg(int i){return args[i];}
 public Object proceed(){return proceed(args);}
 public Object proceed(Object[] actual){try{return method.invoke(self,actual);}catch(Exception e){throw new RuntimeException(e);}}
 });
}
static void check(boolean v){if(!v)throw new AssertionError();}
public static void main(String[] args)throws Throwable{
 XposedModule m=new XposedModule();
 LauncherDrawerHooks.hookLauncher(m,CheckDrawer.class.getClassLoader());
 Desktop desktop=new Desktop();Vertical vertical=new Vertical();Horizontal horizontal=new Horizontal();
 DisabledNavbar disabledNavbar=new DisabledNavbar();
 DragLayer layer=new DragLayer(desktop,vertical,horizontal,disabledNavbar);
 Method create=DragLayer.class.getMethod("recreateControllers");
 call(m,create,layer);
 Method select=Vertical.class.getMethod("obfuscated",State.class,boolean.class);
 Method other=Horizontal.class.getMethod("obfuscated",State.class,boolean.class);
 ConfigManager.enabled=false;check(call(m,select,vertical,State.q7,true)==State.q7);
 ConfigManager.enabled=true;
 check(call(m,select,vertical,State.q7,true)==State.b2);
 check(call(m,select,vertical,State.q7,false)==State.q7);
 check(call(m,select,vertical,State.b2,false)==State.q7);
 check(call(m,select,vertical,State.w8,true)==State.w8);
 check(call(m,other,horizontal,State.q7,true)==State.w8);
 Method locked=DisabledNavbar.class.getMethod("obfuscated",State.class,boolean.class);
 check(call(m,locked,disabledNavbar,State.q7,true)==State.q7);
 check(call(m,select,new Vertical(),State.q7,true)==State.q7);
 int count=m.callbacks.size();call(m,create,layer);check(m.callbacks.size()==count);
 ConfigManager.enabled=false;check(call(m,select,vertical,State.q7,true)==State.q7);
 System.out.println("Native drawer state discovery, upward route, return, disabled fallback and unrelated gestures passed");
}
}"""
}
with tempfile.TemporaryDirectory(prefix='arashi-drawer-') as directory:
    base = Path(directory)
    for name, text in sources.items():
        path = base / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
    compiler = [shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
    subprocess.run(compiler + ['-d',directory,*map(str,base.rglob('*.java')),
        str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java'),
        str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherDrawerHooks.java')],check=True)
    subprocess.run(['java','-cp',directory,'com.lijinmu.arashi.xposed.hooks.CheckDrawer'],check=True)
