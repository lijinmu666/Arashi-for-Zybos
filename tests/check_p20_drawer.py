"""Exercise P20 drawer class, activity state predicate and inherited state history."""
from pathlib import Path
import ast,re,shutil,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[1]
module=ast.parse((ROOT/'tests/check_launcher_drawer.py').read_text())
sources=ast.literal_eval(next(n.value for n in module.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='sources' for t in n.targets)))
old=sources.pop('com/android/launcher3/allapps/ActivityAllAppsContainerView.java')
sources['com/android/launcher3/allapps/AllAppsContainerView.java']=old.replace('ActivityAllAppsContainerView','AllAppsContainerView').replace(' public boolean isInAllApps(){return ((android.app.Activity)getContext()).allApps;}','')
sources['android/os/Build.java']=sources['android/os/Build.java'].replace('SDK_INT=34','SDK_INT=31')
sources['a9/a.java']='package a9;public interface a {}'
sources['com/android/launcher3/g3.java']='''package com.android.launcher3;
import com.lijinmu.arashi.xposed.hooks.CheckDrawer.Desktop;
public class g3 implements a9.a {
 public static final g3 q7=new g3(),b2=new Apps(),w8=new g3();
 public String localized(Desktop a){return this==q7?"Home":"Overview";}
 public g3 history(g3 ignored){return q7;}
 public static class Apps extends g3 {public String localized(Desktop a){return "All applications";}}
}'''
p='com/lijinmu/arashi/xposed/hooks/CheckDrawer.java';s=sources[p]
a=s.index('public static class State {');b=s.index('public static class Vertical {',a);s=s[:a]+s[b:]
s=re.sub(r'\bState\b','com.android.launcher3.g3',s).replace('ActivityAllAppsContainerView','AllAppsContainerView')
s=s.replace('public static class Desktop extends android.app.Activity {','public static class Desktop extends android.app.Activity {public boolean c1(a9.a state){return allApps&&state==com.android.launcher3.g3.b2;}')
sources[p]=s.replace('Native drawer routes,','P20 drawer routes,')
with tempfile.TemporaryDirectory(prefix='arashi-p20-drawer-') as directory:
 base=Path(directory)
 for name,text in sources.items():
  path=base/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text)
 compiler=[shutil.which('javac')] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
 subprocess.run(compiler+['-d',directory,*map(str,base.rglob('*.java')),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java'),str(ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherDrawerHooks.java')],check=True)
 subprocess.run(['java','-cp',directory,'com.lijinmu.arashi.xposed.hooks.CheckDrawer'],check=True)
