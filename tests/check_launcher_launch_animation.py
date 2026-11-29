"""Exercise the production hook's scoping, geometry, toggle and exception cleanup."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherLaunchAnimationHooks.java'
STUBS = {
    'android/os/Build.java': '''package android.os;
public class Build { public static class VERSION { public static int SDK_INT = 34; } }''',
    'android/util/Log.java': '''package android.util;
public class Log {
 public static int d(String t,String m){return 0;} public static int i(String t,String m){return 0;}
 public static int w(String t,String m){return 0;} public static int w(String t,String m,Throwable e){return 0;}
}''',
    'android/view/View.java': '''package android.view;
public class View { public boolean attached=true; public boolean isAttachedToWindow(){return attached;} }''',
    'android/app/ActivityOptions.java': '''package android.app;
import android.view.View;
public class ActivityOptions {
 public String kind; public View view; public int[] bounds; public static boolean fail;
 public static ActivityOptions makeClipRevealAnimation(View v,int x,int y,int w,int h){
  ActivityOptions o=new ActivityOptions();o.kind="clip";return o;
 }
 public static ActivityOptions makeScaleUpAnimation(View v,int x,int y,int w,int h){
  if(fail) throw new IllegalStateException();
  ActivityOptions o=new ActivityOptions();o.kind="scale";o.view=v;o.bounds=new int[]{x,y,w,h};return o;
 }
}''',
    'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed;
public class HookConfig { public static final String KEY_ICON_LAUNCH_ANIMATION="test"; }''',
    'com/lijinmu/arashi/xposed/ConfigManager.java': '''package com.lijinmu.arashi.xposed;
public class ConfigManager { public static boolean enabled; public static boolean isEnabled(String k){return enabled;} }''',
    'com/android/launcher3/views/d.java': '''package com.android.launcher3.views;
import android.view.View;
public interface d { default Object m(View view,Object item){return null;} }''',
    'io/github/libxposed/api/XposedModule.java': '''package io.github.libxposed.api;
import java.lang.reflect.*; import java.util.*;
public class XposedModule {
 public interface Chain { Object proceed() throws Throwable; Object getArg(int i); }
 public interface Hooker { Object intercept(Chain c) throws Throwable; }
 public interface Original { Object call() throws Throwable; }
 public Map<Method,Hooker> hooks=new HashMap<>();
 public class Builder { Method m; Builder(Method m){this.m=m;}
  public void intercept(Hooker h){hooks.put(m,h);} }
 public Builder hook(Method m){return new Builder(m);}
 public boolean deoptimize(Executable e){return true;}
 public Object invoke(Method m,Object[] args,Original original) throws Throwable {
  Hooker h=hooks.get(m); if(h==null)return original.call();
  return h.intercept(new Chain(){public Object getArg(int i){return args[i];}
   public Object proceed()throws Throwable{return original.call();}});
 }
}''',
    'LaunchCheck.java': '''import android.app.ActivityOptions; import android.os.Build;
import android.view.View; import java.lang.reflect.*; import java.util.*;
import io.github.libxposed.api.XposedModule;
import com.lijinmu.arashi.xposed.ConfigManager;
import com.lijinmu.arashi.xposed.hooks.LauncherLaunchAnimationHooks;
public class LaunchCheck {
 static XposedModule mod=new XposedModule(); static Method factory,clip;
 static View view=new View(); static Object[] geometry={view,17,23,96,88};
 static void check(boolean b){if(!b)throw new AssertionError();}
 static ActivityOptions clip()throws Throwable {
  return (ActivityOptions)mod.invoke(clip,geometry,()->ActivityOptions.makeClipRevealAnimation(view,17,23,96,88));
 }
 static ActivityOptions launch()throws Throwable {
  return (ActivityOptions)mod.invoke(factory,new Object[]{view,new Object()},()->clip());
 }
 public static void main(String[] args)throws Throwable {
  factory=Class.forName("com.android.launcher3.views.d").getMethod("m",View.class,Object.class);
  clip=ActivityOptions.class.getMethod("makeClipRevealAnimation",View.class,int.class,int.class,int.class,int.class);
  Build.VERSION.SDK_INT=33;LauncherLaunchAnimationHooks.hookLauncher(mod,LaunchCheck.class.getClassLoader());
  check(mod.hooks.isEmpty());Build.VERSION.SDK_INT=34;
  LauncherLaunchAnimationHooks.hookLauncher(mod,LaunchCheck.class.getClassLoader());check(mod.hooks.size()==2);
  check(launch().kind.equals("clip"));ConfigManager.enabled=true;
  ActivityOptions scaled=launch();check(scaled.kind.equals("scale"));check(scaled.view==view);
  check(Arrays.equals(scaled.bounds,new int[]{17,23,96,88}));
  check(clip().kind.equals("clip")); // Notifications and other calls outside the factory.
  view.attached=false;check(launch().kind.equals("clip"));view.attached=true;
  geometry[3]=0;check(launch().kind.equals("clip"));geometry[3]=96;
  ActivityOptions.fail=true;check(launch().kind.equals("clip"));ActivityOptions.fail=false;
  try {mod.invoke(factory,new Object[]{view,null},()->{throw new IllegalStateException("test");});
   throw new AssertionError();}catch(IllegalStateException expected){}
  check(clip().kind.equals("clip")); // Failed launches must not leak thread-local scope.
  mod.invoke(factory,new Object[]{view,null},()->{check(launch().kind.equals("scale"));
   check(clip().kind.equals("scale"));return null;}); // Nested calls retain the outer scope.
  check(clip().kind.equals("clip"));ConfigManager.enabled=false;check(launch().kind.equals("clip"));
  System.out.println("Icon animation scope, geometry, toggle, fallback and cleanup passed");
 }
}''',
}

with tempfile.TemporaryDirectory(prefix='arashi-launch-check-') as directory:
    base = Path(directory)
    for name, content in STUBS.items():
        path = base / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    classes = base / 'classes'
    subprocess.run(['javac', '-d', str(classes), *map(str, base.rglob('*.java')),
                    str(SOURCE)], check=True)
    subprocess.run(['java', '-cp', str(classes), 'LaunchCheck'], check=True)
