# Arashi

面向作业帮 AIbangOS 用户的系统工具箱，包含 Xposed、厂商自定义设置等功能。推荐在 Root 环境下使用，以获得完整功能。

- 仓库：https://github.com/lijinmu666/Arashi-for-Zybos
- 许可证：GPL-3.0
- 应用名：Arashi（包名 `com.lijinmu.arashi`）
- 当前版本：最新公开 release 为 v1.5.0（2026-12-01 发布）；`main` 分支为 1.5.1（versionCode 90），包含 v1.5.0 之后的新功能与适配，尚未确认已发布新的 release（发布前待复核）

## 适用人群

- 作业帮学习机（AIbangOS）用户。
- 需要绕过厂商限制、做系统级自定义的用户。
- 没有 Root 或 Shell 权限也可以使用核心 Hook 功能；冻结应用、执行指令等功能则需要相应权限，详见“安装与使用”。

> ⚠️ 本模块会修改系统行为，操作前请备份重要数据。root 与 Xposed 本身有变砖、失去保修等风险，请自行评估。

## 主要功能

### 包管理服务管控
- 对应用执行禁用、隐藏、挂起、清空数据，卸载也包含在内。
- 冻结列表：支持筛选标签、Robust、全选、反选与取消全部选择、批量选择。
- 卸载冻结模式：保留已卸载的管控应用。

### 厂商限制解除
- 允许 Shell 安装（含厂商删除 runInstall 入口后的兼容恢复）、禁用安装器验证。
- 清除厂商安装黑名单、清除应用详情黑名单。
- 允许 USB、允许无线调试（部分版本）。
- 壁纸设置支持：解除应用设置壁纸的限制，让桌面显示系统壁纸，并启用 Android 14 锁屏动态壁纸支持；动态壁纸需系统提供壁纸选择器。已按样本适配 AIbangOS 3.4.0 的静态与动态壁纸入口，以及不同版本的壁纸框架与桌面 Hook（样本核对边界见 `docs/wallpaper-340-compatibility.md`、`docs/wallpaper-compatibility.md`）。
- 阻止厂商自动卸载、禁用 PadMs 看门狗、禁用强制冻结应用。
- 保留后台进程：拦截划卡清理和厂商熄屏清理，按后台保留白名单保护应用。
- 桌面 ErrorActivity 独立入口：使用组件 disable/enable 禁用或恢复桌面的错误页面，需要 Root；不会隐藏或卸载桌面包本身。
- 设置编辑器：按功能重新分组，包含自由窗口开关等厂商自定义设置（具体条目以应用内为准）。

### 界面与桌面
- 仿 iPadOS 状态栏显示日期，支持其它语言，字体与电量保持一致。
- iOS 桌面图标样式：统一桌面、快捷方式、最近任务及卸载界面的图标样式。
- 隐藏应用快捷方式角标：隐藏桌面快捷方式右下角的来源应用图标。
- 修复桌面移除小组件：允许把快捷方式、小组件拖到原生“移除”目标，包括抽屉模式下的桌面应用图标移除。
- 恢复最近任务菜单：恢复最近任务图标菜单，并解除分屏菜单的卡片位置限制。
- 修复自由窗口：尝试修复从最近任务切换应用时小窗变为全屏的问题。
- 恢复桌面长按菜单：长按桌面空白处打开菜单，可添加小组件。适用于 AIbangOS V9.1.2。
- 恢复应用抽屉：恢复桌面上滑打开全部应用列表，沿用原厂抽屉。适用于 AIbangOS V9.1.2。
- 开发者磁贴与 WebView 页面限制接入开发者选项开关。

### 其他
- 应用内自定义更新：从 Arashi 应用内通过文件管理器安装更新包。
- 部分 Hook 长按可查看详细说明与简介。

## 安装与使用

> 从 Releases 下载哪个 APK、是否需要校验签名或哈希：待确认。

- **Xposed 环境**：推荐使用最新版 LSPosed。Arashi 基于 LibXposed API 102，所用框架必须支持 LibXposed 102。
- **作用域**：Arashi 已声明推荐作用域，按推荐作用域启用即可。
- **重启范围**：涉及 `system_server` 的功能需要重启系统，软重启也可以；不涉及系统框架的功能，只需杀死对应作用域应用的进程。Arashi 内置了通过 Root 权限快速杀死作用域应用进程的功能。
- **Root 与 Shell**：没有 Root 或 Shell 权限不影响核心 Hook 功能，但冻结应用、执行指令等功能无法使用。推荐使用 Root；大部分操作通过 Shell 执行时能力有限，只有在实在不想授予 Root 或有其他原因时，才建议使用 Shell。
- **系统要求**：`minSdk = 31`，仅 `arm64-v8a`。

## 开发相关

- 技术栈：Kotlin + Jetpack Compose、LibXposed、JNI（`dfroot` 内核提权相关代码在 `app/src/main/jni/dfroot`）。
- 构建：Gradle，`compileSdk = 37`，`targetSdk = 34`，AGP 9.3.0，Kotlin 2.4.20。
- 文档：`docs/` 下有代码审查清理、图标遮罩、桌面移除、system_server 兼容性、厂商框架边界、壁纸兼容等核对记录；`tests/` 下有可在主机运行的 Python 回归脚本。
- 贡献与反馈：只通过 GitHub Issue / PR 反馈和贡献，接受功能请求与适配样本提交。

## 许可证

GPL-3.0，见仓库根目录 `LICENSE`。

第三方组件保留各自的许可证与版权声明，不随本项目重新授权：

- DirtyFrag / DFRoot 相关代码（`app/src/main/jni/dfroot/`）：来源为 Yuehong 的集成（MPL-2.0），上游为 DirtyFrag VR，谱系可追溯至 DFRoot（GPL-2.0）；`include.inc` 保留 Odzhan 的 BSD 风格许可证声明。DirtyFrag VR 没有覆盖全部文件的明确仓库级许可证，其余文件保留上游声明。具体来源、固定版本与修改说明见 `third_party/dirtyfrag/NOTICE.md`。
- Inter 字体：SIL Open Font License 1.1，见 `app/src/main/assets/licenses/Inter-OFL.txt`。
- 部分 AOSP 派生代码保留 Apache License 2.0 声明，见对应源文件头。
