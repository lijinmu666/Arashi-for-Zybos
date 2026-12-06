# system_server Hook 框架核对

2026-11-28；基线为 `8009ffe`。范围仅为 `HookEntry.installSystemServerHooks()` 及其调用的 Hook，不包含安装器 APK、设置、桌面或 SystemUI 进程内的功能。

## 样本

| AIbangOS | Android | 云盘来源 | services.jar SHA-256 |
|---|---|---|---|
| 7.10.0 | 14 | A14/7.10.0/services.jar | `7bc2aff795b74c70afa13596dfb7d2bbd6452e30d6ddc29508f21b026efa67c4` |
| 7.13.0 | 12 | A12/7.13.0/services.jar | `d2eb29f306a53d3e8d9a64b19d8242102959c7a607ac54b0398c50dadaba9d18` |
| 7.14.0 | 12 | A12/7.14.0/services.jar | `46580a2c848d81d52d52df1b1e44feabfa0458c7d58c5bb8c31442d5f11d694f` |
| 9.1.2 | 14 | A14/9.1.2/frameworks_9.1.2.zip 内 system/framework/services.jar | `773b8f5284d8ab72c6c563d0aa8796fcfe1ac24c69ceb7373451fc4b8c1cf7ee` |

9.1.2 必须使用上面的原始样本。旧的 Android 12 结构 services.jar（SHA-256 `0e661426f9b33e82a53ba78ba56988eb6d7229fa8e30776b1ad08e7350da8c45`）不能替代这次的 9.1.2 样本。

## 功能入口

“匹配”表示原始 DEX 中的类、字段、参数和返回类型与 Hook 对应，结合反编译调用路径审查；不代表已在设备上实测。A12/A14 的框架布局不能仅凭 AIbangOS 版本号推测。

| 功能 | 7.10.0 / A14 | 7.13.0 / A12 | 7.14.0 / A12 | 9.1.2 / A14 |
|---|---|---|---|---|
| 允许 Shell 安装 | 原有 runInstall 系列入口 | 原有 runInstall 系列入口 | 原有入口 + 4 参数会话检查 | 5 个 runInstall 入口缺失；使用已有会话辅助方法兼容；会话检查多一个 Computer 参数 |
| 安装器授权检查（系统服务侧） | 样本无此机制 | 样本无此机制 | handleInstall + isZybInstallerPrivileged 匹配 | 同左，匹配 |
| 清除安装黑名单 | InstallPackageHelper 字段匹配 | PMS 字段匹配 | PMS 字段匹配 | InstallPackageHelper 字段匹配 |
| 屏蔽包名/类名限制列表 | 匹配；补持续查询拦截 | 同左 | 同左 | 同左 |
| 允许 USB | ZybosSysApiService.isDisallowUSB 匹配 | 匹配 | 匹配 | 匹配 |
| 允许设置壁纸 | Injector 白名单入口 + 原生服务调用链匹配 | 匹配 | 匹配 | 匹配 |
| 清除应用详情黑名单 | ATMS.isDisabledDetailApp(String, Intent) 匹配 | 匹配 | 匹配 | 匹配 |
| 保留后台应用 | AMS.LocalService.zybForceStopPackage(String,int) 匹配 | 匹配 | 匹配 | 匹配 |
| 允许无线调试 | 样本无 shouldDisableWifiAdb，现有版本限制关闭 | 匹配 | 匹配 | 匹配，补 capability 查询调用者去优化 |
| 阻止厂商自动卸载 | 样本无 deleteIllegalApps，现有版本限制关闭 | deleteIllegalApps + 静态列表匹配 | 同左 | 原始样本没有该方法及列表；安全跳过，不虚构替代入口 |
| 禁用 PadMs 看门狗 | 样本无该机制 | 样本无该机制 | startPadMsWatchdog + ensurePadMsAlive 匹配 | 匹配，增加原始 DEX nest bridge 的去优化 |
| 禁用强制冻结应用 | 样本无该机制 | 样本无该机制 | ProtectedPackages + PMS 策略入口匹配 | ProtectedPackages + PMS；安装/卸载调用迁移至 InstallPackageHelper/DeletePackageHelper，已补去优化 |
| 包管理：卸载与回调 | PMS + PackageInstallerService 匹配 | PMS + PackageInstallerService 匹配 | 同左 | 同 7.10；内部保留数据标志位入口位于 DeletePackageHelper |
| 包管理：冻结验证 | PMS.setEnabledSettings(List,int,String)，补 Binder/nest 调用者去优化 | PMS.setEnabledSetting 六参数入口匹配 | 同左 | 同 7.10 |
| 包管理：隐藏、暂停、清除数据 | IPackageManagerImpl + AMS 匹配 | PMS + AMS 匹配 | 同左 | 同 7.10 |
| 开机动画免等待 | WMS 字段、performEnableScreen、H 入口匹配 | 匹配 | 匹配 | 匹配；消息 101/60 秒延迟路径一致 |
| 传统电源菜单（框架侧） | GlobalActions + LegacyGlobalActions 匹配 | 匹配 | 匹配 | 匹配 |
| 导航与下拉面板（框架侧） | StatusBarManagerService.disableLocked + PWM.isUserSetupComplete 匹配 | 匹配 | 匹配 | 匹配 |
| 全局 iOS 图标遮罩 | OMS 字段/persist 匹配；Android 14 路径 | SDK < 34，按原设计跳过 | SDK < 34，按原设计跳过 | 同 7.10；随附 framework.jar 的字符串 FabricatedOverlay 接口可核对 |

