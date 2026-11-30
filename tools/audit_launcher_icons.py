"""Verify declared icon/folder hook targets in launcher APKs, without JADX aliases.

Usage: python tools/audit_launcher_icons.py 7.10.2=/path/launcher.apk 9.1.2=/path/launcher.apk
This checks DEX structure, not on-device rendering or package-change delivery.
"""
import hashlib
import json
from pathlib import Path
import sys
from audit_system_server import index

LAYOUTS = {
    '7.10.2': {'renderers': ['g8.v','g8.p0','g8.o','g8.m0'],
               'folder': 'com.android.launcher3.folder.b0', 'dock': 'j'},
    '9.1.2': {'renderers': ['b8.x','b8.a1','b8.p','b8.x0'],
              'folder': 'com.android.launcher3.folder.a0', 'dock': 'i'},
}


def audit(version, path):
    layout = LAYOUTS[version]
    data = index(path)
    checked = {}

    def require(name, methods, fields=None):
        members = data['L' + name.replace('.', '/') + ';']
        for method in methods:
            assert method in members['methods'], (version, name, method)
        for field, kind in (fields or {}).items():
            assert members['fields'].get(field) == kind, (version, name, field)
        checked[name] = {'methods': methods, 'fields': fields or {}}

    for renderer in layout['renderers']:
        require(renderer, ['a(Landroid/graphics/Canvas;Landroid/graphics/Rect;)V'])
    require(layout['folder'], ['c(Landroid/graphics/Canvas;)V'],
            {'l':'I','m':'I','n':'I','e':'F','k':'Landroid/view/View;'})
    require('com.android.quickstep.views.IconView',
            ['onDraw(Landroid/graphics/Canvas;)V', 'getDrawable()Landroid/graphics/drawable/Drawable;'])
    require('com.zuoyebang.iot.pad.launcher.mysubject.presentation.view.dock.' + layout['dock'],
            ['draw(Landroid/graphics/Canvas;)V'], {'a':'Landroid/graphics/drawable/Drawable;'})
    for name, field in [('DockView','imageView'),('PresetAppAdaptiveView','bgKousuanPk')]:
        package = 'dock.' if name == 'DockView' else ''
        qualified = ('com.zuoyebang.iot.pad.launcher.mysubject.presentation.view.' + package + name
                     if package else 'com.zuoyebang.iot.pad.launcher.preset.view.' + name)
        members = data['L' + qualified.replace('.', '/') + ';']
        assert field in members['fields'], (version, qualified, field)
        checked[qualified] = {'fields': {field: members['fields'][field]}}
    return {'sha256': hashlib.sha256(Path(path).read_bytes()).hexdigest(), 'checked': checked}


if __name__ == '__main__':
    result = {}
    for argument in sys.argv[1:]:
        version, path = argument.split('=', 1)
        result[version] = audit(version, path)
    print(json.dumps(result, ensure_ascii=False, indent=2))
