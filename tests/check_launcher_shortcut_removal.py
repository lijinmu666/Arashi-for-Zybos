"""Run the actual drop-target interceptor with both obfuscated ItemInfo layouts."""
from pathlib import Path
import shutil
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
for layout in ('n8', 'i8'):
    sources = {
        'android/util/Log.java': 'package android.util; public class Log {public static int i(String a,String b){return 0;} public static int w(String a,String b,Throwable e){throw new AssertionError(b,e);}}',
        'com/lijinmu/arashi/xposed/HookConfig.java': 'package com.lijinmu.arashi.xposed; public class HookConfig {public static final String KEY_LAUNCHER_SHORTCUT_REMOVAL="remove", KEY_LAUNCHER_DRAWER="drawer";}',
        'com/lijinmu/arashi/xposed/ConfigManager.java': 'package com.lijinmu.arashi.xposed; public class ConfigManager {public static boolean enabled, drawer; public static boolean isEnabledCached(String k){return k.equals("drawer") ? drawer : enabled;}}',
        'io/github/libxposed/api/XposedModule.java': '''package io.github.libxposed.api;
import java.lang.reflect.*;public class XposedModule {
public interface Chain {Object getArg(int i);Object proceed();}
public interface Interceptor {Object intercept(Chain c)throws Throwable;}
public Interceptor callback;public Method method;public XposedModule hook(Method m){method=m;return this;}
public void intercept(Interceptor c){callback=c;}}
''',
        f'{layout}/g.java': f'package {layout}; public class g {{public int a,b,c;}}',
        'com/android/launcher3/DeleteDropTarget.java': f'''package com.android.launcher3;
public class DeleteDropTarget {{public boolean supportsDrop({layout}.g item){{return false;}}}}
''',
        'Check.java': f'''import {layout}.g;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.*;
import io.github.libxposed.api.XposedModule;
public class Check {{
static void check(boolean b){{if(!b)throw new AssertionError();}}
static boolean read(XposedModule m,g item,boolean nativeValue)throws Throwable{{return (Boolean)m.callback.intercept(new XposedModule.Chain(){{
public Object getArg(int i){{return item;}}public Object proceed(){{return nativeValue;}}}});}}
public static void main(String[] args)throws Throwable{{
XposedModule m=new XposedModule();LauncherShortcutRemovalHooks.hookLauncher(m,Check.class.getClassLoader());
check(m.callback!=null&&m.method.getDeclaringClass().getSimpleName().equals("DeleteDropTarget"));
g item=new g();item.a=10;item.c=-100;
for(int type:new int[]{{1,4,5,6}}){{item.b=type;
ConfigManager.enabled=false;check(!read(m,item,false));
ConfigManager.enabled=true;check(read(m,item,false));
item.c=-101;check(read(m,item,false));item.c=42;check(read(m,item,false));
item.c=-103;check(!read(m,item,false));item.c=-100;
item.a=-1;check(!read(m,item,false));item.a=10;
}}
for(int type:new int[]{{0,2,3,7,99}}){{item.b=type;check(!read(m,item,false));check(read(m,item,true));}}
// Drawer icons can be removed independently of the shortcut/widget switch.
item.b=0;
for(boolean shortcuts:new boolean[]{{false,true}}){{
ConfigManager.enabled=shortcuts;
ConfigManager.drawer=false;check(!read(m,item,false));check(read(m,item,true));
ConfigManager.drawer=true;
for(int container:new int[]{{-100,-101,42}}){{item.c=container;check(read(m,item,false));}}
for(int container:new int[]{{-102,-103,-104,-1}}){{item.c=container;check(!read(m,item,false));}}
item.c=-100;item.a=-1;check(!read(m,item,false));item.a=10;
for(int type:new int[]{{2,3,7,99}}){{item.b=type;check(!read(m,item,false));}}
item.b=0;
}}
ConfigManager.enabled=false;item.b=6;check(!read(m,item,false));
ConfigManager.drawer=false;item.b=0;check(!read(m,item,false));
check(!read(m,null,false));
System.out.println("{layout}: shortcuts/widgets enabled, drawer workspace apps enabled, folders unchanged, unplaced entries refused, off/native fallback passed");
}}}}
''',
    }
    with tempfile.TemporaryDirectory(prefix='arashi-remove-') as directory:
        base = Path(directory)
        for name, source in sources.items():
            path = base / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source)
        compiler = [shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
        subprocess.run(compiler + ['-d',directory,*map(str,base.rglob('*.java')),
            str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherShortcutRemovalHooks.java')],check=True)
        subprocess.run(['java','-cp',directory,'Check'],check=True)
