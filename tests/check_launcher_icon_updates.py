"""Execute actual launcher mask interceptors while artwork changes in place."""
import ast
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
# Reuse the geometry test's minimal Android drawing API without running its tests.
values = {}
for node in ast.parse((ROOT / 'tests/check_ios_icon.py').read_text()).body:
    if isinstance(node, ast.Assign) and isinstance(node.targets[0], ast.Name):
        try:
            values[node.targets[0].id] = ast.literal_eval(node.value)
        except (ValueError, TypeError):
            pass
sources = {f'android/graphics/{name}.java': f'package android.graphics; public class {name} {{{body}}}'
           for name, body in values['STUBS'].items()}
sources['android/graphics/Canvas.java'] = '''package android.graphics;
public class Canvas { public int depth,clips,artwork; public float tx,ty;
 public int save(){return ++depth;} public int saveLayer(RectF r,Paint p){return ++depth;}
 public void translate(float x,float y){tx+=x;ty+=y;} public void clipPath(Path p){clips++;}
 public void restoreToCount(int n){depth=n-1;} public void drawPath(Path p,Paint a){} }
'''
sources['android/graphics/Paint.java'] = sources['android/graphics/Paint.java'].replace('public void setAlpha', 'public void setColor(int c){} public void setAlpha')
sources.update({
'android/graphics/drawable/Drawable.java': values['DRAWABLE'].replace('public void setCallback(Callback c){}', 'Callback cb;public void setCallback(Callback c){cb=c;}public Callback getCallback(){return cb;}'),
'android/graphics/drawable/AdaptiveIconDrawable.java': values['ADAPTIVE'],
'android/graphics/Bitmap.java': 'package android.graphics; public class Bitmap {public int generation; public int getGenerationId(){return generation;}}',
'android/content/Context.java': '''package android.content; public class Context {
public <T>T getSystemService(Class<T> type){return type.cast(new android.content.pm.LauncherApps());}}''',
'android/content/ComponentName.java': '''package android.content;public class ComponentName {
public final String name; public ComponentName(String n){name=n;}
public boolean equals(Object o){return o instanceof ComponentName&&name.equals(((ComponentName)o).name);}
public int hashCode(){return name.hashCode();}}''',
'android/content/Intent.java': '''package android.content;public class Intent {
ComponentName component;public Intent setComponent(ComponentName c){component=c;return this;}
public ComponentName getComponent(){return component;}}''',
'android/os/UserHandle.java': 'package android.os;public class UserHandle {}',
'android/os/Process.java': '''package android.os;public class Process {
public static final UserHandle USER=new UserHandle();public static UserHandle myUserHandle(){return USER;}}''',
'android/content/pm/LauncherApps.java': '''package android.content.pm;import android.content.*;
public class LauncherApps {public static int loads;public static int version=10;
public LauncherActivityInfo resolveActivity(Intent i,android.os.UserHandle u){loads++;return new LauncherActivityInfo(i.getComponent());}}''',
'android/content/pm/LauncherActivityInfo.java': '''package android.content.pm;
import android.graphics.*;import android.graphics.drawable.*;import android.content.*;
public class LauncherActivityInfo {ComponentName c;public LauncherActivityInfo(ComponentName v){c=v;}
public ComponentName getComponentName(){return c;}public Drawable getIcon(int density){int version=LauncherApps.version;
return new Drawable(){public void draw(Canvas canvas){canvas.artwork=version;}};}}''',
'android/content/res/Configuration.java': '''package android.content.res; public class Configuration {
public int uiMode; public static final int UI_MODE_NIGHT_MASK=48,UI_MODE_NIGHT_YES=32;}''',
'android/content/res/Resources.java': '''package android.content.res; public class Resources {
public Configuration getConfiguration(){return new Configuration();}}''',
'android/content/res/ColorStateList.java': 'package android.content.res; public class ColorStateList {public int getDefaultColor(){return 0;}}',
'android/view/ViewParent.java': 'package android.view; public interface ViewParent {ViewParent getParent();}',
'android/view/View.java': '''package android.view; public class View implements ViewParent,android.graphics.drawable.Drawable.Callback {
public void invalidateDrawable(android.graphics.drawable.Drawable d){}public void scheduleDrawable(android.graphics.drawable.Drawable d,Runnable r,long t){}public void unscheduleDrawable(android.graphics.drawable.Drawable d,Runnable r){}
public ViewParent getParent(){return null;} public Object tag;public Object getTag(){return tag;} public android.content.Context getContext(){return new android.content.Context();}
public android.content.res.Resources getResources(){return new android.content.res.Resources();}}''',
'android/widget/ImageView.java': '''package android.widget;
import android.graphics.*;import android.graphics.drawable.*;
public class ImageView extends android.view.View {
Drawable d;public Drawable getDrawable(){return d;}
public void setImageDrawable(Drawable v){d=v;}public void setImageBitmap(Bitmap b){}
public void setImageResource(int r){}public void onDraw(Canvas c){if(d!=null)d.draw(c);}}
''',
'android/util/Log.java': '''package android.util; public class Log {
public static int w(String t,String s,Throwable e){return 0;} public static int i(String t,String s){return 0;}}''',
'com/lijinmu/arashi/xposed/ConfigManager.java': '''package com.lijinmu.arashi.xposed;
public class ConfigManager {public static boolean enabled=true;public static boolean isEnabledCached(String k){return enabled;}}''',
'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed;
public class HookConfig {public static final String KEY_IOS_SYSTEM_ICON_MASK="mask";}''',
'io/github/libxposed/api/XposedModule.java': '''package io.github.libxposed.api;
import java.lang.reflect.*;import java.util.*;
public class XposedModule {
 public interface Chain {Object proceed() throws Throwable;Object getThisObject();Object getArg(int i);}
 public interface Interceptor {Object intercept(Chain c) throws Throwable;}
 public final Map<Method,Interceptor> hooks=new HashMap<>();
 public Registration hook(Method m){return new Registration(m);}
 public class Registration {Method m;Registration(Method v){m=v;}public void intercept(Interceptor c){hooks.put(m,c);}}
 public Object invoke(Object target,String name,Class<?>[] types,Object...args) throws Throwable {
 Method m=target.getClass().getDeclaredMethod(name,types);
 Interceptor i=hooks.get(m);if(i==null)throw new AssertionError("Hook missing: "+m);
 return i.intercept(new Chain(){public Object getThisObject(){return target;}public Object getArg(int n){return args[n];}
 public Object proceed() throws Throwable {try{return m.invoke(target,args);}catch(InvocationTargetException e){throw e.getCause();}}});}
}''',
'com/android/quickstep/views/IconView.java': '''package com.android.quickstep.views;
import android.graphics.*;import android.graphics.drawable.*;
public class IconView extends android.view.View {
 public Drawable icon;public Drawable getDrawable(){return icon;}public void onDraw(Canvas c){icon.draw(c);}}
''',
'com/android/launcher3/folder/a0.java': '''package com.android.launcher3.folder;
import android.graphics.*;public class a0 {public int l=64,m=0,n=0;public float e=1;
public android.view.View k=new android.view.View();public int calls;public void c(Canvas c){calls++;}}
''',
'com/android/launcher3/folder/b0.java': '''package com.android.launcher3.folder;
public class b0 {public float l;public void c(android.graphics.Canvas c){throw new AssertionError("wrong obfuscated class");}}''',
})
sources['android/content/Context.java'] = sources['android/content/Context.java'].replace('public <T>', 'public Context getApplicationContext(){return this;}public <T>')
sources['com/lijinmu/arashi/xposed/HookConfig.java'] = sources['com/lijinmu/arashi/xposed/HookConfig.java'].replace('KEY_IOS_SYSTEM_ICON_MASK','KEY_IOS_ICONS')
sources['android/content/ComponentName.java'] = sources['android/content/ComponentName.java'].replace('public int hashCode()', 'public String getPackageName(){return name;}public int hashCode()')
sources['android/content/Intent.java'] = sources['android/content/Intent.java'].replace('ComponentName component;', 'ComponentName component;public String shortcut; public String getStringExtra(String k){return shortcut;}')
sources['android/os/UserHandle.java'] = 'package android.os;public class UserHandle {public static UserHandle getUserHandleForUid(int uid){return Process.USER;}}'
sources['android/graphics/drawable/Drawable.java'] = sources['android/graphics/drawable/Drawable.java'].replace('public int getOpacity()', 'public int getAlpha(){return 255;}public ColorFilter getColorFilter(){return null;}public int getOpacity()')
sources.update({
'android/os/Bundle.java':'package android.os;public class Bundle {}',
'android/content/pm/ShortcutInfo.java':'package android.content.pm;public class ShortcutInfo {public String getId(){return "test-shortcut";}}',
'android/content/pm/PackageManager.java':'package android.content.pm;public class PackageManager {public android.content.Intent getLaunchIntentForPackage(String p){return null;}}',
'android/view/Window.java':'package android.view;public class Window {public View getDecorView(){return new View();}}',
'android/app/Activity.java':'''package android.app;public class Activity extends android.content.Context {
public android.content.Intent getIntent(){return new android.content.Intent();}public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}public android.view.Window getWindow(){return new android.view.Window();}}''',
'android/view/ViewGroup.java':'package android.view;public class ViewGroup extends View {public int getChildCount(){return 0;}public View getChildAt(int i){return null;}}',
'android/graphics/drawable/DrawableWrapper.java':'''package android.graphics.drawable;
public class DrawableWrapper extends Drawable {public Drawable inner;public Drawable getDrawable(){return inner;}public void draw(android.graphics.Canvas c){inner.draw(c);}}''',
'android/graphics/drawable/BitmapDrawable.java':'''package android.graphics.drawable;
public class BitmapDrawable extends Drawable {public android.graphics.Bitmap bitmap=new android.graphics.Bitmap();public android.graphics.Bitmap getBitmap(){return bitmap;}public void draw(android.graphics.Canvas c){}}''',
})
sources['android/content/pm/LauncherApps.java'] = sources['android/content/pm/LauncherApps.java'].replace('public static int loads;', '''public static class ShortcutQuery {
public ShortcutQuery setPackage(String p){return this;}public ShortcutQuery setShortcutIds(java.util.List<String> ids){return this;}public ShortcutQuery setQueryFlags(int f){return this;}}
public java.util.List<ShortcutInfo> getShortcuts(ShortcutQuery q,android.os.UserHandle u){return java.util.List.of(new ShortcutInfo());}
public android.graphics.drawable.Drawable getShortcutIconDrawable(ShortcutInfo s,int d){return new android.graphics.drawable.Drawable(){public void draw(android.graphics.Canvas c){c.artwork=777;}};}
public static int loads;''')

sources['android/graphics/Bitmap.java'] = sources['android/graphics/Bitmap.java'].replace('public int generation;', 'public enum Config {ARGB_8888} public static Bitmap createBitmap(int w,int h,Config c){return new Bitmap();}public int generation;')
sources['android/graphics/Canvas.java'] = sources['android/graphics/Canvas.java'].replace('public int depth', 'public Canvas(){}public Canvas(Bitmap b){}public int depth')
sources['android/content/Context.java'] = sources['android/content/Context.java'].replace('public Context getApplicationContext()', 'public android.content.res.Resources getResources(){return new android.content.res.Resources();}public Context getApplicationContext()')
sources['android/graphics/drawable/BitmapDrawable.java'] = sources['android/graphics/drawable/BitmapDrawable.java'].replace('public android.graphics.Bitmap bitmap=', 'public BitmapDrawable(){}public BitmapDrawable(android.content.res.Resources r,android.graphics.Bitmap b){bitmap=b;}public android.graphics.Bitmap bitmap=')
sources['android/content/Context.java'] = sources['android/content/Context.java'].replace('public Context getApplicationContext()', 'public String getPackageName(){return "launcher";}public Context getApplicationContext()')
sources['android/content/ComponentName.java'] = sources['android/content/ComponentName.java'].replace('public ComponentName(String n)', 'public ComponentName(String p,String n){name=p+n;}public ComponentName(String n)')
sources['android/view/View.java'] = sources['android/view/View.java'].replace('public ViewParent getParent(){return null;}', 'public ViewParent parent;public ViewParent getParent(){return parent;}')
sources['com/android/systemui/shared/recents/model/Task.java'] = 'package com.android.systemui.shared.recents.model;\npublic class Task {public Key key=new Key();public android.content.ComponentName getTopComponent(){return key.getComponent();}\npublic static class Key {public int userId;public android.content.ComponentName getComponent(){return new android.content.ComponentName("TaskActivity");}}}'
sources['com/android/quickstep/views/TaskView.java'] = 'package com.android.quickstep.views;\npublic class TaskView extends android.view.View {public final com.android.systemui.shared.recents.model.Task task=new com.android.systemui.shared.recents.model.Task();public Object[] getTaskIdAttributeContainers(){return new Object[0];}public Object getTask(){return task;}}'
for package, name in [('g8','v'),('b8','x')]:
    sources[f'{package}/{name}.java'] = f'''package {package};
import android.graphics.*;import android.graphics.drawable.*;
public class {name} extends Drawable {{public Paint a=new Paint(1);public Bitmap b=new Bitmap();public int version=1;public boolean fail;
public void a(Canvas c,Rect r){{if(fail)throw new IllegalStateException();c.artwork=version;}}
public void draw(Canvas c){{a(c,getBounds());}}}}
'''
sources['Check.java'] = '''import android.graphics.*;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.*;
import io.github.libxposed.api.XposedModule;
public class Check {
 static class Item {public android.content.Intent intent;}
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Throwable{
 XposedModule m=new XposedModule();LauncherIconHooks.hookLauncher(m,Check.class.getClassLoader(),false);
 Rect bounds=new Rect(0,0,64,64);
 for(Object target:new Object[]{new g8.v(),new b8.x()}){
 Canvas c=new Canvas();m.invoke(target,"a",new Class[]{Canvas.class,Rect.class},c,bounds);
 check(c.artwork==1&&c.clips==1&&c.depth==0);
 // Simulate the same drawable changing its artwork after an app switches icon.
 target.getClass().getField("version").setInt(target,2);
 c=new Canvas();m.invoke(target,"a",new Class[]{Canvas.class,Rect.class},c,bounds);
 check(c.artwork==2&&c.clips==1&&c.depth==0);
 ConfigManager.enabled=false;c=new Canvas();m.invoke(target,"a",new Class[]{Canvas.class,Rect.class},c,bounds);
 check(c.artwork==2&&c.clips==0&&c.depth==0);ConfigManager.enabled=true;
 target.getClass().getField("fail").setBoolean(target,true);c=new Canvas();
 try{m.invoke(target,"a",new Class[]{Canvas.class,Rect.class},c,bounds);throw new AssertionError();}
 catch(IllegalStateException expected){}check(c.depth==0);
 }
 // Flattened desktop art must be replaced with the exact bound activity's raw art.
 b8.x desktop=new b8.x();android.view.View view=new android.view.View();Item item=new Item();
 item.intent=new android.content.Intent().setComponent(new android.content.ComponentName("AliasOne"));
 view.tag=item;desktop.setCallback(view);Canvas raw=new Canvas();
 m.invoke(desktop,"a",new Class[]{Canvas.class,Rect.class},raw,bounds);check(raw.artwork==10&&raw.depth==0);
 // No per-frame package lookup when native bitmap and component are unchanged.
 int loads=android.content.pm.LauncherApps.loads;
 m.invoke(desktop,"a",new Class[]{Canvas.class,Rect.class},new Canvas(),bounds);check(loads==android.content.pm.LauncherApps.loads);
 android.content.pm.LauncherApps.version=20;desktop.b.generation++;
 raw=new Canvas();m.invoke(desktop,"a",new Class[]{Canvas.class,Rect.class},raw,bounds);check(raw.artwork==20);
 android.content.pm.LauncherApps.version=30;
 item.intent.setComponent(new android.content.ComponentName("AliasTwo"));
 raw=new Canvas();m.invoke(desktop,"a",new Class[]{Canvas.class,Rect.class},raw,bounds);check(raw.artwork==30);
 android.content.pm.LauncherApps.version=40;desktop.b=new Bitmap();
 raw=new Canvas();m.invoke(desktop,"a",new Class[]{Canvas.class,Rect.class},raw,bounds);check(raw.artwork==40);
 // A deep shortcut must use its own artwork rather than its owning app icon.
 item.intent.shortcut="test-shortcut";desktop.b=new Bitmap();raw=new Canvas();
 m.invoke(desktop,"a",new Class[]{Canvas.class,Rect.class},raw,bounds);check(raw.artwork==777);
 item.intent.shortcut=null;
 // Task icons also keep the current supplied artwork on every frame.
 var task=new com.android.quickstep.views.IconView();var icon=new b8.x();icon.setBounds(bounds);task.icon=icon;
 Canvas c=new Canvas();m.invoke(task,"onDraw",new Class[]{Canvas.class},c);check(c.artwork==1&&c.depth==0);
 icon.version=3;c=new Canvas();m.invoke(task,"onDraw",new Class[]{Canvas.class},c);check(c.artwork==3&&c.depth==0);
 // Recent task header resolves its own task component, including BitmapDrawable headers.
 var header=new com.android.quickstep.views.IconView();header.parent=new com.android.quickstep.views.TaskView();
 var flat=new android.graphics.drawable.BitmapDrawable();flat.setBounds(bounds);header.icon=flat;
 android.content.pm.LauncherApps.version=88;c=new Canvas();
 m.invoke(header,"onDraw",new Class[]{Canvas.class},c);check(c.artwork==88&&c.depth==0);
 android.content.pm.LauncherApps.version=89;flat.bitmap.generation++;c=new Canvas();
 m.invoke(header,"onDraw",new Class[]{Canvas.class},c);check(c.artwork==89&&c.depth==0);
 LauncherFolderHooks.hookLauncher(m,Check.class.getClassLoader(),false);
 var folder=new com.android.launcher3.folder.a0();c=new Canvas();m.invoke(folder,"c",new Class[]{Canvas.class},c);
 check(folder.calls==0&&c.clips==1);ConfigManager.enabled=false;
 m.invoke(folder,"c",new Class[]{Canvas.class},new Canvas());check(folder.calls==1);
 System.out.println("Launcher 7.10/9.1 mask: current artwork, updates, off behavior, canvas restoration and folder selection passed");
 }}'''
with tempfile.TemporaryDirectory(prefix='arashi-launcher-icons-') as directory:
    base = Path(directory)
    for name, source in sources.items():
        p = base / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(source)
    java = ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed'
    real = [java / 'Reflect.java', *[java / 'hooks' / (n + '.java') for n in
            ('LauncherIconHooks','LauncherIconDetailsHooks','LauncherFolderHooks','IosIconDrawable')]]
    compiler = [shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
    subprocess.run(compiler + ['-d',directory,*map(str,base.rglob('*.java')),*map(str,real)],check=True)
    subprocess.run(['java','-cp',directory,'Check'],check=True)
