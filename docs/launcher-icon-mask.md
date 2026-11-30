# 统一 iOS 样式图标遮罩

## 行为

- 保留 `hook_ios_system_icon_mask` 一个公开开关，同时控制桌面、Dock、文件夹、最近任务图标；Android 14 及以上继续使用原有系统全局自适应图标覆盖。
- 删除原来的独立桌面图标开关。新键有明确布尔值时优先；新键缺失时继承旧 `hook_ios_icons` 的用户选择。两者都缺失则保持默认关闭，保留三态逻辑。
- 远程设置发布用户意图，不再把 SDK 或作用域状态写成关闭。Android 14 需要系统框架和任意一个桌面作用域；Android 12/13 保留原来的桌面处理，系统全局覆盖仍仅支持 Android 14 及以上。
- 普通桌面图标已被厂商遮罩烘焙为位图，仅增加外部裁剪无法改变原形状。普通 renderer 根据当前 View 的 Intent/ComponentName 和 UserHandle，通过 LauncherApps 解析准确的启用 Activity/别名并取得原始图标，再应用遮罩；不回退到 ApplicationInfo 默认图标。缓存按组件、用户、原生位图对象及 generationId 校验，桌面重新绑定或更新位图就重新读取。主题、动态图标继续使用原生 renderer；无准确绑定时安全回退到原生绘制。
- Dock 对原有圆角包装进行解包；7.10.2 的 `dock.j` 和 9.1.2 的 `dock.i` 均在每次绘制时读取当前子图标，避免复用包装对象时仍绘制旧子图标。
- 文件夹背景按字段类型和方法签名校验候选类，避免将 9.1.2 的预览参数类误当成 7.10.2 的背景类。

## 云盘样本核对

遍历 `AIbangOS 样本` 下全部版本目录及设备子目录，找到两份桌面 APK。两者包名均为 `com.zuoyebang.iot.pad.launcher14`。

| 桌面版本 | versionCode | 普通 / 主题 / 时钟 / 占位图标 renderer | 文件夹背景 | Dock 圆角包装 |
| --- | --- | --- | --- | --- |
| 7.10.2 | 5071002 | `g8.v` / `g8.p0` / `g8.o` / `g8.m0` | `folder.b0` | `dock.j` |
| 9.1.2 | 5090102 | `b8.x` / `b8.a1` / `b8.p` / `b8.x0` | `folder.a0` | `dock.i` |

两份样本的图标渲染入口均为 `a(Canvas, Rect)`；最近任务为 `IconView.onDraw(Canvas)`。文件夹背景字段 `l/m/n` 为 int，`e` 为 float，`k` 为 View，入口为 `c(Canvas)`。

SHA-256：

- 7.10.2: `2ffba3f69c18ad38406553c3e15e6304f87fe6ad41aabe500d2451a6200ed1ed`
- 9.1.2: `89b0058b2bf7ec349c767388619db9349b90ac96289ad69cd00b27a51cf32daf`

复查命令：

```sh
python tools/audit_launcher_icons.py 7.10.2=/path/launcher710.apk 9.1.2=/path/launcher912.apk
```

## 验证和限制

`check_launcher_icon_updates.py` 编译实际三个桌面 Hook 和 Drawable，执行 7.10/9.1 renderer 拦截器，验证同一对象换图、最近任务换图、关闭恢复原生绘制、异常后 Canvas 恢复以及文件夹类选择。

`check_ios_icon.py` 验证自适应图层几何和两个 Dock 包装复用后换图；`check_hook_switch_modes.py` 验证旧键迁移、新键优先及远程设置；`check_system_icon_mask.py` 验证全局覆盖事务与关闭清理。

上述为样本静态核对和 JVM 回归，并非真机渲染结果。遮罩不能还原图片资源本身已经裁掉的像素；已被桌面持久化为旧形状的位图须通过桌面正常的图标刷新重新生成。系统覆盖、模块安装或作用域变化后需重启桌面，部分系统图标需重启设备。应用更换别名后是否及时发出刷新仍由系统与桌面原生逻辑决定，Hook 不再用默认图标覆盖更新结果。原有 `com.android.launcher3` 路径保留，但本次云盘没有该包名的新样本。

## ZPD1321 桌面未生效修正

此前只在 `b8.x.a(Canvas, Rect)` 外部裁剪已烘焙的位图，类名匹配不代表形状能够改变。现在只对有准确 Activity 绑定的普通图标使用原始图层重新遮罩；保持原 renderer Paint 的颜色/透明度以及外层徽标绘制。回归新增同组件位图 generationId 改变、位图对象替换、Activity 别名切换以及重复绘制不重复查询的检查。此修正仍待 ZPD1321 真机验证。

## 恢复独立桌面开关

桌面相关 Hook 恢复使用 `hook_ios_icons`，界面名称“桌面图标样式”，仅需桌面作用域；系统全局遮罩独立使用 `hook_ios_system_icon_mask`，仅需 Android 14 及以上的系统框架作用域。删除两键之间的隐式迁移，保留各自保存的用户选择。

深层快捷方式通过 Intent 的 `shortcut_id` 查询对应用户的 ShortcutInfo，使用 getShortcutIconDrawable，缺失时不回退成所属应用图标。传统自定义快捷方式保留自身位图，工厂新生成时保存其原始图层快照，以便摆脱厂商烘焙遮罩；已经从磁盘读取且缺乏原始图层的传统快捷方式只能裁剪现有位图，不能恢复已丢失的像素。

最近任务按 TaskView 对应任务的组件及 userId 重新遮罩；分组卡片按 IconView 匹配容器，避免串用另一个任务。卸载确认页按 app_package_name 获取当前启用的入口 Activity，定位样本的 g8.h0/b8.s0 包装图标；拖拽预览在 setItemInfo 时绑定当前项目。关闭桌面样式时恢复传入的原生 Drawable。尚需真机确认这些入口的显示效果。
