"""Run overview hooks without bypassing native layout/alpha/split restrictions."""
from pathlib import Path
import ast,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[1]
a=ast.parse((ROOT/'tests/check_launcher_drawer.py').read_text())
base=ast.literal_eval(next(n.value for n in a.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='sources' for t in n.targets)))
sources={
'io/github/libxposed/api/XposedModule.java':base['io/github/libxposed/api/XposedModule.java'],
'android/util/Log.java':'package android.util;public class Log {public static void w(String t,String s,Throwable e){throw new AssertionError(s,e);}}',
'android/R.java':'package android;public class R {public static class attr {public static int textColorPrimary=1;}}',
'android/content/res/ColorStateList.java':'package android.content.res;public class ColorStateList {}',
'android/content/res/TypedArray.java':'package android.content.res;public class TypedArray {public static int recycled;public ColorStateList getColorStateList(int i){return new ColorStateList();}public void recycle(){recycled++;}}',
'android/content/res/Resources.java':'package android.content.res;public class Resources {public int getIdentifier(String n,String t,String p){return n.hashCode();}}',
'android/content/Context.java':'package android.content;public class Context {public String getPackageName(){return "launcher";}public android.content.res.TypedArray obtainStyledAttributes(int[] a){return new android.content.res.TypedArray();}}',
'android/view/View.java':'''package android.view;public class View {public static final int VISIBLE=0,GONE=8;public int visibility=8;public float alpha=.4f;public java.util.Map<Integer,View> children=new java.util.HashMap<>();
public void setVisibility(int v){visibility=v;}public android.content.Context getContext(){return new android.content.Context();}public android.content.res.Resources getResources(){return new android.content.res.Resources();}public View findViewById(int id){return children.get(id);}}''',
'android/widget/TextView.java':'package android.widget;public class TextView extends android.view.View {public boolean colored;public void setTextColor(android.content.res.ColorStateList c){colored=true;}}',
'com/lijinmu/arashi/xposed/BehaviorCompatibility.java':'package com.lijinmu.arashi.xposed;public class BehaviorCompatibility {public static boolean isLauncherLongPressSupported(){return true;}}',
'com/lijinmu/arashi/xposed/HookConfig.java':'package com.lijinmu.arashi.xposed;public class HookConfig {public static String KEY_RESTORE_OVERVIEW="overview";}',
'com/lijinmu/arashi/xposed/ConfigManager.java':'package com.lijinmu.arashi.xposed;public class ConfigManager {public static boolean enabled;public static boolean isEnabledCached(String key){return enabled;}}',
'com/android/quickstep/views/TaskView.java':'package com.android.quickstep.views;public class TaskView {public android.widget.TextView title_tv=new android.widget.TextView();public void onFinishInflate(){title_tv.visibility=0;}}',
'com/android/quickstep/views/OverviewActionsView.java':'package com.android.quickstep.views;public class OverviewActionsView extends android.view.View {public void onFinishInflate(){}}',
'com/android/quickstep/views/RecentsView.java':'''package com.android.quickstep.views;public class RecentsView {public OverviewActionsView mActionsView=new OverviewActionsView();public android.widget.TextView mClearAllButton=new android.widget.TextView();public boolean grid=true,disallow=true;public void init(Object a,Object b){}public void setDisallowScrollToClearAll(boolean b){disallow=b;}}''',
'Check.java':'''import java.lang.reflect.*;import android.view.*;import com.android.quickstep.views.*;import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.*;import io.github.libxposed.api.*;
public class Check {static Object call(XposedModule m,Method method,Object owner,Object... args)throws Throwable {return m.callbacks.get(method).intercept(new XposedModule.Chain(){public Object getThisObject(){return owner;}public Object getArg(int i){return args[i];}public Object proceed(){return proceed(args);}public Object proceed(Object[] a){try{return method.invoke(owner,a);}catch(Exception e){throw new RuntimeException(e);}}});}
static void check(boolean b){if(!b)throw new AssertionError();}
public static void main(String[] args)throws Throwable {
var m=new XposedModule();QuickstepOverviewHooks.hookLauncher(m,Check.class.getClassLoader());
var task=new TaskView();Method inflate=TaskView.class.getMethod("onFinishInflate");
call(m,inflate,task);check(task.title_tv.visibility==0);
ConfigManager.enabled=true;call(m,inflate,task);check(task.title_tv.visibility==View.GONE);
var recents=new RecentsView();var actions=recents.mActionsView;
for(String n:new String[]{"action_buttons","action_screenshot","action_share","clear_all_btn","action_split"})actions.children.put(n.hashCode(),new View());
Method init=RecentsView.class.getMethod("init",Object.class,Object.class);call(m,init,recents,null,null);
check(recents.grid&&!recents.disallow&&recents.mClearAllButton.visibility==0&&recents.mClearAllButton.colored);
check(actions.children.get("action_screenshot".hashCode()).visibility==0&&actions.children.get("clear_all_btn".hashCode()).visibility==8);
check(actions.children.get("action_split".hashCode()).visibility==8&&actions.alpha==.4f&&recents.mClearAllButton.alpha==.4f);
check(android.content.res.TypedArray.recycled==1);
Method scroll=RecentsView.class.getMethod("setDisallowScrollToClearAll",boolean.class);call(m,scroll,recents,true);check(!recents.disallow);
ConfigManager.enabled=false;call(m,scroll,recents,true);check(recents.disallow);
System.out.println("Overview: opt-in, native controls, tablet grid, alpha/split preservation and scroll switch passed");}}
'''
}
with tempfile.TemporaryDirectory(prefix='arashi-overview-') as directory:
 p=Path(directory)
 for name,text in sources.items():
  f=p/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text)
 subprocess.run(['java','com.sun.tools.javac.Main','-d',directory,*map(str,p.rglob('*.java')),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java'),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/QuickstepOverviewHooks.java')],check=True)
 subprocess.run(['java','-cp',directory,'Check'],check=True)
