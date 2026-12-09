"""Exercise native drawer routing with obfuscated state names and unrelated gestures."""
from pathlib import Path
import shutil
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
sources = {
'android/content/Context.java':'package android.content; public class Context {}',
'android/content/ContextWrapper.java':'package android.content; public class ContextWrapper extends Context {public Context getBaseContext(){return this;}}',
'android/app/Activity.java':'package android.app; public class Activity extends android.content.Context {public boolean allApps;}',
'android/view/ViewTreeObserver.java':"""package android.view;
import java.util.*;
public class ViewTreeObserver {
 public interface OnPreDrawListener {boolean onPreDraw();}
 public List<OnPreDrawListener> listeners=new ArrayList<>();
 public void addOnPreDrawListener(OnPreDrawListener l){listeners.add(l);}
 public void draw(){for(var l:listeners)l.onPreDraw();}
}""",
'android/view/View.java':"""package android.view;
public class View {
 public static final int VISIBLE=0,INVISIBLE=4,GONE=8;
 private android.content.Context context;
 private int visibility=GONE;
 private float alpha=0,translation=300;
 private ViewTreeObserver observer=new ViewTreeObserver();
 public View(android.content.Context c){context=c;}
 public android.content.Context getContext(){return context;}
 public int getVisibility(){return visibility;}
 public void setVisibility(int v){visibility=v;}
 public float getAlpha(){return alpha;}
 public void setAlpha(float a){alpha=a;}
 public float getTranslationY(){return translation;}
 public void setTranslationY(float y){translation=y;}
 public int getWidth(){return visibility==GONE?0:100;}
 public int getHeight(){return visibility==GONE?0:200;}
 public Object getParent(){return null;}
 public boolean postDelayed(Runnable r,long delay){r.run();return true;}
 public boolean post(Runnable r){r.run();return true;}
 public ViewTreeObserver getViewTreeObserver(){return observer;}
 public void requestLayout(){}
}""",
'com/android/launcher3/Workspace.java':"""package com.android.launcher3;
public class Workspace {public boolean switching;public boolean isSwitchingState(){return switching;}}""",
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
public class ActivityAllAppsContainerView extends android.view.View {
 public ActivityAllAppsContainerView(android.content.Context c){super(c);}
 public String getDescription(){return "All applications";}
 public boolean isInAllApps(){return ((android.app.Activity)getContext()).allApps;}
}
""",
'com/lijinmu/arashi/xposed/hooks/CheckDrawer.java':"""package com.lijinmu.arashi.xposed.hooks;
import java.lang.reflect.*;import com.lijinmu.arashi.xposed.*;import io.github.libxposed.api.*;
import com.android.launcher3.dragndrop.*;import com.android.launcher3.allapps.*;
public class CheckDrawer {
public static class Desktop extends android.app.Activity {private ActivityAllAppsContainerView renamed=new ActivityAllAppsContainerView(this);
 private com.android.launcher3.Workspace workspace=new com.android.launcher3.Workspace();}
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
 var drawer=desktop.renamed;
 check(drawer.getVisibility()==android.view.View.GONE&&drawer.getWidth()==0);
 desktop.workspace.switching=true;
 desktop.allApps=true;
 layer.getViewTreeObserver().draw();
 check(drawer.getVisibility()==android.view.View.INVISIBLE&&drawer.getWidth()>0);
 check(drawer.getAlpha()==0f&&drawer.getTranslationY()==300f);
 desktop.workspace.switching=false;
 layer.getViewTreeObserver().draw();
 check(drawer.getVisibility()==android.view.View.VISIBLE);
 check(drawer.getAlpha()==1f&&drawer.getTranslationY()==0f);
 desktop.allApps=false;
 layer.getViewTreeObserver().draw();
 check(drawer.getVisibility()==android.view.View.INVISIBLE);
 check(call(m,select,vertical,State.q7,true)==State.b2);
 check(call(m,select,vertical,State.q7,false)==State.q7);
 check(call(m,select,vertical,State.b2,false)==State.q7);
 check(call(m,select,vertical,State.w8,true)==State.w8);
 check(call(m,other,horizontal,State.q7,true)==State.w8);
 Method locked=DisabledNavbar.class.getMethod("obfuscated",State.class,boolean.class);
 check(call(m,locked,disabledNavbar,State.q7,true)==State.q7);
 check(call(m,select,new Vertical(),State.q7,true)==State.q7);
 int count=m.callbacks.size();call(m,create,layer);check(m.callbacks.size()==count);
 check(layer.getViewTreeObserver().listeners.size()==1);
 ConfigManager.enabled=false;check(call(m,select,vertical,State.q7,true)==State.q7);
 layer.getViewTreeObserver().draw();
 check(drawer.getVisibility()==android.view.View.GONE);
 System.out.println("Native drawer routes, layout measurement, transition boundaries, return and disabled restoration passed");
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
