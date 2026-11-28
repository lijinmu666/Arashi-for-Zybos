"""Read declared DEX members without JADX aliases; no third-party dependencies.

Usage: python tools/audit_system_server.py VERSION=/path/services.jar [...]
Prints hashes and the framework members used by system_server hooks.
An absent vendor feature is evidence of absence in that sample, not a runtime pass.
"""
import hashlib
import json
from pathlib import Path
import struct
import sys
import zipfile


def index(path):
    """Index declared members, not references to members in other DEX files."""
    result = {}
    with zipfile.ZipFile(path) as archive:
        for name in archive.namelist():
            if not name.endswith('.dex'):
                continue
            data = archive.read(name)
            if not data.startswith(b'dex\n'):
                raise ValueError(f'Unsupported DEX header in {path}:{name}')

            def u32(offset):
                return struct.unpack_from('<I', data, offset)[0]

            def uleb128(offset):
                value = shift = 0
                while True:
                    byte = data[offset]
                    offset += 1
                    value |= (byte & 127) << shift
                    if byte < 128:
                        return value, offset
                    shift += 7

            def table(offset):
                return [u32(u32(offset + 4) + i * 4) for i in range(u32(offset))]

            strings = []
            for offset in table(56):
                _, offset = uleb128(offset)
                strings.append(data[offset:data.index(0, offset)].decode('utf8', 'replace'))
            types = [strings[i] for i in table(64)]
            prototypes = []
            for i in range(u32(72)):
                offset = u32(76) + 12 * i
                parameters = u32(offset + 8)
                args = [] if not parameters else [
                    types[struct.unpack_from('<H', data, parameters + 4 + 2 * j)[0]]
                    for j in range(u32(parameters))
                ]
                prototypes.append('(' + ''.join(args) + ')' + types[u32(offset + 4)])
            methods = []
            for i in range(u32(88)):
                owner, proto, member = struct.unpack_from('<HHI', data, u32(92) + 8 * i)
                methods.append((types[owner], strings[member], prototypes[proto]))
            fields = []
            for i in range(u32(80)):
                owner, field_type, member = struct.unpack_from('<HHI', data, u32(84) + 8 * i)
                fields.append((types[owner], strings[member], types[field_type]))
            for i in range(u32(96)):
                offset = u32(100) + i * 32
                owner = types[u32(offset)]
                cursor = u32(offset + 24)
                item = result.setdefault(owner, {'fields': {}, 'methods': {}})
                if not cursor:
                    continue
                counts = []
                for _ in range(4):
                    count, cursor = uleb128(cursor)
                    counts.append(count)
                # Each encoded field/method list resets its delta index to zero.
                for count in counts[:2]:
                    member_index = 0
                    for _ in range(count):
                        delta, cursor = uleb128(cursor)
                        member_index += delta
                        _, cursor = uleb128(cursor)
                        _, member, field_type = fields[member_index]
                        item['fields'][member] = field_type
                for count in counts[2:]:
                    member_index = 0
                    for _ in range(count):
                        delta, cursor = uleb128(cursor)
                        member_index += delta
                        flags, cursor = uleb128(cursor)
                        code, cursor = uleb128(cursor)
                        _, member, proto = methods[member_index]
                        item['methods'][member + proto] = {
                            'flags': flags, 'code_units': u32(code + 12) if code else 0,
                        }
    return result

