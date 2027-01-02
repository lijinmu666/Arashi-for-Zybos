"""Execute real fallback registration and framework interception with Android 12/14 API fixtures."""
from pathlib import Path
import ast
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
tree = ast.parse((ROOT / 'tests/check_behavior_hooks.py').read_text())
base = ast.literal_eval(next(n.value for n in tree.body if isinstance(n, ast.Assign)
                            and any(isinstance(t, ast.Name) and t.id == 'SOURCES' for t in n.targets)))
module = base['io/github/libxposed/api/XposedModule.java'].replace(
    'public class XposedModule {', 'public class XposedModule { public static final int PRIORITY_HIGHEST=10000; public enum ExceptionMode { PASSTHROUGH }').replace(
    'public void intercept(Interceptor i)', 'public Builder setPriority(int p){return this;} public Builder setExceptionMode(ExceptionMode m){return this;} public void intercept(Interceptor i)')
SOURCES = {
 'io/github/libxposed/api/XposedModule.java': module,
 'android/util/Log.java': 'package android.util; public class Log {public static void i(String a,String b){} public static void w(String a,String b){} public static void w(String a,String b,Throwable c){}}',
 'android/content/ComponentName.java': 'package android.content; public record ComponentName(String pkg,String cls) {public String getPackageName(){return pkg;}}',
 'android/content/Intent.java': 'package android.content; public class Intent {public Intent(String a){} public Intent setPackage(String p){return this;}}',
 'android/content/Context.java': '''package android.content; import android.content.pm.*; import java.util.*;
 public class Context {public static final int MODE_PRIVATE=0; public PackageManager pm=new PackageManager();
 public Map<String,Boolean> values=new HashMap<>(); public SharedPreferences getSharedPreferences(String p,int m){return new SharedPreferences(values);}
 public String getPackageName(){return "com.lijinmu.arashi";} public PackageManager getPackageManager(){return pm;}
 public Context createContextAsUser(android.os.UserHandle h,int i){return this;} }''',
 'android/content/SharedPreferences.java': 'package android.content; import java.util.*; public record SharedPreferences(Map<String,Boolean> values){public Map<String,Boolean> getAll(){return values;}}',
 'android/content/pm/ApplicationInfo.java': 'package android.content.pm; public class ApplicationInfo {public boolean enabled=true;}',
 'android/content/pm/ActivityInfo.java': 'package android.content.pm; public class ActivityInfo {public boolean enabled=true,exported=true; public ApplicationInfo applicationInfo=new ApplicationInfo(); public String packageName,name;}',
 'android/content/pm/ServiceInfo.java': 'package android.content.pm; public class ServiceInfo extends ActivityInfo {public String permission="android.permission.BIND_WALLPAPER"; public boolean metadata=true;}',
 'android/content/pm/ResolveInfo.java': 'package android.content.pm; public class ResolveInfo {public ActivityInfo activityInfo; public ServiceInfo serviceInfo;}',
 'android/content/pm/PackageManager.java': '''package android.content.pm; import android.content.*; import java.util.*;
 public class PackageManager {public static final int MATCH_DEFAULT_ONLY=1,GET_META_DATA=2,COMPONENT_ENABLED_STATE_ENABLED=1,COMPONENT_ENABLED_STATE_DISABLED=2,DONT_KILL_APP=1;
 public int alias; public boolean unknown; public List<ResolveInfo> activities=new ArrayList<>(),services=new ArrayList<>();
 public List<ResolveInfo> queryIntentActivities(Intent i,int f){if(unknown)throw new SecurityException();return activities;}
 public List<ResolveInfo> queryIntentServices(Intent i,int f){return services;}
 public int getComponentEnabledSetting(ComponentName c){return alias;} public void setComponentEnabledSetting(ComponentName c,int d,int f){alias=d;}
 public String[] getPackagesForUid(int u){return u%100000==10001?new String[]{"com.lijinmu.arashi"}:new String[]{"other"};} }''',
 'android/app/WallpaperInfo.java': 'package android.app; import android.content.*; import android.content.pm.*; public class WallpaperInfo {public WallpaperInfo(Context c,ResolveInfo i){if(!i.serviceInfo.metadata)throw new IllegalArgumentException();}}',
 'android/app/WallpaperManager.java': 'package android.app; import android.content.*; public class WallpaperManager {public static final String ACTION_CHANGE_LIVE_WALLPAPER="change"; public static final int FLAG_SYSTEM=1,FLAG_LOCK=2; public static int lastWhich; public static boolean independent=true; public static WallpaperManager getInstance(Context c){return new WallpaperManager();} private boolean setWallpaperComponent(ComponentName c){lastWhich=3;return true;} MODERN_API}',
 'android/app/IWallpaperManager.java': 'package android.app; public interface IWallpaperManager {public class Stub {public void onTransact(){}}}',
 'android/service/wallpaper/WallpaperService.java': 'package android.service.wallpaper; public class WallpaperService {public static final String SERVICE_INTERFACE="wallpaper";}',
 'android/os/Binder.java': 'package android.os; public class Binder {public static int uid=10001; public static int getCallingUid(){return uid;} public static long clearCallingIdentity(){int old=uid;uid=1000;return old;} public static void restoreCallingIdentity(long old){uid=(int)old;}}',
 'android/os/UserHandle.java': 'package android.os; public class UserHandle {public static UserHandle getUserHandleForUid(int u){return new UserHandle();}}',
 'com/lijinmu/arashi/security/SystemBrandCheck.java': 'package com.lijinmu.arashi.security; public class SystemBrandCheck {public static boolean supported=true; public static boolean isSupported(){return supported;}}',
 'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed; import java.util.*; public class HookConfig {
 public static final String PREF_NAME="hook",KEY_TAKEOVER_LIVE_WALLPAPER_PICKER="fallback";
 public static boolean isEnabled(Map<String,Boolean> v,String k){return Boolean.TRUE.equals(v.get(k));}}''',
 'com/lijinmu/arashi/xposed/ConfigManager.java': 'package com.lijinmu.arashi.xposed; public class ConfigManager {public static boolean enabled; public static boolean isEnabled(String k){return enabled;}}',
 'Check.java': '''import android.content.*; import android.content.pm.*; import android.os.*; import android.app.WallpaperManager;
 import com.lijinmu.arashi.wallpaper.*; import com.lijinmu.arashi.xposed.*; import com.lijinmu.arashi.xposed.hooks.*;
 import com.android.server.wallpaper.WallpaperManagerService; import io.github.libxposed.api.XposedModule; import java.lang.reflect.*;
 public class Check {
 static final String PKG=LiveWallpaperPickerPolicy.ARASHI_PACKAGE;
 static void check(boolean yes){if(!yes)throw new AssertionError();}
 static ResolveInfo picker(String p){ResolveInfo r=new ResolveInfo();r.activityInfo=new ActivityInfo();r.activityInfo.packageName=p;r.activityInfo.name="Picker";return r;}
 static ResolveInfo wallpaper(){ResolveInfo r=new ResolveInfo();r.serviceInfo=new ServiceInfo();r.serviceInfo.packageName="wall";r.serviceInfo.name="Service";return r;}
 interface Action {void run()throws Throwable;}
 static void fails(Class<?> t,Action a)throws Throwable{try{a.run();throw new AssertionError("expected failure");}catch(Throwable e){if(!t.isInstance(e))throw e;}check(Binder.uid==10001);}
 static Object call(XposedModule x,Method m,WallpaperManagerService s,ComponentName c,String p,int which,int user)throws Throwable{
 Object[] args=m.getParameterCount()==4?new Object[]{c,p,which,user}:new Object[]{c,p,user};
 return x.call(m,s,args,()->"original");}
 public static void main(String[] args)throws Throwable{
 Context c=new Context();PackageManager pm=c.pm;ComponentName target=new ComponentName("wall","Service");ResolveInfo r=wallpaper(),nativePicker=picker("native");
 pm.activities.add(picker(PKG));pm.services.add(r);
 check(LiveWallpaperPickerPolicy.syncRegistration(c)==LiveWallpaperPickerPolicy.NativePicker.MISSING&&pm.alias==2);
 c.values.put(HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER,true);
 check(LiveWallpaperPickerPolicy.syncRegistration(c)==LiveWallpaperPickerPolicy.NativePicker.MISSING&&pm.alias==1);
 com.lijinmu.arashi.security.SystemBrandCheck.supported=false;LiveWallpaperPickerPolicy.syncRegistration(c);check(pm.alias==2);com.lijinmu.arashi.security.SystemBrandCheck.supported=true;
 pm.activities.add(nativePicker);check(LiveWallpaperPickerPolicy.syncRegistration(c)==LiveWallpaperPickerPolicy.NativePicker.AVAILABLE&&pm.alias==2);
 nativePicker.activityInfo.enabled=false;check(LiveWallpaperPickerPolicy.syncRegistration(c)==LiveWallpaperPickerPolicy.NativePicker.MISSING&&pm.alias==1);
 pm.unknown=true;check(LiveWallpaperPickerPolicy.syncRegistration(c)==LiveWallpaperPickerPolicy.NativePicker.UNKNOWN&&pm.alias==2);pm.unknown=false;
 check(LiveWallpaperPickerPolicy.wallpaperInfo(c,target)!=null);
 XposedModule x=new XposedModule();LiveWallpaperPickerHooks.hookSystemServer(x,Check.class.getClassLoader());
 check(x.hooks.size()==1);Method m=(Method)x.hooks.keySet().iterator().next();WallpaperManagerService s=new WallpaperManagerService(c);
 check(call(x,m,s,target,PKG,3,0).equals("original"));ConfigManager.enabled=true;
 check(call(x,m,s,target,"other",3,0).equals("original"));
 Binder.uid=10002;check(call(x,m,s,target,PKG,3,0).equals("original"));Binder.uid=10001;
 check(call(x,m,s,target,PKG,3,1).equals("original"));
 if(m.getParameterCount()==4)check(call(x,m,s,target,PKG,0,0).equals("original"));
 check(call(x,m,s,target,PKG,3,0)==null&&s.binds==1&&Binder.uid==10001);
 nativePicker.activityInfo.enabled=true;fails(SecurityException.class,()->call(x,m,s,target,PKG,3,0));nativePicker.activityInfo.enabled=false;
 pm.unknown=true;fails(SecurityException.class,()->call(x,m,s,target,PKG,3,0));pm.unknown=false;
 r.serviceInfo.metadata=false;fails(SecurityException.class,()->call(x,m,s,target,PKG,3,0));r.serviceInfo.metadata=true;
 r.serviceInfo.permission="wrong";fails(SecurityException.class,()->call(x,m,s,target,PKG,3,0));r.serviceInfo.permission="android.permission.BIND_WALLPAPER";
 s.allowed=false;fails(SecurityException.class,()->call(x,m,s,target,PKG,3,0));s.allowed=true;
 s.fail=true;fails(IllegalStateException.class,()->call(x,m,s,target,PKG,3,0));check(s.binds==1);
 s.fail=false;
 boolean modern=m.getParameterCount()==4;
 if(modern){
  check(call(x,m,s,target,PKG,1,0)==null&&s.lastWhich==1);
  check(call(x,m,s,target,PKG,2,0)==null&&s.lastWhich==2);
  s.independent=false;fails(IllegalArgumentException.class,()->call(x,m,s,target,PKG,2,0));
  check(call(x,m,s,target,PKG,3,0)==null&&s.lastWhich==3);
 }
 XposedModule self=new XposedModule();LiveWallpaperPickerHooks.hookSelf(self,Check.class.getClassLoader());check(self.hooks.size()==2);
 Method bridge=LiveWallpaperPickerBridge.class.getDeclaredMethod("apply",Context.class,ComponentName.class,int.class);
 Method capability=LiveWallpaperPickerBridge.class.getDeclaredMethod("supportsIndependentLock",Context.class);
 check(Boolean.valueOf(modern).equals(self.call(capability,null,new Object[]{c},()->false)));
 check(Boolean.TRUE.equals(self.call(bridge,null,new Object[]{c,target,1},()->false)));
 check(WallpaperManager.lastWhich==(modern?1:3));
 if(modern){
  check(Boolean.TRUE.equals(self.call(bridge,null,new Object[]{c,target,2},()->false))&&WallpaperManager.lastWhich==2);
  WallpaperManager.independent=false;
 }
 fails(IllegalArgumentException.class,()->self.call(bridge,null,new Object[]{c,target,2},()->false));
 check(Boolean.TRUE.equals(self.call(bridge,null,new Object[]{c,target,3},()->false))&&WallpaperManager.lastWhich==3);
 System.out.println("Live wallpaper picker ("+m.getParameterCount()+" args): registration, validation, caller identity, native policy and bridge passed");
 }}''',
}
for flags in (False, True):
    with tempfile.TemporaryDirectory() as directory:
        work=Path(directory)
        service='''package com.android.server.wallpaper; import android.content.*; import android.os.*;
        public class WallpaperManagerService {private final Context mContext; public int binds,lastWhich; public boolean allowed=true,fail,independent=true;
        public boolean isLockscreenLiveWallpaperEnabled(){return independent;}
        public WallpaperManagerService(Context c){mContext=c;}
        public boolean isWallpaperSupported(String p){if(Binder.uid!=10001)throw new AssertionError();return true;}
        public boolean isSetWallpaperAllowed(String p){if(Binder.uid!=10001)throw new AssertionError();return allowed;}
        public void setWallpaperComponentChecked(ComponentName c,String p,FLAGS int u){}
        private void setWallpaperComponent(ComponentName c,SETTER int u){if(Binder.uid!=1000)throw new AssertionError();if(fail)throw new IllegalStateException();binds++;lastWhich=WHICH;}
        }'''.replace('FLAGS ', 'int which,' if flags else '').replace('SETTER ', 'String p,int which,' if flags else '').replace('WHICH', 'which' if flags else '3')
        for name,source in {**SOURCES,'com/android/server/wallpaper/WallpaperManagerService.java':service}.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source.replace('MODERN_API', 'private boolean isLockscreenLiveWallpaperEnabled(){return independent;} private boolean setWallpaperComponentWithFlags(ComponentName c,int w){lastWhich=w;return true;}' if flags else ''))
        root=ROOT/'app/src/main/java/com/lijinmu/arashi'
        sources=list(work.rglob('*.java'))+[root/'xposed/Reflect.java',root/'wallpaper/LiveWallpaperPickerPolicy.java',root/'xposed/hooks/LiveWallpaperPickerHooks.java',root/'xposed/LiveWallpaperPickerBridge.java']
        compiler=['javac'] if shutil.which('javac') else ['java','com.sun.tools.javac.Main']
        subprocess.run([*compiler,'-d',str(work/'classes'),*map(str,sources)],check=True)
        subprocess.run(['java','-cp',str(work/'classes'),'Check'],check=True)
