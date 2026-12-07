"""Compile and execute real 3.4.0 wallpaper replacements; exercise native rejection paths."""
from pathlib import Path
import ast
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
tree = ast.parse((ROOT / 'tests/check_behavior_hooks.py').read_text())
base = ast.literal_eval(next(n.value for n in tree.body if isinstance(n, ast.Assign)
                            and any(isinstance(t, ast.Name) and t.id == 'SOURCES' for t in n.targets)))
module = base['io/github/libxposed/api/XposedModule.java'].replace(
 'public Object getArg(int i) { return args[i]; }',
 'public Object getArg(int i) { return args[i]; } public java.util.List<Object> getArgs(){return java.util.Arrays.asList(args);}')
SOURCES = {
'io/github/libxposed/api/XposedModule.java': module,
'android/util/Log.java': '''package android.util; public class Log {
 public static void i(String t,String m){} public static void w(String t,String m,Throwable e){} }''',
'android/util/SparseArray.java': '''package android.util; public class SparseArray<T> {
 java.util.Map<Integer,T> values=new java.util.HashMap<>();
 public T get(int key){return values.get(key);} public void put(int key,T value){values.put(key,value);} }''',
'android/content/ComponentName.java': 'package android.content; public class ComponentName {}',
'android/graphics/Rect.java': '''package android.graphics; public class Rect {
 public int left,top,right,bottom; public Rect(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
 public int width(){return right-left;} public int height(){return bottom-top;}
 public void set(Rect r){left=r.left;right=r.right;top=r.top;bottom=r.bottom;} }''',
'android/os/Bundle.java': 'package android.os; public class Bundle {public int id;}',
'android/os/ParcelFileDescriptor.java': 'package android.os; public class ParcelFileDescriptor {}',
'android/os/SystemProperties.java': '''package android.os; public class SystemProperties {
 public static String get(String key){return System.getProperty("test.version","V3.4.0");} }''',
'android/os/Binder.java': '''package android.os; public class Binder {
 public static long identity=47; public static int getCallingPid(){return 101;}
 public static int getCallingUid(){return 10234;}
 public static long clearCallingIdentity(){long old=identity;identity=0;return old;}
 public static void restoreCallingIdentity(long id){identity=id;} }''',
'android/app/IWallpaperManager.java': 'package android.app; public interface IWallpaperManager { public static class Stub {public void onTransact(){}} }',
'android/app/IWallpaperManagerCallback.java': 'package android.app; public interface IWallpaperManagerCallback {}',
'android/app/ActivityManager.java': '''package android.app; public class ActivityManager {
 public static boolean denyUser;
 public static int handleIncomingUser(int pid,int uid,int user,boolean all,boolean full,String name,String caller){
 if(pid!=101||uid!=10234||all||!full||caller!=null)throw new AssertionError();
 if(denyUser)throw new SecurityException("cross user denied"); return user+10; } }''',
'com/lijinmu/arashi/xposed/ConfigManager.java': '''package com.lijinmu.arashi.xposed;
 public class ConfigManager {public static boolean enabled;public static boolean isEnabled(String k){return enabled;}}''',
'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed;
 public class HookConfig {public static final String KEY_ALLOW_WALLPAPER="wallpaper";}''',
'com/android/server/wallpaper/ZybWallpaperInjector.java': 'package com.android.server.wallpaper; public class ZybWallpaperInjector {}',
'com/android/server/wallpaper/WallpaperManagerService.java': '''package com.android.server.wallpaper;
import android.os.*;import android.graphics.Rect;import android.content.ComponentName;import android.app.IWallpaperManagerCallback;
public class WallpaperManagerService {
 private Object mLock=new Object(); private android.util.SparseArray<WallpaperData> mLockWallpaperMap=new android.util.SparseArray<>();
 public boolean appops=true,policy=true,permission=true,foreground=true,failWrite,failBind,nullFd;
 public int writes,binds,migrations,lastUser,originalCalls;public String lastPkg,lastName;
 public ComponentName component;public WallpaperData data=new WallpaperData();
 public ParcelFileDescriptor descriptor=new ParcelFileDescriptor();
 public static class WallpaperData {
 public boolean imageWallpaperPending,fromForegroundApp,allowBackup;public int whichPending;
 public IWallpaperManagerCallback setComplete;public Rect cropHint=new Rect(0,0,0,0); }
 public boolean isWallpaperSupported(String pkg){
 if(Binder.identity!=47)throw new AssertionError();lastPkg=pkg;return appops;}
 public boolean isSetWallpaperAllowed(String pkg){
 if(Binder.identity!=47)throw new AssertionError();return policy&&"real.caller".equals(pkg);}
 private void checkPermission(String p){if(!permission)throw new SecurityException(p);}
 public Boolean lambda$setWallpaper$10$WallpaperManagerService(String pkg){
 if(Binder.identity!=0||!"real.caller".equals(pkg))throw new AssertionError();return foreground;}
 private void migrateSystemToLockWallpaperLocked(int user){migrations++;lastUser=user;}
 private WallpaperData getWallpaperSafeLocked(int user,int which){lastUser=user;return data;}
 public ParcelFileDescriptor updateWallpaperBitmapLocked(String name,WallpaperData target,Bundle extras){
 if(Binder.identity!=0||target!=data)throw new AssertionError();writes++;lastName=name;
 if(failWrite)throw new IllegalStateException("write failed");if(extras!=null)extras.id=152;
 return nullFd?null:descriptor;}
 private void setWallpaperComponent(ComponentName c,int user){
 checkPermission("android.permission.SET_WALLPAPER_COMPONENT");
 if(failBind)throw new IllegalStateException("bind failed");component=c;lastUser=user;binds++;}
 public void setWallpaperComponentChecked(ComponentName c,String pkg,int user){originalCalls++;}
 public ParcelFileDescriptor setWallpaper(String name,String pkg,Rect hint,boolean backup,Bundle extras,int which,
 IWallpaperManagerCallback callback,int user){originalCalls++;return null;}
}''',
'Check.java': '''import java.lang.reflect.*;import io.github.libxposed.api.XposedModule;
import com.lijinmu.arashi.xposed.*;import com.lijinmu.arashi.xposed.hooks.LegacyWallpaperHooks;
import com.android.server.wallpaper.WallpaperManagerService;import android.os.*;import android.graphics.Rect;
import android.content.ComponentName;import android.app.IWallpaperManagerCallback;
public class Check {
 static void check(boolean b){if(!b)throw new AssertionError();}
 interface Action{void run()throws Throwable;}
 static void fails(Class<?> type,Action a)throws Throwable {try{a.run();throw new AssertionError("no failure");}
 catch(Throwable e){if(!type.isInstance(e))throw e;}check(Binder.identity==47);}
 static ClassLoader loader(boolean injector,boolean dataMissing){return new ClassLoader(Check.class.getClassLoader()){
 protected Class<?> loadClass(String n,boolean r)throws ClassNotFoundException {
 if((!injector&&n.endsWith("ZybWallpaperInjector"))||(dataMissing&&n.endsWith("$WallpaperData")))throw new ClassNotFoundException(n);
 return super.loadClass(n,r);}};}
 public static void main(String[] ignored)throws Throwable {
  for(String version:new String[]{"V9.1.2","V7.14.0","V3.4.1","V3.4.00","unknown",""}){
   System.setProperty("test.version",version);XposedModule x=new XposedModule();
   LegacyWallpaperHooks.hookSystemServer(x,loader(false,false));check(x.hooks.isEmpty());}
  System.setProperty("test.version","V3.4.0");XposedModule modern=new XposedModule();
  LegacyWallpaperHooks.hookSystemServer(modern,loader(true,false));check(modern.hooks.isEmpty());
  XposedModule partial=new XposedModule();LegacyWallpaperHooks.hookSystemServer(partial,loader(false,true));check(partial.hooks.size()==1);
  XposedModule m=new XposedModule();LegacyWallpaperHooks.hookSystemServer(m,loader(false,false));check(m.hooks.size()==2);
  check(m.deoptimized.contains(android.app.IWallpaperManager.Stub.class.getDeclaredMethod("onTransact")));
  Method still=WallpaperManagerService.class.getDeclaredMethod("setWallpaper",String.class,String.class,Rect.class,
   boolean.class,Bundle.class,int.class,IWallpaperManagerCallback.class,int.class);
  Method live=WallpaperManagerService.class.getDeclaredMethod("setWallpaperComponentChecked",ComponentName.class,String.class,int.class);
  WallpaperManagerService s=new WallpaperManagerService();Bundle extras=new Bundle();
  IWallpaperManagerCallback callback=new IWallpaperManagerCallback(){};
  Object[] args={"image","real.caller",new Rect(1,2,31,42),true,extras,1,callback,0};
  ConfigManager.enabled=false;check(m.call(still,s,args,()->"original").equals("original"));
  check(m.call(live,s,new Object[]{null,"real.caller",0},()->"original").equals("original"));
  ConfigManager.enabled=true;
  check(m.call(still,s,args,()->{throw new AssertionError();})==s.descriptor);
  check(s.writes==1&&s.migrations==1&&s.lastUser==10&&extras.id==152&&s.lastPkg.equals("real.caller"));
  check(s.data.imageWallpaperPending&&s.data.whichPending==1&&s.data.setComplete==callback&&s.data.allowBackup);
  check(s.data.fromForegroundApp&&s.data.cropHint.left==1&&s.data.cropHint.bottom==42&&Binder.identity==47);
  ComponentName component=new ComponentName();
  m.call(live,s,new Object[]{component,"real.caller",3},()->{throw new AssertionError();});
  check(s.binds==1&&s.component==component&&s.lastUser==3);
  for(boolean appops:new boolean[]{false,true}) {
   s.appops=appops;s.policy=!appops;int writes=s.writes,binds=s.binds;
   check(m.call(still,s,args,()->{throw new AssertionError();})==null);
   m.call(live,s,new Object[]{component,"real.caller",3},()->{throw new AssertionError();});
   check(s.writes==writes&&s.binds==binds);
  }
  s.appops=s.policy=true;args[1]="spoofed.package";int writes=s.writes;
  check(m.call(still,s,args,()->{throw new AssertionError();})==null);check(s.writes==writes);
  args[1]="com.android.settings";check(m.call(still,s,args,()->"settings-original").equals("settings-original"));
  args[1]="real.caller";s.permission=false;
  fails(SecurityException.class,()->m.call(still,s,args,()->null));
  fails(SecurityException.class,()->m.call(live,s,new Object[]{component,"real.caller",3},()->null));
  s.permission=true;android.app.ActivityManager.denyUser=true;
  fails(SecurityException.class,()->m.call(still,s,args,()->null));android.app.ActivityManager.denyUser=false;
  args[5]=0;fails(IllegalArgumentException.class,()->m.call(still,s,args,()->null));args[5]=2;
  args[2]=new Rect(-1,0,20,20);fails(IllegalArgumentException.class,()->m.call(still,s,args,()->null));
  args[2]=null;args[3]=false;s.foreground=false;
  check(m.call(still,s,args,()->null)==s.descriptor);check(s.data.cropHint.width()==0&&!s.data.allowBackup&&!s.data.fromForegroundApp);
  s.failWrite=true;writes=s.writes;
  fails(IllegalStateException.class,()->m.call(still,s,args,()->{throw new AssertionError("must not retry original");}));
  check(s.writes==writes+1);s.failWrite=false;
  s.failBind=true;fails(IllegalStateException.class,()->m.call(live,s,new Object[]{component,"real.caller",0},()->null));
  s.nullFd=true;s.data.imageWallpaperPending=false;s.data.whichPending=7;
  check(m.call(still,s,args,()->null)==null);check(!s.data.imageWallpaperPending&&s.data.whichPending==7);
  check(!m.hooks.containsKey(WallpaperManagerService.class.getDeclaredMethod("isSetWallpaperAllowed",String.class)));
  System.out.println("3.4.0 wallpaper: real writes/binds, native refusals, caller identity, switch and isolation passed");
 }}''',
}
with tempfile.TemporaryDirectory() as directory:
    work=Path(directory)
    for name,source in SOURCES.items():
        p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source)
    sources=list(work.rglob('*.java'))+[
        ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java',
        ROOT/'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LegacyWallpaperHooks.java']
    subprocess.run(['javac','-d',str(work/'classes'),*map(str,sources)],check=True)
    subprocess.run(['java','-cp',str(work/'classes'),'Check'],check=True)