TARGETS = {
 'com.android.server.ZybosSysApiService': ['isDisallowUSB', 'isDisallowInstallPackage',
   'isSilentInstallDisallow', 'handleInstallEvent', 'silentUninstallApk',
   'isDisallowPackage', 'isDisallowClass', 'setClassListDisallow', 'setPackageListDisallow',
   'startPadMsWatchdog', 'ensurePadMsAlive', 'systemReady',
   'allowClassList', 'disallowClassList', 'disallowPackageList'],
 'com.android.server.ZybosSysApiService$3': ['run'],
 'com.android.server.adb.AdbService': ['shouldDisableWifiAdb', 'systemReady', 'setAdbEnabled', 'isAdbWifiSupported'],
 'com.android.server.am.ActivityManagerService': ['deleteIllegalApps', 'mZybMustDeletedApps', 'clearApplicationUserData'],
 'com.android.server.am.ActivityManagerService$LocalService': ['zybForceStopPackage'],
 'com.android.server.pm.ProtectedPackages': ['isZybEnforcedDisabled', 'setZybEnforcedDisabledPackages', 'mZybEnforcedDisabledPackages'],
 'com.android.server.pm.PackageManagerService': ['mZybBlacklistApp', 'mProtectedPackages',
   'registerZybEnforcedDisabledObserver', 'refreshZybEnforcedDisabledPackages',
   'setEnabledSetting', 'setEnabledSettings', 'setEnabledSettingInternalLocked',
   'updateSettingsInternalLI', 'markPackageUninstalledForUserLPw', 'setApplicationEnabledSetting',
   'deletePackageVersioned', 'deletePackageVersionedInternal', 'deleteExistingPackageAsUser', 'deletePackageAsUser',
   'setApplicationHiddenSettingAsUser', 'setPackagesSuspendedAsUser', 'clearApplicationUserData'],
 'com.android.server.pm.PackageManagerService$IPackageManagerImpl': ['setApplicationEnabledSetting',
   'setComponentEnabledSetting', 'setComponentEnabledSettings',
   'setApplicationHiddenSettingAsUser', 'setPackagesSuspendedAsUser', 'clearApplicationUserData'],
 'com.android.server.pm.InstallPackageHelper': ['mZybBlacklistApp', 'updateSettingsInternalLI'],
 'com.android.server.pm.DeletePackageHelper': ['markPackageUninstalledForUserLPw', 'deletePackageVersionedInternal'],
 'com.android.server.pm.PackageInstallerService': ['enforceZybInstallerAllowed', 'createSessionInternal', 'uninstall'],
 'com.android.server.pm.PackageInstallerService$PackageDeleteObserverAdapter': ['<init>', 'mPackageName'],
 'com.android.server.pm.PackageInstallerSession': ['getInstallerUid', 'getInstallerPackageName', 'isZybInstallerPrivileged', 'handleInstall'],
 'com.android.server.pm.PackageManagerShellCommand': ['onCommand', 'runInstall', 'runStreamingInstall',
   'runIncrementalInstall', 'runInstallCreate', 'runInstallCommit',
   'doCreateSession', 'doWriteSplit', 'doCommitSession', 'doAbandonSession'],
 'com.android.server.wallpaper.ZybWallpaperInjector': ['allowedSetWallpaper'],
 'com.android.server.wallpaper.WallpaperManagerService': ['isSetWallpaperAllowed', 'setWallpaper', 'clearWallpaper', 'setWallpaperComponent', 'setWallpaperComponentChecked'],
 'com.android.server.wm.ActivityTaskManagerService': ['isDisabledDetailApp', 'startActivityAsUser'],
 'com.android.server.wm.WindowManagerService': ['performEnableScreen', 'mDelayedExitAnimation',
   'mBootAnimationStopped', 'mSystemBooted', 'mDisplayEnabled', 'mH', 'mGlobalLock'],
 'com.android.server.wm.WindowManagerService$H': ['handleMessage'],
 'com.android.server.statusbar.StatusBarManagerService': ['disableLocked'],
 'com.android.server.policy.PhoneWindowManager': ['isUserSetupComplete'],
 'com.android.server.policy.GlobalActions': ['showDialog', 'ensureLegacyCreated', 'mGlobalActionsAvailable', 'mHandler', 'mShowTimeout'],
 'com.android.server.policy.LegacyGlobalActions': ['showDialog'],
 'com.android.server.om.OverlayManagerSettings': ['mItems', 'persist'],
 'com.android.server.om.OverlayManagerSettings$SettingsItem': ['mOverlay'],
 'com.android.server.pm.UserManagerInternal': ['getUserIds'],
}

def audit(path):
    data = index(path)
    result = {'sha256': hashlib.sha256(Path(path).read_bytes()).hexdigest(), 'classes': {}}
    for name, wanted in TARGETS.items():
        descriptor = 'L' + name.replace('.', '/') + ';'
        members = data.get(descriptor, {'fields': {}, 'methods': {}})
        result['classes'][name] = {
            'fields': {k: v for k, v in members['fields'].items() if k in wanted},
            'methods': {k: v for k, v in members['methods'].items() if k.split('(')[0] in wanted
                        or k.startswith('-$$Nest$') and any(n in k for n in wanted)},
            'absent': [n for n in wanted if n not in members['fields']
                       and not any(k.split('(')[0] == n for k in members['methods'])],
        }
    return result

if __name__ == '__main__':
    result = {}
    for argument in sys.argv[1:]:
        version, path = argument.split('=', 1)
        result[version] = audit(path)
    print(json.dumps(result, ensure_ascii=False, indent=2))
