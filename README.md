# Arashi

面向作业帮 AIbangOS 用户的系统工具箱，提供 Xposed 模块、厂商自定义设置和应用管理功能。需要特权的操作使用设备上已有的 Root 或 Shell 权限。

- 仓库：https://github.com/lijinmu666/Arashi-for-Zybos
- 许可证：GPL-3.0
- 应用名：Arashi（包名 `com.lijinmu.arashi`）
- 公开版本见 [GitHub Releases](https://github.com/lijinmu666/Arashi-for-Zybos/releases)。`main` 分支的构建版本为 1.6.0（versionCode 421）。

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
- 桌面图标工具（Root）：JSON 布局导入/导出、普通图标及文件夹的一键补位、操作前数据库快照和回滚。第一版仅支持同设备、同桌面版本和同布局库还原；厂商特殊项目及小组件不会自动重建。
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

- **Xposed 环境**：推荐使用最新版 LSPosed。Arashi 基于 LibXposed API 102，所用框架必须支持 LibXposed 102。
- **作用域**：Arashi 已声明推荐作用域，按推荐作用域启用即可。
- **重启范围**：涉及 `system_server` 的功能需要重启系统，软重启也可以；不涉及系统框架的功能，只需杀死对应作用域应用的进程。Arashi 内置了通过 Root 权限快速杀死作用域应用进程的功能。
- **Root 与 Shell**：Arashi 仅使用设备已有的 Root 或经 Shizuku 授权的 Shell。冻结应用、执行指令等功能需要相应权限。核心 Hook 功能依赖 Xposed 框架，可独立于 Arashi 的 Root／Shell 工作模式使用。
- **系统要求**：Android 12（API 31）及以上的作业帮 AIbangOS。

## 开发相关

- 技术栈：Java、Kotlin、Jetpack Compose、LibXposed。
- 构建：Gradle，`compileSdk = 37`，`targetSdk = 34`，AGP 9.3.0，Kotlin 2.4.20。
- 文档：`docs/` 下有代码审查清理、图标遮罩、桌面移除、system_server 兼容性、厂商框架边界、壁纸兼容等核对记录；`tests/` 下有可在主机运行的 Python 回归脚本。
- 贡献与反馈：只通过 GitHub Issue / PR 反馈和贡献，接受功能请求与适配样本提交。

## 许可证

GPL-3.0，见仓库根目录 `LICENSE`。

第三方组件保留各自的许可证与版权声明，不随本项目重新授权：

- Inter 字体：SIL Open Font License 1.1，见 `app/src/main/assets/licenses/Inter-OFL.txt`。
- 部分 AOSP 派生代码保留 Apache License 2.0 声明，见对应源文件头。