9.1.2 的 Shell 兼容实现现通过原始 `PackageManagerShellCommandDataLoader` 创建 incremental/streaming 参数，使用真实会话 `addFile` 和原始提交处理，支持本地 APK、split、stdin 文件描述符及 V4 签名。IncFS 或 native loader 不可用时保留原始异常/失败结果，不回报伪造成功。实现和主机验证详见 [vendor-framework-boundaries.md](vendor-framework-boundaries.md)。

## 本次改动

- 策略在构造完成后仍可调用 `setPackageListDisallow` / `setClassListDisallow` 重新填充列表。原先仅在构造后清空，会再次受限；现在开启清除黑名单时拦截对应的拒绝查询，关闭后执行原查询，不改动允许列表查询。
- 强制冻结补齐 Android 14 的 `setEnabledSettings`、`setEnabledSettingInternalLocked`、安装/卸载辅助类及 nest bridge 调用路径的去优化。
- 冻结验证补齐 A12 PMS 和 A14 Binder 实现的启用状态 API 调用者去优化，防止优化后绕过私有验证入口。
- 看门狗补齐 A14 `-$$Nest$mensurePadMsAlive`，可选方法独立安装。
- 无线调试补齐 `isAdbWifiSupported`；壁纸和应用详情限制补齐原始调用者去优化。
- 不改变原来的版本限制和默认开关规则；缺少厂商机制时跳过相应 Hook，不中断其他功能。

## 复核与验证

`system-server-members.json` 记录从四份原始 DEX 提取的成员签名、代码单元数和缺失成员；可以用以下命令重建，不依赖 JADX 重命名或第三方 Python 包：

```sh
python tools/audit_system_server.py \
  7.10.0=/path/7.10.0/services.jar \
  7.13.0=/path/7.13.0/services.jar \
  7.14.0=/path/7.14.0/services.jar \
  9.1.2=/path/9.1.2/services.jar > docs/system-server-members.json
```

主机回归使用真实 Hook Java 文件和模拟框架编译执行，覆盖开关恢复、策略重新写入、4/5 参数会话检查、Shell 命令兼容、卸载回调、冻结/隐藏/暂停/清除数据、壁纸可选类缺失、版本默认值与原有就绪检查。它不能证明 ART 或真实设备启动行为；最终仍需各版本设备上的 LSPosed 日志和功能测试。此次未构建完整 APK。

2026-12-06 壁纸复核：仅放行 Injector 厂商白名单，保留 WallpaperManagerService 的原生 UID/包名及用户策略检查；桌面 7.10.2 / 9.1.2 的协程布局、样本和验证边界见 [wallpaper-compatibility.md](wallpaper-compatibility.md)。
