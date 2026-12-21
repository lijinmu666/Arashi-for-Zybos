"""Run developer access hooks against old and ZPD1321 Settings interfaces."""
from pathlib import Path
import ast
import subprocess
import shutil
import tempfile

ROOT = Path(__file__).resolve().parents[1]
tree = ast.parse((ROOT / 'tests/check_behavior_hooks.py').read_text())
node = next(n.value for n in tree.body if isinstance(n, ast.Assign)
            and any(isinstance(t, ast.Name) and t.id == 'SOURCES' for t in n.targets))
base = ast.literal_eval(node)
stubs = {name: base[name] for name in (
    'android/content/ContentResolver.java', 'io/github/libxposed/api/XposedModule.java')}
stubs.update({
    'android/util/Log.java': '''package android.util; public class Log {
      public static int i(String t,String m){return 0;}
      public static int w(String t,String m){return 0;}}''',
    'com/lijinmu/arashi/xposed/ConfigManager.java': '''package com.lijinmu.arashi.xposed;
      public class ConfigManager {public static boolean enabled;
      public static boolean isEnabled(String k){return enabled;}}''',
    'com/lijinmu/arashi/xposed/HookConfig.java': '''package com.lijinmu.arashi.xposed;
      public class HookConfig {public static final String KEY_DEV_OPTIONS="dev";}''',
    'android/provider/Settings.java': '''package android.provider; public class Settings {
      public static class Global {
        public static int getInt(android.content.ContentResolver r,String key,int fallback){return fallback;}
        public static int getInt(android.content.ContentResolver r,String key){throw new IllegalArgumentException(key);}
      }}''',
    'com/android/settings/ZybSecurityPolicy.java': '''package com.android.settings;
      public class ZybSecurityPolicy {
      public static boolean isRestrictionEnabled(){return true;}
      public static boolean shouldBlockExternalSettingsFragment(String fragment,String caller){return true;}
      public static boolean shouldDisableWifiProxy(){return true;}
      public static boolean shouldDisableCaCertificateInstall(){return true;}}''',
    'com/android/settings/development/qstile/DevelopmentTilePreferenceController.java': '''
package com.android.settings.development.qstile;
public class DevelopmentTilePreferenceController {
 public void displayPreference(){}
 public static boolean check(io.github.libxposed.api.XposedModule m)throws Throwable {
  var guard=com.android.settings.ZybSecurityPolicy.class.getMethod("isRestrictionEnabled");
  return (Boolean)m.call(guard,null,new Object[]{},()->true);
 }}''',
    'com/android/settings/development/qstile/DevelopmentTiles.java': '''
package com.android.settings.development.qstile;
public class DevelopmentTiles {public static class WirelessDebugging {
 public void onStartListening(){} public void onClick(){} public void onStopListening(){}
 public static boolean check(io.github.libxposed.api.XposedModule m)throws Throwable {
  var guard=com.android.settings.ZybSecurityPolicy.class.getMethod("isRestrictionEnabled");
  return (Boolean)m.call(guard,null,new Object[]{},()->true);
 }}}''',
    'Check.java': '''import java.lang.reflect.*;
import io.github.libxposed.api.XposedModule;
import com.lijinmu.arashi.xposed.*;
import com.lijinmu.arashi.xposed.hooks.DevOptionsAccessHooks;
public class Check {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Throwable {
  var loader=Check.class.getClassLoader();var mod=new XposedModule();
  DevOptionsAccessHooks.hookSettings(mod,loader);
  var policy=Class.forName("com.android.settings.ZybSecurityPolicy");
  var guard=policy.getMethod("shouldBlockExternalSettingsFragment",String.class,String.class);
  var global=android.provider.Settings.Global.class;
  for(boolean enabled:new boolean[]{false,true,false}) {
   ConfigManager.enabled=enabled;
   var restriction=policy.getMethod("isRestrictionEnabled");
   check((Boolean)mod.call(restriction,null,new Object[]{},()->true));
   check(!(Boolean)mod.call(restriction,null,new Object[]{},()->false));
   check(com.android.settings.development.qstile.DevelopmentTilePreferenceController.check(mod)==!enabled);
   check(com.android.settings.development.qstile.DevelopmentTiles.WirelessDebugging.check(mod)==!enabled);
   for(String page:new String[]{"com.android.settings.development.DevelopmentSettingsDashboardFragment",
     "com.android.settings.development.qstile.DevelopmentTileConfigFragment",
     "com.android.settings.development.WirelessDebuggingFragment",
     "com.android.settings.development.graphicsdriver.GraphicsDriverDashboard",
     "com.android.settings.webview.WebViewAppPicker",
     "com.android.settings.accessibility.AccessibilitySettings",
     "com.android.settings.accessibility.AccessibilityDetailsSettings",
     "com.android.settings.vpn2.VpnSettings",
     "com.android.settings.security.InstallCertificateFromStorage",
     "com.android.settings.ProxySelector"})
    for(String caller:new String[]{"com.lijinmu.arashi","com.android.shell",null})
     check((Boolean)mod.call(guard,null,new Object[]{page,caller},()->true)==!enabled);
   for(String page:new String[]{"com.android.settings.accessibilityOther.FakeFragment",
     "com.android.settings.network.NetworkDashboardFragment",
     "com.android.settings.developmentOther.FakeFragment",
     "com.android.settings.webview.UnrelatedFragment",
     "com.android.settings.security.InstallCertificateFromStorage","com.android.settings.ProxySelector",null})
    check((Boolean)mod.call(guard,null,new Object[]{page,"com.lijinmu.arashi"},()->true));
   for(String key:new String[]{"special_enable_adb_debug","zpad_prop_special_settings","adb_enabled","adb_wifi_enabled",null}) {
    boolean override=enabled&&(key!=null)&&(key.equals("special_enable_adb_debug")||key.equals("zpad_prop_special_settings"));
    var defaulted=global.getMethod("getInt",android.content.ContentResolver.class,String.class,int.class);
    check((Integer)mod.call(defaulted,null,new Object[]{null,key,0},()->0)==(override?1:0));
    var throwing=global.getMethod("getInt",android.content.ContentResolver.class,String.class);
    if(override) check((Integer)mod.call(throwing,null,new Object[]{null,key},()->{throw new AssertionError();})==1);
    else {try {mod.call(throwing,null,new Object[]{null,key},()->{throw new IllegalArgumentException();});
     throw new AssertionError();}catch(IllegalArgumentException expected){}}
   }
  }
  check(mod.deoptimized.contains(com.android.settings.development.qstile.DevelopmentTilePreferenceController.class.getMethod("displayPreference")));
  for(String name:new String[]{"onStartListening","onClick","onStopListening"})
   check(mod.deoptimized.contains(com.android.settings.development.qstile.DevelopmentTiles.WirelessDebugging.class.getMethod(name)));
  check(mod.deoptimized.size()==4);
  check(!mod.hooks.containsKey(policy.getMethod("shouldDisableWifiProxy")));
  check(!mod.hooks.containsKey(policy.getMethod("shouldDisableCaCertificateInstall")));
  var legacy=new XposedModule();
  DevOptionsAccessHooks.hookSettings(legacy,new ClassLoader(loader){
   protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException {
    if(name.equals("com.android.settings.ZybSecurityPolicy"))throw new ClassNotFoundException(name);
    return super.loadClass(name,resolve);
   }});
  check(legacy.hooks.size()==2);
  System.out.println("Developer options access checks passed");
 }
}''',
})
with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    for name, source in stubs.items():
        path = root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source)
    actual = ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed'
    files = list(root.rglob('*.java')) + [actual / 'Reflect.java', actual / 'hooks/DevOptionsAccessHooks.java']
    compiler = [shutil.which('javac')] if shutil.which('javac') else ['java', 'com.sun.tools.javac.Main']
    subprocess.run([*compiler, '-d', str(root / 'classes'), *map(str, files)], check=True)
    subprocess.run(['java', '-cp', str(root / 'classes'), 'Check'], check=True)
