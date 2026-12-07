# AIbangOS 3.4.0 壁纸设置兼容

2026-12-07。样本为用户提供的 services (3).jar，SHA-256：
`24e9cd9ef8c55e2e36cb745167cb2917a47ee4a0f90f9d768cb8aff618efda7c`。
原始 DEX 成员签名核对记录见 [wallpaper-340-members.json](wallpaper-340-members.json)。

## 样本行为

该样本没有 ZybWallpaperInjector。静态 setWallpaper 的八参数入口在原生支持状态
和用户策略检查后，只继续处理 com.android.settings 的请求，否则返回 null。
三参数 setWallpaperComponentChecked 也有相同包名限制，不通过时直接返回。
直接调用的私有 setWallpaperComponent(ComponentName,int) 保留组件权限、跨用户
处理、服务校验和绑定实现。这与此前核对的 7.x / 9.x Injector 布局不同。

## 适配边界

新增 LegacyWallpaperHooks，由 system_server 初始化调用，使用原有“壁纸设置”开关。
只接受 ro.build.version.os 的 V3.4.0 / 3.4.0（可带构建后缀），同时要求没有
Injector。目标方法返回类型、参数及所需数据字段在注册前全部核对。静态和动态入口
独立注册，任何一条布局不匹配就跳过该条，保留原始行为，不推广到未知旧版。

动态壁纸继续用真实调用包名执行原始 isWallpaperSupported 和 isSetWallpaperAllowed，
通过后调用样本保留的私有组件设置方法；其权限检查和实际绑定继续由系统执行。

静态入口按照样本原始 DEX 的顺序保留以下步骤，仅省略厂商的 Settings 包名比较：

1. 原始 handleIncomingUser 处理和 SET_WALLPAPER 权限检查。
2. 壁纸类别参数检查、原始 AppOps 支持检查及 UID/包名/用户策略检查。
3. 裁剪矩形验证；缺省矩形使用 (0,0,0,0)。
4. 清除调用身份后，调用样本的前台应用判断方法，finally 恢复身份。
5. 持有原始 mLock；仅按样本条件迁移系统壁纸到锁屏，再取得目标 WallpaperData。
6. 清除调用身份，调用原始 updateWallpaperBitmapLocked，保留真实文件描述符与 extras。
7. 仅在文件描述符非 null 时写入待处理状态、目标类别、完成回调、前台标记、裁剪和备份标记。
8. finally 恢复身份。运行时错误按原异常传播，不伪造成功，也不在部分写入后重试原始入口。

系统设置自身的请求和开关关闭时直接执行原方法。不伪造调用包名，不修改 UID，
不无条件放行 isSetWallpaperAllowed，不触碰全局 String.equals。
壁纸 Binder 的 onTransact 调用者去优化，减少已编译调用路径内联绕过拦截的风险。

此改动没有添加壁纸选择器，也没有启用锁屏独立动态壁纸或改变桌面渲染。
只检查了 services.jar，不能据此断言 3.4.0 的设置、桌面或选择器 APK 状态。

## 验证

`python tests/check_legacy_wallpaper.py` 编译并执行真实 Hook，验证：

- 第三方包名进入真实写入/绑定调用，保留返回描述符、extras 和完成回调等状态。
- AppOps、用户策略、调用包名不匹配、权限、跨用户、类别、裁剪检查的拒绝行为。
- 身份恢复、写入或绑定错误传播、null 描述符不更新成功状态、不重复执行操作。
- 开关关闭和系统设置调用走原实现；现代版本、未知版本、Injector 存在时跳过。
- 静态布局缺失不影响动态入口注册，Binder 调用者去优化。

原有 `check_framework_restrictions.py`、`check_launcher_wallpaper.py` 均通过。
新增测试已加入 GitHub Actions。主机测试不等于 ART / 真实设备测试，未构建完整 APK。
安装包含此提交的新版 Arashi 后，开启壁纸设置并重启设备，再分别测试静态和动态壁纸。

签名审计复现：

```sh
python tools/audit_wallpaper_hooks.py 'legacy:3.4.0=/path/services.jar'
```
