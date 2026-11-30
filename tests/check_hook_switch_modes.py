"""Exercise actual preference publishing and OTA default resolution on the JVM."""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ACTUAL = ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed'
SOURCES = {
    'android/os/SystemProperties.java': '''package android.os;
public class SystemProperties {
 public static String get(String key) { return System.getProperty("test.os.version"); }
}''',
    'android/os/Build.java': '''package android.os;
public class Build { public static class VERSION { public static int SDK_INT = 34; }}''',
    'android/util/Log.java': '''package android.util;
public class Log { public static int w(String t, String m, Throwable e) { return 0; }}''',
    'android/content/SharedPreferences.java': '''package android.content;
import java.util.*;
public interface SharedPreferences {
 Map<String,?> getAll(); Set<String> getStringSet(String k, Set<String> d); Editor edit();
 interface Editor { Editor remove(String k); Editor putBoolean(String k, boolean v);
 Editor putStringSet(String k, Set<String> v); void apply(); }
}''',
    'android/content/Context.java': '''package android.content;
public abstract class Context { public static final int MODE_PRIVATE = 0;
 public abstract SharedPreferences getSharedPreferences(String n, int m); }''',
    'io/github/libxposed/service/XposedService.java': '''package io.github.libxposed.service;
import android.content.SharedPreferences; import java.util.*;
public abstract class XposedService {
 public abstract SharedPreferences getRemotePreferences(String n);
 public Set<String> getScope() { return Set.of("system"); }
}''',
    'ModeCheck.java': '''import java.util.*;
import android.content.*;
import com.lijinmu.arashi.xposed.*;
import io.github.libxposed.service.XposedService;
public class ModeCheck {
 static class Prefs implements SharedPreferences {
  final Map<String,Object> data = new HashMap<>();
  public Map<String,?> getAll() { return new HashMap<>(data); }
  @SuppressWarnings("unchecked") public Set<String> getStringSet(String k, Set<String> d) {
   return (Set<String>)data.getOrDefault(k,d);
  }
  public Editor edit() { return new Editor() {
   public Editor remove(String k) { data.remove(k); return this; }
   public Editor putBoolean(String k, boolean v) { data.put(k,v); return this; }
   public Editor putStringSet(String k, Set<String> v) { data.put(k,v); return this; }
   public void apply() {}
  }; }
 }
 static void check(boolean ok) { if (!ok) throw new AssertionError(); }
 public static void main(String[] args) {
  Prefs local = new Prefs(), remote = new Prefs();
  Context context = new Context() {
   public SharedPreferences getSharedPreferences(String n, int m) { return local; }
  };
  XposedService service = new XposedService() {
   public SharedPreferences getRemotePreferences(String n) { return remote; }
  };
  if (args.length > 0) {
   // These same persisted intents are read in a fresh process after OTA, before app sync.
   Properties persisted = new Properties();
   try (var in = java.nio.file.Files.newInputStream(java.nio.file.Path.of(args[0]))) {
    persisted.load(in);
   } catch (Exception e) { throw new RuntimeException(e); }
   persisted.forEach((k,v) -> remote.data.put((String)k, Boolean.valueOf((String)v)));
   check(HookConfig.switchMode(remote.data, HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING)
     == HookConfig.SwitchMode.DEFAULT);
   check(HookConfig.isEnabled(remote.data, HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING));
   check(!HookConfig.isEnabled(remote.data, HookConfig.KEY_BLOCK_APP_UNINSTALL));
   check(HookConfig.isEnabled(remote.data, HookConfig.KEY_DISABLE_INSTALLER_AUTH)
     == BehaviorCompatibility.supportsVersion(System.getProperty("test.os.version"), 14));
   return;
  }
  // Simulate remote values left by the previous materialized-default publisher.
  for (String key : HookConfig.keys()) remote.data.put(key, false);
  local.data.put(HookConfig.KEY_BLOCK_APP_UNINSTALL, false);
  local.data.put(HookConfig.KEY_DISABLE_INSTALLER_AUTH, true);
  Map<String,?> before = local.getAll();
  HookSettingsSync.publish(context, service);
  check(local.getAll().equals(before));
  for (String key : HookConfig.keys()) {
   check(HookConfig.switchMode(local.data,key) == HookConfig.switchMode(remote.data,key));
   check(HookConfig.isEnabled(local.data,key) == HookConfig.isEnabled(remote.data,key));
  }
  check(!remote.data.containsKey(HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING));
  check(!HookConfig.isEnabled(remote.data, HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING));
  check(Boolean.TRUE.equals(remote.data.get(HookConfig.KEY_DISABLE_INSTALLER_AUTH)));
  check(!HookConfig.isEnabled(remote.data, HookConfig.KEY_DISABLE_INSTALLER_AUTH));
  Properties persisted = new Properties();
  remote.data.forEach((k,v) -> { if (v instanceof Boolean) persisted.setProperty(k,v.toString()); });
  try (var out = java.nio.file.Files.newOutputStream(java.nio.file.Path.of("ota.properties"))) {
   persisted.store(out, "remote preferences before OTA");
  } catch (Exception e) { throw new RuntimeException(e); }
  // Repeated UI visits and publishing must not materialize defaults.
  HookSettingsSync.publish(context, service);
  check(local.getAll().equals(before));
  check(!remote.data.containsKey(HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING));
  // Unified icon mask inherits a legacy desktop choice only when it has no choice yet.
  String mask = HookConfig.KEY_IOS_SYSTEM_ICON_MASK, legacy = HookConfig.KEY_IOS_ICONS;
  check(HookConfig.switchMode(local.data, mask) == HookConfig.SwitchMode.DEFAULT);
  local.data.put(legacy, true);
  remote.data.put(legacy, true);
  HookSettingsSync.publish(context, service);
  check(HookConfig.isEnabled(remote.data, mask));
  check(!remote.data.containsKey(legacy));
  local.data.put(mask, false);
  HookSettingsSync.publish(context, service);
  check(!HookConfig.isEnabled(remote.data, mask));
  local.data.put(legacy, false);
  local.data.put(mask, true);
  HookSettingsSync.publish(context, service);
  check(HookConfig.isEnabled(remote.data, mask));
  local.data.remove(mask);
  local.data.remove(legacy);
  HookSettingsSync.publish(context, service);
  check(HookConfig.switchMode(remote.data, mask) == HookConfig.SwitchMode.DEFAULT);
  // User toggling overrides the preset and survives subsequent synchronization.
  local.data.put(HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING, false);
  HookSettingsSync.publish(context, service);
  check(HookConfig.switchMode(remote.data, HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING)
    == HookConfig.SwitchMode.DISABLED);
  local.data.put(HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING, true);
  HookSettingsSync.publish(context, service);
  check(HookConfig.switchMode(remote.data, HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING)
    == HookConfig.SwitchMode.ENABLED);
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='arashi-modes-') as directory:
    base = Path(directory)
    files = []
    for name, source in SOURCES.items():
        path = base / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source)
        files.append(str(path))
    compiler = [shutil.which('javac')] if shutil.which('javac') else ['java', 'com.sun.tools.javac.Main']
    subprocess.run(compiler + ['-d', directory, *files,
                    *[str(ACTUAL / name) for name in
                      ('HookConfig.java', 'BehaviorCompatibility.java', 'HookSettingsSync.java')]], check=True)
    subprocess.run(['java', '-Dtest.os.version=V7.10.0', '-cp', directory, 'ModeCheck'],
                   cwd=directory, check=True)
    for version in ('V7.13.0', 'V7.14.0', 'V9.1.2'):
        subprocess.run(['java', '-Dtest.os.version=' + version, '-cp', directory,
                        'ModeCheck', str(base / 'ota.properties')], check=True)
print('Three-state publishing, explicit overrides and OTA without opening Arashi passed')
