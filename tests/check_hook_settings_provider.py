"""Execute the Provider's Hook settings response with every public switch."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ACTUAL = ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed'
source = (ACTUAL / 'SettingsProvider.java').read_text()
start = source.index('        Bundle result = new Bundle();', source.index(
    'SharedPreferences prefs = context.getSharedPreferences(HookConfig.PREF_NAME'))
end = source.index('        return result;', start) + len('        return result;')
response = source[start:end]
with tempfile.TemporaryDirectory(prefix='arashi-provider-check-') as directory:
    base = Path(directory)
    prop = base / 'android/os/SystemProperties.java'
    prop.parent.mkdir(parents=True)
    prop.write_text('''package android.os;
public class SystemProperties {
 public static String get(String key) { return System.getProperty("test.os.version"); }
}''')
    # Only the transport key is needed here, not ConfigManager's Android runtime.
    config_source = (ACTUAL / 'ConfigManager.java').read_text()
    key = re.search(r'public static final String KEY_BOTH_LAUNCHER_SCOPES = ("[^"]+");', config_source)
    assert key, 'Missing dual-launcher scope transport key'
    config = base / 'com/lijinmu/arashi/xposed/ConfigManager.java'
    config.parent.mkdir(parents=True)
    config.write_text('package com.lijinmu.arashi.xposed; public final class ConfigManager {'
                      ' public static final String KEY_BOTH_LAUNCHER_SCOPES = ' + key.group(1) + '; }')
    check = base / 'ProviderCheck.java'
    check.write_text('''import java.util.*;
import com.lijinmu.arashi.xposed.*;
public class ProviderCheck {
 static class Prefs {
  Map<String,Object> values = new HashMap<>();
  Map<String,?> getAll() { return values; }
  boolean getBoolean(String key, boolean fallback) {
   return values.containsKey(key) ? (Boolean)values.get(key) : fallback;
  }
  @SuppressWarnings("unchecked")
  Set<String> getStringSet(String key, Set<String> fallback) {
   return (Set<String>)values.getOrDefault(key, fallback);
  }
 }
 static class Bundle extends HashMap<String,Object> {
  void putBoolean(String key, boolean value) { put(key,value); }
  void putStringArrayList(String key, ArrayList<String> value) { put(key,value); }
 }
 static Bundle read(Prefs prefs) {
''' + response + '''
 }
 static void check(boolean ok) { if (!ok) throw new AssertionError(); }
 public static void main(String[] args) {
  for (String version : new String[]{"V7.10.0", "V8.99.99", "V9.0.99", "V9.1.0", "V9.1.1", "V9.1.1-test"})
   check(BehaviorCompatibility.supportsScreenRecordingVersion(version));
  for (String version : new String[]{"V9.1.2", "V9.1.2-test", "V9.1.3", "V9.2.0", "V9.10.0", "V10.0.0", "unknown", "", "9.1.1", "V9.1", "V9.1.-1", "V999999999999.0.0"})
   check(!BehaviorCompatibility.supportsScreenRecordingVersion(version));
  check(!BehaviorCompatibility.supportsScreenRecordingVersion(null));
  boolean recordingSupported = BehaviorCompatibility.supportsScreenRecordingVersion(System.getProperty("test.os.version"));
  check(HookConfig.isVersionSupported(HookConfig.KEY_RECORD_INTERNAL_AUDIO) == recordingSupported);
  check(HookConfig.defaultEnabled(HookConfig.KEY_RECORD_INTERNAL_AUDIO) == recordingSupported);
  // Category defaults must respect firmware boundaries, including unreadable versions.
  for (String key : new String[]{HookConfig.KEY_EXTERNAL_INSTALL, HookConfig.KEY_SHELL_INSTALL,
    HookConfig.KEY_DISABLE_INSTALLER_AUTH, HookConfig.KEY_CLEAR_BLACKLIST,
    HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING, HookConfig.KEY_BLOCK_APP_UNINSTALL,
    HookConfig.KEY_DISABLE_PADMS_WATCHDOG, HookConfig.KEY_DISABLE_FORCED_FREEZE,
    HookConfig.KEY_CAPTIVE_PORTAL, HookConfig.KEY_ALLOW_USB}) {
   boolean expected = true;
   String version = System.getProperty("test.os.version");
   if (key.equals(HookConfig.KEY_DISABLE_INSTALLER_AUTH)
     || key.equals(HookConfig.KEY_DISABLE_PADMS_WATCHDOG)
     || key.equals(HookConfig.KEY_DISABLE_FORCED_FREEZE))
    expected = BehaviorCompatibility.supportsVersion(version, 14);
   else if (key.equals(HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING)
     || key.equals(HookConfig.KEY_BLOCK_APP_UNINSTALL))
    expected = BehaviorCompatibility.supportsVersion(version, 13);
   check(HookConfig.defaultEnabled(key) == expected);
  }
  check(!HookConfig.defaultEnabled(HookConfig.KEY_DISABLE_SN_PACKAGE_FILTER));
  check(!HookConfig.defaultEnabled(HookConfig.KEY_ALLOW_ZYB_SYSTEM_API));
  Prefs prefs = new Prefs();
  Bundle defaults = read(prefs);
  check(Boolean.FALSE.equals(defaults.get(ConfigManager.KEY_BOTH_LAUNCHER_SCOPES)));
  for (boolean both : new boolean[]{true, false}) {
   prefs.values.put(ConfigManager.KEY_BOTH_LAUNCHER_SCOPES, both);
   check(Boolean.valueOf(both).equals(read(prefs).get(ConfigManager.KEY_BOTH_LAUNCHER_SCOPES)));
  }
  prefs.values.remove(ConfigManager.KEY_BOTH_LAUNCHER_SCOPES);
  for (String key : HookConfig.keys())
   check(Boolean.valueOf(HookConfig.defaultEnabled(key)).equals(defaults.get(key)));
  for (boolean enabled : new boolean[]{true,false}) {
   for (String key : HookConfig.keys()) prefs.values.put(key,enabled);
   Bundle bundle = read(prefs);
   for (String key : HookConfig.keys())
    check(Boolean.valueOf(enabled && HookConfig.isVersionSupported(key)).equals(bundle.get(key)));
  }
  prefs.values.clear();
  prefs.values.put(HookConfig.KEY_AOSP_WIFI,true);
  check(Boolean.TRUE.equals(read(prefs).get(HookConfig.KEY_AOSP_STATUS_ICONS)));
  prefs.values.put(HookConfig.KEY_AOSP_STATUS_ICONS,false);
  check(Boolean.FALSE.equals(read(prefs).get(HookConfig.KEY_AOSP_STATUS_ICONS)));
  prefs.values.put(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST,Set.of("example.app"));
  check(read(prefs).get(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST).equals(List.of("example.app")));
  System.out.println("Provider switches, explicit overrides, defaults, legacy icons and whitelist passed");
 }
}''')
    compiler = [shutil.which('javac')] if shutil.which('javac') else ['java', 'com.sun.tools.javac.Main']
    subprocess.run(compiler + ['-d', directory, str(prop), str(config), str(check),
        str(ACTUAL / 'HookConfig.java'), str(ACTUAL / 'BehaviorCompatibility.java')], check=True)
    for version in ('V7.10.0', 'V7.13.0', 'V7.14.0', 'V9.1.1', 'V9.1.2', 'V9.1.3', 'V9.2.0', 'V10.0.0', 'unknown'):
        subprocess.run(['java', '-Dtest.os.version=' + version, '-cp', directory,
                        'ProviderCheck'], check=True)
