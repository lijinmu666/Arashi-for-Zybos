"""Verify freeform restoration on shared A12/A14 service signatures and inherited bounds."""
from pathlib import Path
import ast,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[1]
module=ast.parse((ROOT/'tests/check_launcher_drawer.py').read_text())
base=ast.literal_eval(next(n.value for n in module.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='sources' for t in n.targets)))
sources={
'io/github/libxposed/api/XposedModule.java':base['io/github/libxposed/api/XposedModule.java'],
'android/util/Log.java':'''package android.util;public class Log {public static void i(String t,String m){}public static void d(String t,String m){}public static void w(String t,String m){}public static void w(String t,String m,Throwable e){}}''',
'android/os/Bundle.java':'''package android.os;public class Bundle extends java.util.HashMap<String,Object> {public Bundle(){}public Bundle(Bundle b){super(b);}}''',
'android/graphics/Rect.java':'''package android.graphics;public class Rect {public int width=200;public Rect(){}public Rect(Rect r){width=r.width;}public boolean isEmpty(){return width<=0;}}''',
'android/app/ActivityOptions.java':'''package android.app;import android.os.Bundle;import android.graphics.Rect;
public class ActivityOptions {int mode;Rect bounds;public static ActivityOptions makeBasic(){return new ActivityOptions();}
public static ActivityOptions fromBundle(Bundle b){ActivityOptions o=new ActivityOptions();o.mode=(Integer)b.getOrDefault("mode",0);o.bounds=(Rect)b.get("bounds");return o;}
public int getLaunchWindowingMode(){return mode;}public void setLaunchWindowingMode(int m){mode=m;}
public Rect getLaunchBounds(){return bounds;}public void setLaunchBounds(Rect b){bounds=b;}
public Bundle toBundle(){Bundle b=new Bundle();b.put("mode",mode);b.put("bounds",bounds);return b;}}''',
'com/lijinmu/arashi/xposed/HookConfig.java':'package com.lijinmu.arashi.xposed;public class HookConfig {public static String KEY_FIX_FREEFORM="freeform";}',
'com/lijinmu/arashi/xposed/ConfigManager.java':'package com.lijinmu.arashi.xposed;public class ConfigManager {public static boolean enabled;public static boolean isEnabledCached(String k){return enabled;}}',
'com/android/server/wm/WindowContainer.java':'''package com.android.server.wm;public class WindowContainer {public int mode=5;public int getWindowingMode(){return mode;}public android.graphics.Rect getBounds(){return new android.graphics.Rect();}}''',
'com/android/server/wm/Task.java':'''package com.android.server.wm;public class Task extends WindowContainer {public void getBounds(android.graphics.Rect out){}}''',
'com/android/server/wm/RootWindowContainer.java':'''package com.android.server.wm;public class RootWindowContainer {public Task task=new Task();public Task anyTaskForId(int id,int mode){if(mode!=0)throw new AssertionError("must not restore absent tasks");return task;}}''',
'com/android/server/wm/TaskDisplayArea.java':'''package com.android.server.wm;public class TaskDisplayArea {public int homes;public void moveHomeRootTaskToFront(String reason){homes++;}}''',
'com/android/server/wm/ActivityTaskManagerService.java':'''package com.android.server.wm;public class ActivityTaskManagerService {public Object mGlobalLock=new Object();public RootWindowContainer mRootWindowContainer=new RootWindowContainer();public int startActivityFromRecents(int id,android.os.Bundle b){return 7;}}''',
'com/android/server/wm/ActivityTaskSupervisor.java':'''package com.android.server.wm;public class ActivityTaskSupervisor {public int startActivityFromRecents(int pid,int uid,int task,Object options){return 0;}}''',
'Check.java':'''import java.lang.reflect.*;import android.os.Bundle;import com.android.server.wm.*;import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.*;import io.github.libxposed.api.*;
public class Check {
 interface Body{Object run(Object[] args)throws Throwable;}
 static Object call(XposedModule m,Method method,Object owner,Object[] args,Body body)throws Throwable{
 return m.callbacks.get(method).intercept(new XposedModule.Chain(){public Object getArg(int i){return args[i];}public Object getThisObject(){return owner;}
 public Object proceed(){return proceed(args);}public Object proceed(Object[] a){try{return body.run(a);}catch(Throwable e){throw new RuntimeException(e);}}});}
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] ignored)throws Throwable{
 var m=new XposedModule();FreeformHooks.hookSystemServer(m,Check.class.getClassLoader());
 var service=new ActivityTaskManagerService();var area=new TaskDisplayArea();
 Method start=service.getClass().getMethod("startActivityFromRecents",int.class,Bundle.class);
 Method home=area.getClass().getMethod("moveHomeRootTaskToFront",String.class);
 Bundle original=new Bundle();original.put("caller",42);Object[] values={9,original};
 ConfigManager.enabled=true;
 call(m,start,service,values,a->{Bundle b=(Bundle)a[1];check(b!=original&&b.get("mode").equals(5)&&b.get("caller").equals(42));check(b.get("bounds")!=null);
 call(m,home,area,new Object[]{"startActivityFromRecents"},z->{area.homes++;return null;});check(area.homes==0);
 call(m,home,area,new Object[]{"other"},z->{area.homes++;return null;});return 7;});
 check(original.size()==1&&area.homes==1);
 call(m,home,area,new Object[]{"startActivityFromRecents"},z->{area.homes++;return null;});check(area.homes==2);
 original.put("mode",1);
 call(m,start,service,values,a->{check(a[1]==original);call(m,home,area,new Object[]{"startActivityFromRecents"},z->{area.homes++;return null;});return 7;});check(area.homes==3);
 original.remove("mode");service.mRootWindowContainer.task.mode=1;
 call(m,start,service,values,a->{check(a[1]==original);return 7;});
 service.mRootWindowContainer.task.mode=5;ConfigManager.enabled=false;
 call(m,start,service,values,a->{check(a[1]==original);return 7;});
 ConfigManager.enabled=true;
 try{call(m,start,service,values,a->{throw new IllegalStateException();});throw new AssertionError();}catch(RuntimeException expected){}
 call(m,home,area,new Object[]{"startActivityFromRecents"},z->{area.homes++;return null;});check(area.homes==4);
 System.out.println("Freeform inherited bounds, copied options, explicit modes, home ordering, off switch and exception cleanup passed");
 }}'''
}
with tempfile.TemporaryDirectory(prefix='arashi-freeform-') as directory:
 p=Path(directory)
 for name,text in sources.items():
  path=p/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text)
 subprocess.run(['java','com.sun.tools.javac.Main','-d',directory,*map(str,p.rglob('*.java')),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java'),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/FreeformHooks.java')],check=True)
 subprocess.run(['java','-cp',directory,'Check'],check=True)
