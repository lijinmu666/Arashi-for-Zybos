"""Check declared UI/freeform members in supplied firmware samples (not a device test).
Usage: python tools/audit_ui_compat.py 710|p20 launcher.apk SystemUI.apk services.jar
"""
import hashlib,json,sys
from pathlib import Path
from audit_system_server import index
layout,launcher,systemui,services=sys.argv[1:]
assert layout in ('710','p20')
results={}
for scope,path in [('launcher',launcher),('systemui',systemui),('services',services)]:
 data=index(path)
 checked={}
 def require(name,methods=(),fields=None):
  members=data['L'+name.replace('.','/')+';']
  for m in methods:assert m in members['methods'],(scope,name,m)
  for f,t in (fields or {}).items():assert members['fields'].get(f)==t,(scope,name,f,t)
  checked[name]={'methods':list(methods),'fields':fields or {}}
 if scope=='launcher':
  legacy=layout=='p20'
  require('com.android.launcher3.dragndrop.DragLayer',['recreateControllers()V'])
  require('com.android.launcher3.allapps.'+('AllAppsContainerView' if legacy else 'ActivityAllAppsContainerView'),['getDescription()Ljava/lang/String;']+([] if legacy else ['isInAllApps()Z']))
  require('com.android.quickstep.views.TaskView',['setIcon(Landroid/graphics/drawable/Drawable;)V','showTaskMenu()Z','getIconView()Lcom/android/quickstep/views/IconView;'] if legacy else ['setIcon(Lcom/android/quickstep/views/IconView;Landroid/graphics/drawable/Drawable;)V','showTaskMenu(Lcom/android/quickstep/views/IconView;)Z'])
  for name in (['d8.q','d8.j0','d8.j','d8.d0'] if legacy else ['g8.v','g8.p0','g8.o','g8.m0']):require(name,['a(Landroid/graphics/Canvas;Landroid/graphics/Rect;)V'])
  require('com.android.launcher3.folder.'+('c0' if legacy else 'b0'),['c(Landroid/graphics/Canvas;)V'],{'l':'I','m':'I','n':'I','e':'F','k':'Landroid/view/View;'})
  if legacy:
   require('a9.k',['c1(La9/a;)Z'])
   require('com.android.launcher3.g3',['i(Lcom/android/launcher3/g3;)Lcom/android/launcher3/g3;'])
  else:require('com.android.quickstep.j3',['a(Lcom/android/launcher3/s;Lcom/android/quickstep/views/f1;)Ljava/util/List;'])
  for name in (['a1','b1'] if legacy else ['c1','d1']):require('com.zuoyebang.iot.pad.launcher.'+name,['invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;'],{'$this_needLoadK12OrPreK12Period':'Lcom/zuoyebang/iot/pad/launcher/LauncherActivity;'})
 elif scope=='systemui':
  legacy=layout=='p20'
  require('com.android.systemui.'+('BatteryMeterView' if legacy else 'battery.BatteryMeterView'),fields={'mElectricityView':'Landroid/widget/ImageView;'})
  require('com.android.systemui.statusbar.policy.Clock',['getSmallTime()Ljava/lang/CharSequence;'])
  require('com.android.systemui.statusbar.'+('policy' if legacy else 'connectivity')+'.WifiIcons',fields={'WIFI_FULL_ICONS':'[I','WIFI6_FULL_ICONS':'[I','WIFI_NO_INTERNET_ICONS':'[I'})
  for cls,field in [('row.ExpandableNotificationRowController','mAllowLongPress'),('stack.NotificationStackScrollLayoutController','mAllowLongPress'),('row.NotificationMenuRow','mShouldShowMenu')]:require('com.android.systemui.statusbar.notification.'+cls,fields={field:'Z'})
  require('com.android.systemui.statusbar.phone.NotificationIconContainer',['calculateIconTranslations()V' if legacy else 'calculateIconXTranslations()V'],{'mIsStaticLayout':'Z','mOnLockScreen':'Z'})
  require('com.android.systemui.theme.ThemeOverlayController',['start()V','reevaluateSystemTheme(Z)V'],{'mIsMonetEnabled':'Z'})
  require('com.android.systemui.qs.tileimpl.QSTileViewImpl',[n+('(I)I' if legacy else '(IZ)I') for n in ['getBackgroundColorForState','getLabelColorForState','getSecondaryLabelColorForState']])
  require('com.android.systemui.screenrecord.ScreenRecordDialog',['requestScreenCapture()V' if legacy else 'requestScreenCapture(Lcom/android/systemui/media/MediaProjectionCaptureTarget;)V'],{'mAudioSwitch':'Landroid/widget/Switch;'})
  require('com.android.systemui.statusbar.notification.row.NotificationContentView',['calculateVisibleType()I'])
  require('com.android.systemui.globalactions.GlobalActionsImpl')
 else:
  require('com.android.server.wm.ActivityTaskManagerService',['startActivityFromRecents(ILandroid/os/Bundle;)I'])
  require('com.android.server.wm.RootWindowContainer',['anyTaskForId(II)Lcom/android/server/wm/Task;'])
  require('com.android.server.wm.TaskDisplayArea',['moveHomeRootTaskToFront(Ljava/lang/String;)V'])
  require('com.android.server.wm.ConfigurationContainer',['getWindowingMode()I','getBounds()Landroid/graphics/Rect;'])
  require('com.android.server.wm.ActivityTaskSupervisor',['startActivityFromRecents(IIILcom/android/server/wm/SafeActivityOptions;)I'])
 results[scope]={'sha256':hashlib.sha256(Path(path).read_bytes()).hexdigest(),'checked':checked}
print(json.dumps({'layout':layout,'validation':'declared DEX signatures only; device validation pending','samples':results},ensure_ascii=False,indent=2))
