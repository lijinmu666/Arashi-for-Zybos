# 壁纸设置兼容核对

2026-12-06。核对来源为 Google Drive「AIbangOS 样本」，不使用 T50 备份。
原始 DEX 成员与 SHA-256 记录在 [wallpaper-hook-members.json](wallpaper-hook-members.json)。

## 已核对样本

| 系统目录 | Android | 框架 | 桌面 APK |
|---|---|---|---|
| A14/7.10.0 | 14 | services.jar | 桌面_7.10.2.apk |
| A12/7.13.0 | 12 | services.jar | 该目录未提供桌面 |
| A12/7.14.0 | 12 | services.jar | 该目录未提供桌面 |
| A14/9.1.2 | 14 | services.jar | 桌面_9.1.2.apk |

四份 services.jar 的哈希均与此前框架审计中的原始样本一致；9.1.2 为
`773b8f5284d8ab72c6c563d0aa8796fcfe1ac24c69ceb7373451fc4b8c1cf7ee`。
两份桌面 APK 的实际包名都是 `com.zuoyebang.iot.pad.launcher14`。
系统版本号、桌面版本号和桌面混淆布局不能互相替代判断。

## 框架路径

四版均由 `WallpaperManagerService.isSetWallpaperAllowed(String)` 调用
`ZybWallpaperInjector.allowedSetWallpaper(String): boolean`，后者只检查厂商
`ALLOWED_PACKAGES`。静态壁纸和动态壁纸的受检入口均能走到该路径。
Android 12 的 `setWallpaperComponentChecked` 为三参数，Android 14 为四参数；
按方法名对所有声明重载去优化，因此覆盖这两种签名，不写死系统版本。

开启后只让厂商白名单入口返回 true。原来的实现同时令整个
`isSetWallpaperAllowed` 返回 true，会跳过后续的调用 UID/包名一致性检查及
Android 用户/设备管理策略；本次恢复这些原生检查，保留原始 SET_WALLPAPER
等权限检查。Injector 缺失时记录日志并跳过，不再以无条件放行原生服务代替。
对服务的壁纸设置、清除及组件入口独立注册去优化，避免厂商小方法内联。

## 桌面路径

| 桌面版本 | 读取 WallpaperManager.getDrawable 的协程 | 接收 Drawable 并 setBackground 的协程 |
|---|---|---|
| 7.10.2 | `com.zuoyebang.iot.pad.launcher.c1` | `com.zuoyebang.iot.pad.launcher.d1` |
| 9.1.2 | `com.zuoyebang.iot.pad.launcher.l1` | `com.zuoyebang.iot.pad.launcher.m1` |

原实现仅按包名选择 c1/a1，漏掉 9.1.2 的 l1；9.1.2 的 c1 已是触摸监听类，
a1 也不是壁纸协程。本次检查捕获字段 `$this_needLoadK12OrPreK12Period` 的
类型是否为 LauncherActivity，并排除具有 `$rootView` 字段的消费协程，再检查
`invokeSuspend(Object): Object` 签名。保留旧 a1 候选仅供满足同一结构的旧布局使用，
它并非这次样本确认的兼容版本。候选类缺失或注册失败都独立处理。

启用后读取协程返回 null；反编译确认消费端将其转为可空 Drawable，随后
`setBackground(null)`，保留消费协程的正常状态推进。读取/消费协程的 invoke
入口去优化，避免小方法内联。关闭后读取协程执行原实现。

LauncherActivity 的 onCreate/onStart/onResume 独立清除 custom_container 背景并
设置 FLAG_SHOW_WALLPAPER，不拦截全局 View，也不依赖快照协程成功注册。
custom_container 在两份 APK 中分别为 2131362379 和 2131362368，运行时按名称
查找；即便资源缺失也设置窗口标志。仅处理桌面自身声明的生命周期方法。

## 验证与边界

- 四份框架、两份桌面均完成原始 DEX 签名核对，并人工审查白名单调用、原生检查、壁纸读取及 setBackground 数据流。
- `python tests/check_launcher_wallpaper.py` 使用真实 Hook 文件编译执行，覆盖两种布局、混淆名复用、开关关闭、目标缺失、注册失败、资源缺失及原始生命周期异常。
- `python tests/check_framework_restrictions.py` 编译执行真实框架 Hook，覆盖厂商入口放行、开关恢复、服务原生检查不被替换及可选 Injector 缺失。
- 新增桌面测试纳入 GitHub Actions；此次主机验证未构建完整 APK，也不代表设备实测通过。
- A12 两个目录只有框架样本，不能宣称已验证其桌面渲染；其他未提供样本的版本也不保证兼容。已有 com.android.launcher3 作用域入口保留，目标结构不匹配时安全跳过。
- 开启模块并勾选系统框架和实际桌面作用域后，需要重启设备加载改动；仍需真机验证静态壁纸、动态壁纸、回到桌面及主题切换。

原始 DEX 审计复现示例：

```sh
python tools/audit_wallpaper_hooks.py \
  framework:7.10.0=/path/7.10.0/services.jar \
  framework:7.13.0=/path/7.13.0/services.jar \
  framework:7.14.0=/path/7.14.0/services.jar \
  framework:9.1.2=/path/9.1.2/services.jar \
  launcher:7.10.2=/path/7.10.0/launcher.apk \
  launcher:9.1.2=/path/9.1.2/launcher.apk
```

2026-12-07：补充 3.4.0 的方法内 Settings 包名限制适配，详见
[wallpaper-340-compatibility.md](wallpaper-340-compatibility.md)。此版本不走 Injector。
