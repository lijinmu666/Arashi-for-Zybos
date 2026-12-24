"""Run task icon/menu hooks against P20, 7.10.2 and 9.1.2 signatures."""
from pathlib import Path
import ast,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[1]
module=ast.parse((ROOT/'tests/check_launcher_drawer.py').read_text())
base=ast.literal_eval(next(n.value for n in module.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='sources' for t in n.targets)))
for layout in ['p20','710','912','mixed']:
 sources={
 'io/github/libxposed/api/XposedModule.java':base['io/github/libxposed/api/XposedModule.java'],
 'android/util/Log.java':'''package android.util;public class Log {
 public static void i(String t,String m){}public static void w(String t,String m){}
 public static void w(String t,String m,Throwable e){throw new AssertionError(m,e);}}''',
 'android/graphics/drawable/Drawable.java':'package android.graphics.drawable;public class Drawable {}',
 'android/view/View.java':'''package android.view;public class View {
 public interface OnClickListener{void onClick(View v);}public interface OnLongClickListener{boolean onLongClick(View v);}
 public OnClickListener click;public OnLongClickListener longClick;
 public java.util.List<Runnable> posted=new java.util.ArrayList<>();public boolean postDelayed(Runnable r,long ms){posted.add(r);return true;}public void flush(){var pending=new java.util.ArrayList<>(posted);posted.clear();for(var r:pending)r.run();}
 public void setOnClickListener(OnClickListener l){click=l;}public void setOnLongClickListener(OnLongClickListener l){longClick=l;}}''',
 'com/lijinmu/arashi/xposed/HookConfig.java':'package com.lijinmu.arashi.xposed;public class HookConfig {public static String KEY_RECENTS_TASK_MENU="menu", KEY_RESTORE_OVERVIEW="overview";}',
 'com/lijinmu/arashi/xposed/ConfigManager.java':'package com.lijinmu.arashi.xposed;public class ConfigManager {public static boolean enabled,overview;public static boolean ready=true;public static boolean hasSettingsSnapshot(){return ready;}public static boolean isEnabledCached(String k){return k.equals("overview")?overview:enabled;}}',
 'com/android/quickstep/views/IconView.java':'package com.android.quickstep.views;public class IconView extends android.view.View {}',
 'com/android/quickstep/views/TaskView.java':'''package com.android.quickstep.views;
 import android.graphics.drawable.Drawable;
 public class TaskView {public IconView icon=new IconView();public int opened;public boolean fail;
 public IconView getIconView(){return icon;}
 SETTER
 SHOW
 }'''.replace('SETTER','public void setIcon(Drawable d){if(d==null){icon.setOnClickListener(null);icon.setOnLongClickListener(null);}}' if layout in ('p20','mixed') else 'public void setIcon(IconView i,Drawable d){icon=i;if(d==null){icon.setOnClickListener(null);icon.setOnLongClickListener(null);}}').replace('SHOW','public boolean showTaskMenu('+('' if layout in ('p20','mixed') else 'IconView i')+'){if(fail)throw new IllegalStateException();opened++;return true;}'),
 }
 if layout=='mixed':
  sources['com/android/quickstep/views/TaskView.java']=sources['com/android/quickstep/views/TaskView.java'].replace('public int opened;', 'public void setIcon(IconView i,Drawable d){}public int opened;')
 if layout not in ('p20','mixed'):
  factory,activity,container=('j3','s','f1') if layout=='710' else ('i3','o','e1')
  sources[f'com/android/launcher3/{activity}.java']=f'package com.android.launcher3;public class {activity} {{}}'
  sources[f'com/android/quickstep/views/{container}.java']=f'package com.android.quickstep.views;public class {container} {{}}'
  sources['com/android/quickstep/views/RecentsView.java']='package com.android.quickstep.views;public class RecentsView {public boolean isTaskInExpectedScrollPosition(int i){return true;}}'
  sources[f'com/android/quickstep/{factory}.java']=f'package com.android.quickstep;public class {factory} {{public java.util.List a(com.android.launcher3.{activity} a,com.android.quickstep.views.{container} c){{return java.util.List.of();}}}}'
 sources['Check.java']='''import java.lang.reflect.*;import com.lijinmu.arashi.xposed.*;
 import com.lijinmu.arashi.xposed.hooks.*;import com.android.quickstep.views.*;import io.github.libxposed.api.*;
 public class Check {
 interface Body{Object run()throws Throwable;}
 static Object call(XposedModule m,Method method,Object owner,Object[] args,Body body)throws Throwable{
 return m.callbacks.get(method).intercept(new XposedModule.Chain(){public Object getArg(int i){return args[i];}
 public Object getThisObject(){return owner;}public Object proceed(){try{return body.run();}catch(Throwable e){throw new RuntimeException(e);}}
 public Object proceed(Object[] a){return proceed();}});}
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Throwable{
 XposedModule m=new XposedModule();RecentsTaskMenuHooks.hookLauncher(m,Check.class.getClassLoader());
 TaskView task=new TaskView();var drawable=new android.graphics.drawable.Drawable();
 Method set=TaskView.class.getDeclaredMethod("setIcon",PARAMS);Object[] values=VALUES;
 ConfigManager.enabled=false;call(m,set,task,values,()->null);check(task.icon.click==null);
 ConfigManager.enabled=true;call(m,set,task,values,()->null);check(task.icon.click!=null);
 task.icon.click.onClick(task.icon);check(task.opened==1);check(task.icon.longClick.onLongClick(task.icon));check(task.opened==2);
 ConfigManager.enabled=false;task.icon.click.onClick(task.icon);check(task.opened==2);
 ConfigManager.enabled=true;task.icon=new IconView();values=VALUES;
 call(m,set,task,values,()->null);check(task.icon.longClick.onLongClick(task.icon));check(task.opened==3);
 ConfigManager.enabled=false;ConfigManager.overview=true;
 call(m,set,task,values,()->null);task.icon.click.onClick(task.icon);check(task.opened==4);
 ConfigManager.overview=false;ConfigManager.enabled=false;ConfigManager.ready=false;
 task.icon=new IconView();values=VALUES;call(m,set,task,values,()->null);
 check(task.icon.click==null&&task.icon.posted.size()==1);
 ConfigManager.enabled=true;ConfigManager.ready=true;task.icon.flush();check(task.icon.click!=null);
 task.icon.click.onClick(task.icon);check(task.opened==5);
 ConfigManager.enabled=false;ConfigManager.ready=false;
 task.icon=new IconView();values=VALUES;call(m,set,task,values,()->null);
 values[values.length-1]=null;call(m,set,task,values,()->null);
 ConfigManager.enabled=true;ConfigManager.ready=true;task.icon.flush();check(task.icon.click==null);
 SPLIT
 System.out.println("LAYOUT menu binding, click/long press, recycling and disabled switch passed");
 }}'''.replace('PARAMS','android.graphics.drawable.Drawable.class' if layout in ('p20','mixed') else 'IconView.class,android.graphics.drawable.Drawable.class').replace('VALUES','new Object[]{drawable}' if layout in ('p20','mixed') else 'new Object[]{task.icon,drawable}').replace('LAYOUT',layout)
 split=''
 if layout not in ('p20','mixed'):
  split=f'''var recents=new RecentsView();Method position=RecentsView.class.getMethod("isTaskInExpectedScrollPosition",int.class);
  check((Boolean)call(m,position,recents,new Object[]{{0}},()->true));
  var factory=new com.android.quickstep.{factory}();Method build=factory.getClass().getMethod("a",com.android.launcher3.{activity}.class,{container}.class);
  call(m,build,factory,new Object[]{{null,null}},()->{{check(!(Boolean)call(m,position,recents,new Object[]{{0}},()->true));return null;}});
  try{{call(m,build,factory,new Object[]{{null,null}},()->{{throw new IllegalStateException();}});throw new AssertionError();}}catch(RuntimeException expected){{}}
  check((Boolean)call(m,position,recents,new Object[]{{0}},()->true));'''
 sources['Check.java']=sources['Check.java'].replace('SPLIT',split)
 with tempfile.TemporaryDirectory(prefix='arashi-menu-') as directory:
  p=Path(directory)
  for name,text in sources.items():
   path=p/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text)
  subprocess.run(['java','com.sun.tools.javac.Main','-d',directory,*map(str,p.rglob('*.java')),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java'),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/RecentsTaskMenuHooks.java')],check=True)
  subprocess.run(['java','-cp',directory,'Check'],check=True)
