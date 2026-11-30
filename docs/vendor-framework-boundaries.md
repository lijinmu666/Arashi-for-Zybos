# 厂商框架限制适配边界

基线：Arashi `0e9492f`；静态样本为 Android 14 的 AIbangOS 7.10.0 和原始 9.1.2 services.jar。这里只修改 system_server Hook，新增两项设置仅放入关于页的版本号连击对话框。

## 设置与行为

| 设置 | 入口 | 行为 |
|---|---|---|
| 隐藏对话框 → 解除 SN 系统包扫描限制 | InstallPackageHelper.shouldBlockPackage(String,int)，可选旧 PMS 布局 | 仅跳过厂商按 SN 判断的扫描排除；调用者 addForInitLI 去优化。开关默认关闭，切换后重启 |
| 隐藏对话框 → 允许调试调用厂商接口 | ZybosSysApiService.enforceCallerIsSystem() | 仅为真实 UID 0/2000 跳过厂商入口检查；onTransact 去优化。普通应用仍走原检查 |
| 保留后台进程（已有） | 既有 AMS.LocalService.zybForceStopPackage，以及新增 ZybosProcessManagerService.forceStopPackage(String) | 沿用同一白名单，覆盖厂商熄屏清理；package:process 按包名匹配。普通 AOSP force-stop、kill、LMK 机制不变 |
| 允许 Shell 安装（已有） | PackageManagerShellCommand.onCommand / ShellInstallCompat | 在厂商删除 runInstall 系列处理方法时，恢复 streaming/incremental DataLoader 流程、原生支持的安装参数和 staged 等待 |

新增两个开关默认关闭，已明确保存的用户选择继续保留；只需要系统框架作用域。安装 SN 规则只能在下一次包扫描时改变结果，不在运行中注入或重装系统应用。

## 保留 AOSP 机制

- 不 Hook DevicePolicyManagerService.clearDeviceOwner/clearProfileOwner。非所有者身份被拒绝包含 AOSP 原有授权逻辑，因此不新增 root/Shell 清除所有者的权限绕过，也不自动清除任何所有者。
- 厂商 API 只修改入口门禁，不调用 Binder.clearCallingIdentity、不伪造调用 UID，也不拦截 Context 权限或签名查询。方法内部的 silentInstallApk 白名单及后续 Android 权限检查保留；放行入口不等于获准执行全部接口。
- 不拦截 AOSP ActivityManagerService.forceStopPackage/killBackgroundProcesses、native kill 或内存回收。
- SN Hook 不改 ro.serialno、不清除原生包扫描、APK 解析、签名校验或包协调逻辑。
- Shell 安装不改 Binder 身份，也不修改签名/ABI/权限校验。恢复的 --force-sdk 按原始 A14 解析器作为无操作选项；--restrict-permissions、--skip-enable、卷、rollback、update-ownership、APEX/staged 参数转交会话处理，显式标志仍由原生 PackageInstaller 判断。
- streaming/incremental 使用原始 DataLoaderParams 工厂及 nativeInitialize；本地文件通过原始 Metadata.forLocalFile，stdin 模式使用样本保留的 Metadata 三参数构造器补齐被删除的便利工厂。V4 签名经原始 V4Signature 解析后交给会话；后端不支持时返回失败。
- 活动前后台回调、恢复出厂报告和其他未明确涉及的管控接口没有改动。

## 验证

- check_vendor_framework.py：执行真实拦截器，检查开关恢复、root/Shell 与普通/其他用户 UID、原始 Binder 身份、后续检查不被 Hook、SN 调用者去优化、熄屏清理白名单和普通 AOSP 强停入口不变。
- check_shell_dataloader.py：执行真实兼容实现，验证 native loader 工厂选择、会话 addFile/commit、APK/split/stdin 描述符、V4 解析、原生拒绝和异常后的清理。
- check_shell_compat.py / check_shell_install.py：普通安装、参数、staged、原入口和缺失入口、会话授权及失败回退。

主机模拟测试验证 Hook 逻辑和会话接线，不证明设备的 IncFS 支持、ART 优化或 Binder/SELinux 运行结果；仍需真实 7.10.0/9.1.2 设备验证。
