"""Check wallpaper hook signatures in original DEX; no JADX aliases or extra packages.

python tools/audit_wallpaper_hooks.py framework:7.10.0=/path/services.jar \
    launcher:7.10.2=/path/launcher.apk [...]
This checks sample structure, not ART execution or on-device wallpaper rendering.
"""
import hashlib
import json
from pathlib import Path
import sys
from audit_system_server import index

LAUNCHER = 'com.zuoyebang.iot.pad.launcher.LauncherActivity'
OWNER = '$this_needLoadK12OrPreK12Period'
LAYOUTS = {'7.10.2': ('c1', 'd1'), '9.1.2': ('l1', 'm1')}


def audit(kind, version, path):
    data = index(path)
    checked = {}

    def require(name, methods, fields=None):
        members = data['L' + name.replace('.', '/') + ';']
        for method in methods:
            assert method in members['methods'], (kind, version, name, method)
        for field, descriptor in (fields or {}).items():
            assert members['fields'].get(field) == descriptor, (kind, version, name, field)
        checked[name] = {
            'methods': {key: members['methods'][key] for key in methods},
            'fields': {key: members['fields'][key] for key in fields or {}},
        }
        return members

    if kind == 'legacy':
        assert version == '3.4.0', version
        assert 'Lcom/android/server/wallpaper/ZybWallpaperInjector;' not in data
        service = 'com.android.server.wallpaper.WallpaperManagerService'
        descriptor = 'Lcom/android/server/wallpaper/WallpaperManagerService$WallpaperData;'
        require(service, [
            'setWallpaper(Ljava/lang/String;Ljava/lang/String;Landroid/graphics/Rect;ZLandroid/os/Bundle;ILandroid/app/IWallpaperManagerCallback;I)Landroid/os/ParcelFileDescriptor;',
            'setWallpaperComponentChecked(Landroid/content/ComponentName;Ljava/lang/String;I)V',
            'setWallpaperComponent(Landroid/content/ComponentName;I)V',
            'isWallpaperSupported(Ljava/lang/String;)Z',
            'isSetWallpaperAllowed(Ljava/lang/String;)Z',
            'checkPermission(Ljava/lang/String;)V',
            'lambda$setWallpaper$10$WallpaperManagerService(Ljava/lang/String;)Ljava/lang/Boolean;',
            'migrateSystemToLockWallpaperLocked(I)V',
            'getWallpaperSafeLocked(II)' + descriptor,
            'updateWallpaperBitmapLocked(Ljava/lang/String;' + descriptor + 'Landroid/os/Bundle;)Landroid/os/ParcelFileDescriptor;',
        ], {'mLock': 'Ljava/lang/Object;', 'mLockWallpaperMap': 'Landroid/util/SparseArray;'})
        require(service + '$WallpaperData', [], {
            'imageWallpaperPending': 'Z', 'whichPending': 'I',
            'setComplete': 'Landroid/app/IWallpaperManagerCallback;',
            'fromForegroundApp': 'Z', 'cropHint': 'Landroid/graphics/Rect;', 'allowBackup': 'Z',
        })
    elif kind == 'framework':
        require('com.android.server.wallpaper.ZybWallpaperInjector', ['allowedSetWallpaper(Ljava/lang/String;)Z'])
        service = data['Lcom/android/server/wallpaper/WallpaperManagerService;']
        names = {'isSetWallpaperAllowed', 'setWallpaper', 'clearWallpaper',
                 'setWallpaperComponent', 'setWallpaperComponentChecked'}
        methods = [method for method in service['methods'] if method.split('(')[0] in names]
        assert names <= {method.split('(')[0] for method in methods}, version
        require('com.android.server.wallpaper.WallpaperManagerService', methods)
    elif kind == 'launcher':
        producer, consumer = LAYOUTS[version]
        require(LAUNCHER, ['onCreate(Landroid/os/Bundle;)V', 'onStart()V', 'onResume()V'])
        fields = {OWNER: 'L' + LAUNCHER.replace('.', '/') + ';'}
        for suffix, required in [(producer, fields), (consumer, dict(fields, **{'$rootView': 'Landroid/view/View;'}))]:
            members = require('com.zuoyebang.iot.pad.launcher.' + suffix,
                              ['invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;'], required)
            if suffix == producer:
                assert '$rootView' not in members['fields'], version
        # Reused names must not pass the production structural guard by accident.
        rejected = []
        for suffix in {'a1', 'c1', 'l1'} - {producer}:
            name = 'Lcom/zuoyebang/iot/pad/launcher/' + suffix + ';'
            candidate = data.get(name, {'fields': {}, 'methods': {}})
            assert candidate['fields'].get(OWNER) != fields[OWNER], (version, suffix)
            rejected.append(suffix)
        checked['rejected_snapshot_names'] = sorted(rejected)
    else:
        raise ValueError('Expected framework, legacy or launcher')
    return {'sha256': hashlib.sha256(Path(path).read_bytes()).hexdigest(), 'checked': checked}


if __name__ == '__main__':
    result = {}
    for arg in sys.argv[1:]:
        label, path = arg.split('=', 1)
        kind, version = label.split(':', 1)
        result[label] = audit(kind, version, path)
    print(json.dumps(result, ensure_ascii=False, indent=2))
