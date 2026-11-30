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
'android/graphics/drawable/Drawable.java': values['DRAWABLE'],
'android/graphics/drawable/AdaptiveIconDrawable.java': values['ADAPTIVE'],
'android/graphics/Bitmap.java': 'package android.graphics; public class Bitmap {}',
'android/content/Context.java': 'package android.content; public class Context {}',
'android/content/res/Configuration.java': '''package android.content.res; public class Configuration {
public int uiMode; public static final int UI_MODE_NIGHT_MASK=48,UI_MODE_NIGHT_YES=32;}''',
'android/content/res/Resources.java': '''package android.content.res; public class Resources {
public Configuration getConfiguration(){return new Configuration();}}''',
'android/content/res/ColorStateList.java': 'package android.content.res; public class ColorStateList {public int getDefaultColor(){return 0;}}',
'android/view/ViewParent.java': 'package android.view; public interface ViewParent {ViewParent getParent();}',
'android/view/View.java': '''package android.view; public class View implements ViewParent {
public ViewParent getParent(){return null;} public Object getTag(){return null;}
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
for package, name in [('g8','v'),('b8','x')]:
    sources[f'{package}/{name}.java'] = f'''package {package};
import android.graphics.*;import android.graphics.drawable.*;
public class {name} extends Drawable {{public int version=1;public boolean fail;
public void a(Canvas c,Rect r){{if(fail)throw new IllegalStateException();c.artwork=version;}}
public void draw(Canvas c){{a(c,getBounds());}}}}
'''
sources['Check.java'] = '''import android.graphics.*;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.*;
import io.github.libxposed.api.XposedModule;
public class Check {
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
 // Task icons also keep the current supplied artwork on every frame.
 var task=new com.android.quickstep.views.IconView();var icon=new b8.x();icon.setBounds(bounds);task.icon=icon;
 Canvas c=new Canvas();m.invoke(task,"onDraw",new Class[]{Canvas.class},c);check(c.artwork==1&&c.depth==0);
 icon.version=3;c=new Canvas();m.invoke(task,"onDraw",new Class[]{Canvas.class},c);check(c.artwork==3&&c.depth==0);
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
