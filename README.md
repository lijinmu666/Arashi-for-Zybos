# Arashi

面向 root 用户的作业帮 AIbangOS 系统工具箱，包含 Xposed、厂商自定义设置等功能。

- 仓库：https://github.com/lijinmu666/Arashi-for-Zybos
- 许可证：GPL-3.0
- 应用名：Arashi（包名 `com.lijinmu.arashi`）
- 当前版本：v1.5.0（2026-12-01 发布）；`main` 分支已是 1.5.1（versionCode 90），在 v1.5.0 之后还有提交，尚未发新 release

## 适用人群

- 已 root 的作业帮学习机（AIbangOS）用户。
- 需要绕过厂商限制、做系统级自定义的用户。

> ⚠️ 本模块会修改系统行为，操作前请备份重要数据。root 与 Xposed 本身有变砖、失去保修等风险，请自行评估。

## 主要功能

### 包管理服务管控（v1.5.0 起）
- 对应用执行禁用、隐藏、挂起、清空数据，卸载也包含在内。
- 冻结列表：支持筛选标签、Robust、全选与反选、批量选择。
- 卸载冻结模式：保留已卸载管控应用（2026-12-06 新增）。

### 厂商限制解除
- 允许 Shell 安装（含厂商删除 runInstall 入口后的兼容恢复）、禁用安装器验证。
- 清除厂商安装黑名单、清除应用详情黑名单。
- 允许 USB、允许设置壁纸、允许无线调试（部分版本）。
- 阻止厂商自动卸载、禁用 PadMs 看门狗、禁用强制冻结应用。
- 保留后台应用（白名单，覆盖厂商熄屏清理）。

### 界面与桌面
- 仿 iPadOS 状态栏显示日期，支持其它语言，字体与电量保持一致。
- iOS 样式图标遮罩（桌面、Dock、文件夹、最近任务统一开关）。
- 修复桌面移除小组件：允许把快捷方式、小组件拖到原生“移除”目标。
- 恢复最近任务图标菜单（可选启动器 Hook，2026-12-06）。
- 开发者磁贴与 WebView 页面限制接入开发者选项开关。

### 其他
- 应用内自定义更新：从 Arashi 应用内通过文件管理器安装更新包。
- 通过 Root 调用厂商 Binder 接口的控制台（2026-12-02 新增）。
- 部分 Hook 长按可查看详细说明与简介。
- 关于页有 Telegram 链接（具体链接见应用内关于页）。

## 适配情况（样本核对，非全部真机实测）

仓库 `docs/system-server-compatibility.md`（2026-11-28）核对过的版本：

| AIbangOS | Android | 备注 |
| --- | --- | --- |
| 7.10.0 | 14 | services.jar 样本核对 |
| 7.13.0 | 12 | services.jar 样本核对 |
| 7.14.0 | 12 | services.jar 样本核对 |
| 9.1.2 | 14 | 原始 services.jar 样本核对 |

不同版本的功能入口有差异（例如 9.1.2 的 runInstall 入口缺失，改用已有会话方法兼容），具体见 `docs/` 下的核对文档。**样本静态核对不等于真机实测通过。**

## 安装与使用（待确认）

> 以下步骤仓库里没有明确说明，等确认后再补，不要凭印象写：
>
> 1. 从 Releases 下载哪个 APK（v1.5.0 的产物）？—— 待确认
> 2. 需要哪种 Xposed 环境（LSPosed / LibXposed，API 101+）？模块 `module.prop` 写的是 `minApiVersion=101`、`targetApiVersion=102` —— 待确认
> 3. 作用域如何勾选？`scope.list` 包含 system、安装器、设置、SystemUI、桌面（`com.zuoyebang.iot.pad.launcher14` / `com.android.launcher3`）、`com.zuoyebang.iot.zptcpservice` 等 —— 待确认是否需要逐项说明
> 4. 是否需要 Shizuku？`app/build.gradle` 依赖了 Shizuku 13.1.5 —— 待确认
> 5. 最低 Android 版本：`minSdk = 31`，仅 `arm64-v8a` —— 已核对

## 正在进行的工作

- **PR #6（2026-12-03）：重新设计 Arashi 控制台布局**——宽屏双栏、窄屏单栏；显示和状态查询用统一操作行，进度和结果在对应分组内显示；应用管控显示所选应用的名称和包名，操作按钮与影响说明集中排列。目前是 DRAFT 草稿，设置入口检查通过，APK 编译与实机验证待完成。
- **PR #7（2026-12-03）：移除控制台和图标展开动画**——移除底栏控制台、页面及专用实现，保留主页、越狱、设置；移除图标展开动画的开关、设置键、Hook 及专用测试，保留另外两个隐藏开关和其他桌面功能。残留引用扫描、导航/隐藏开关检查、桌面图标与遮罩、通知图标、开机动画回归通过，未编译 APK 或上机验证。
- 两条 PR 都没有评论。#6 与 #7 都改了 `MiuixPages.kt`，对“控制台”的处理方向相反（一个重设计、一个移除），发版前值得先定一下取舍。

## 开发相关

- 技术栈：Kotlin + Jetpack Compose、LibXposed、JNI（`dfroot` 内核提权相关代码在 `app/src/main/jni/dfroot`）。
- 构建：Gradle，`compileSdk = 37`，`targetSdk = 34`，AGP 9.3.0，Kotlin 2.4.20。
- 文档：`docs/` 下有代码审查清理、图标遮罩、桌面移除、system_server 兼容性、厂商框架边界等核对记录；`tests/` 下有可在主机运行的 Python 回归脚本。
- 贡献与反馈：欢迎提 Issue / PR（具体流程待确认）。

## 许可证

GPL-3.0，见仓库根目录 `LICENSE`。
