# 旧版桌面、SystemUI 与自由窗口兼容

固件 V7.10.0 对应桌面 APK 7.10.2（com.zuoyebang.iot.pad.launcher14），P20 V7.13.0 对应桌面 APK 7.13.2（com.android.launcher3）。

| 功能 | V7.10.0 | P20 V7.13.0 |
| --- | --- | --- |
| 长按菜单和抽屉 | 开放版本门槛，按原厂签名注册 | Launcher3 注册、旧抽屉类、StateActivity.c1 状态判断、继承的历史状态方法 |
| 最近任务菜单 | setIcon(IconView, Drawable) / showTaskMenu(IconView) | setIcon(Drawable) / showTaskMenu() |
| 分屏菜单位置检查 | j3 / s / f1，仅在构造菜单时调整 | 样本无新版位置谓词，保留旧菜单行为 |
| 壁纸协程 | c1 / d1 | a1 / b1 |
| 图标绘制 | g8.v / p0 / o / m0 | d8.q / j0 / j / d0；文件夹 c0 |
| 快捷方式角标 | 原生独立角标槽 | 深层快捷方式读取无角标原图，保留监督和下载叠层 |
| SystemUI | 现有 A14 分支 | 现有 A12 分支 |
| 自由窗口 | 共享现有修复逻辑，核对服务入口、任务查询、继承的窗口模式和边界、桌面排序调用 | 同左 |

SystemUI 核对包括电量、Wi-Fi、时钟、通知长按、通知图标上限、通知回复、录屏声音、主题色和电源菜单。蓝牙仍按资源名替换，行为由已有回归测试覆盖。

验证包括原始 DEX 签名、模拟回归测试，以及使用 Android 14 framework、libxposed API 102 和 AndroidX Core 的 Java 编译（配置读取器使用替身）。没有完整构建 APK，也没有实机测试。新增回归已加入原有手动编译工作流。

需实测长按、小组件、抽屉手势及移除图标、图标叠层、SystemUI 效果和自由窗口切换。P20 原图无法取得或旧式快捷方式无法还原时保留原图。自由窗口开关维持原有“保留已有小窗状态”的范围。

## 样本 SHA-256

| 固件 | 样本 | SHA-256 |
| --- | --- | --- |
| V7.10.0 | launcher | `2ffba3f69c18ad38406553c3e15e6304f87fe6ad41aabe500d2451a6200ed1ed` |
| V7.10.0 | systemui | `44b08f769af36d420c52b5961c10433817e4ca3545f5f9f17bcba5ca35d77e82` |
| V7.10.0 | services | `7bc2aff795b74c70afa13596dfb7d2bbd6452e30d6ddc29508f21b026efa67c4` |
| P20 V7.13.0 | launcher | `c4b00d84cd7c4bb020007f637bc755bda25b3ab074f3335d810d0ca7d626b17f` |
| P20 V7.13.0 | systemui | `73a66e9a6116c0d5f4e5aa2aa6c9803771c5de1a9077e37b0634d48fd48a22a2` |
| P20 V7.13.0 | services | `d2eb29f306a53d3e8d9a64b19d8242102959c7a607ac54b0398c50dadaba9d18` |

使用 `python tools/audit_ui_compat.py 710|p20 launcher.apk SystemUI.apk services.jar` 重跑签名核对。
