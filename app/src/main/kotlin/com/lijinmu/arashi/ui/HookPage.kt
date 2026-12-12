package com.lijinmu.arashi.ui

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import com.lijinmu.arashi.settings.BackgroundWhitelistActivity
import com.lijinmu.arashi.tcp.TcpHistoryActivity
import com.lijinmu.arashi.tools.ScopedAppStopper
import com.lijinmu.arashi.xposed.HookConfig
import com.lijinmu.arashi.xposed.HookScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Observe the initial pass so a row's switch does not swallow long presses. */
private fun Modifier.hookHelpLongPress(onShow: () -> Unit): Modifier =
    semantics { onLongClick(label = "查看说明") { onShow(); true } }
        .pointerInput(onShow) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any {
                                !it.pressed || (it.position - down.position).getDistance() > viewConfiguration.touchSlop
                            }) return@withTimeoutOrNull true
                    }
                }
                if (released == null) {
                    onShow()
                    // Consume release to keep a long press from toggling the Hook.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        }

private fun hookDescription(key: String): String? = when (key) {
    HookConfig.KEY_DISABLE_PADMS_WATCHDOG -> "禁止系统重新拉起、恢复 PadMs (com.zuoyebang.padms)，该看门狗机制最早于 V7.14.0 出现，用于解决杀 PadMs 后复活诈尸。该 Hook 与拦截 PadMs 行为无关，仅阻止系统强制干预 PadMs，所以你仍然需要自行处理 PadMs"
    HookConfig.KEY_DISABLE_INSTALLER_AUTH -> "特权安装者的定义是安装方为系统应用，或UID1000、UID0，UID2000 需要构建类型为非 user 的系统才能判定为特权安装者；无特权的安装者仅允许更新自身。(终止安装: Non-privileged caller can only self-update)；即便被判定为特权安装者，系统还会再查一遍安装者包名。安装者包名为null时 (空字符串\"\"与\"null\"有区别)，或安装者是系统应用会通过检查。如果根据安装来源包名找不到对应应用或不为系统应用，则该检查系统不予通过。(终止安装: Installer package not authorized)\n\n如果遇到上述错误，可尝试打开该 Hook 以禁用验证"
    HookConfig.KEY_DISABLE_FORCED_FREEZE -> "禁止系统框架 (system_server) 强制冻结应用。系统框架会尝试冻结黑名单应用，并且拒绝解冻它们，冻结状态不会随卸载后解除。该冻结与 PadMs 是有区别的，PadMs 在新版本中也会冻结应用，两者不能混为一谈。该 Hook 不会干预其它冻结"
    HookConfig.KEY_CLEAR_BLACKLIST -> "系统框架无条件禁止以下包名安装，名单因系统版本而异。系统框架仅作包名检查，如果更换包名，不绕过该限制同样也可以安装\n\nbin.mt.plus\ncom.modosa.apkinstaller\ncom.tencent.jkchess\ncom.tencent.tmgp.pubgmhd\ncom.guoshi.httpcanary\n\n它们分别对应为 MT管理器正式版、安装狮、金铲铲之战、和平精英、HttpCanary"
    else -> null
}

private data class HookItem(val title: String, val summary: String, val key: String)

private val hookGroups = listOf(
    "安装" to listOf(
        HookItem("允许外部应用安装", "绕过 PackageInstaller 限制，允许自由安装外部应用", HookConfig.KEY_EXTERNAL_INSTALL),
        HookItem("允许 Shell 安装", "绕过系统的 Shell 安装限制，允许 ADB 和 pm install 安装应用", HookConfig.KEY_SHELL_INSTALL),
        HookItem("禁用安装器验证", "允许非特权安装器安装和更新其它应用", HookConfig.KEY_DISABLE_INSTALLER_AUTH),
        HookItem("禁用安装黑名单", "允许安装被硬编码 mZybBlacklistApp 中的包名", HookConfig.KEY_CLEAR_BLACKLIST),
    ),
    "限制" to listOf(
        HookItem("允许使用无线调试", "阻止系统强制禁用无线调试", HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING),
        HookItem("阻止卸载应用", "清空系统自动清理应用的硬编码黑名单并阻止清理卸载执行", HookConfig.KEY_BLOCK_APP_UNINSTALL),
        HookItem("阻止强制冻结应用", "解除系统强制禁用名单、禁止解冻及安装卸载时保留禁用状态的限制", HookConfig.KEY_DISABLE_FORCED_FREEZE),
        HookItem("禁用 PadMs 看门狗", "阻止系统恢复 PadMs", HookConfig.KEY_DISABLE_PADMS_WATCHDOG),
        HookItem("允许 WiFi 网页登录", "允许连接到认证型 WiFi 并正常跳转到 “登录到网络” 登录验证网页", HookConfig.KEY_CAPTIVE_PORTAL),
        HookItem("允许 USB 文件传输", "允许挂载外部 USB 设备和使用数据传输", HookConfig.KEY_ALLOW_USB),
        HookItem("解除应用详情页限制", "允许打开 WebView、 ZpReport 和 PadMs 的应用设置详情页", HookConfig.KEY_CLEAR_DETAIL_BLACK),
    ),
    "桌面与壁纸" to listOf(
        HookItem("壁纸设置支持", "解除应用设置壁纸的限制，让桌面显示系统壁纸，并启用 Android 14 锁屏动态壁纸支持。动态壁纸需系统提供壁纸选择器", HookConfig.KEY_ALLOW_WALLPAPER),
        HookItem("恢复应用抽屉", "恢复桌面上滑打开全部应用列表，并允许移除桌面应用图标。适用于 AIbangOS V7.10.0、P20 V7.13.0 和 V9.1.2", HookConfig.KEY_LAUNCHER_DRAWER),
        HookItem("恢复桌面长按菜单", "长按桌面空白处打开菜单，可添加小组件。适用于 AIbangOS V7.10.0、P20 V7.13.0 和 V9.1.2", HookConfig.KEY_LAUNCHER_LONG_PRESS),
        HookItem("恢复桌面移除小组件", "允许将桌面快捷方式和小组件拖至移除区域删除", HookConfig.KEY_LAUNCHER_SHORTCUT_REMOVAL),
        HookItem("iOS 桌面图标样式", "统一桌面、快捷方式、最近任务及卸载界面的图标样式", HookConfig.KEY_IOS_ICONS),
        HookItem("隐藏应用快捷方式角标", "隐藏桌面快捷方式右下角的来源应用图标", HookConfig.KEY_HIDE_SHORTCUT_BADGE),
        HookItem("iOS 样式图标遮罩", "修改系统全局自适应图标遮罩，需要 Android 14 及更新版本", HookConfig.KEY_IOS_SYSTEM_ICON_MASK),
    ),
    "多任务" to listOf(
        HookItem("恢复原版最近任务页面", "恢复 Quickstep 平板网格任务卡片、截图操作及原生全部清除，移除厂商标题和底部清理按钮。重启桌面后生效", HookConfig.KEY_RESTORE_OVERVIEW),
        HookItem("恢复最近任务菜单", "恢复最近任务图标菜单，并解除分屏菜单的卡片位置限制", HookConfig.KEY_RECENTS_TASK_MENU),
        HookItem("修复自由窗口", "尝试修复从最近任务切换应用时，小窗变为全屏的问题", HookConfig.KEY_FIX_FREEFORM),
    ),
    "通知与状态栏" to listOf(
        HookItem("恢复通知长按操作", "允许使用通知卡片的长按菜单", HookConfig.KEY_NOTIFICATION_LONG_PRESS),
        HookItem("恢复通知快捷回复", "修复 SystemUI 通知回复框出现后立即关闭的问题", HookConfig.KEY_NOTIFICATION_REPLY),
        HookItem("原版状态栏图标", "将电池、WLAN、蓝牙图标恢复为 AOSP 原版样式", HookConfig.KEY_AOSP_STATUS_ICONS),
        HookItem("解除通知图标数量限制", "取消普通状态栏通知图标的固定数量上限，按可用宽度显示", HookConfig.KEY_UNLIMITED_NOTIFICATION_ICONS),
        HookItem("状态栏显示日期", "仿 iPadOS 在状态栏左侧时间后显示月日与星期，如 16:40  10月17日周六", HookConfig.KEY_STATUS_BAR_DATE),
    ),
    "系统界面" to listOf(
        HookItem("恢复 Monet 颜色", "修复基于壁纸的动态配色", HookConfig.KEY_SYSTEMUI_MONET),
        HookItem("恢复录屏声音", "修复 SystemUI 录屏菜单的设备声音、麦克风及混合音源选择选项", HookConfig.KEY_RECORD_INTERNAL_AUDIO),
        HookItem("始终使用传统电源菜单", "将长按电源键与下拉面板的电源菜单改为系统传统对话框。需要系统框架和系统界面作用域", HookConfig.KEY_LEGACY_POWER_MENU),
        HookItem("阻止禁用系统导航与下拉面板", "拦截返回、主页、最近任务及下拉面板的禁用限制。需要系统框架、系统界面和桌面的作用域", HookConfig.KEY_KEEP_NAVIGATION),
    ),
    "系统行为" to listOf(
        HookItem("允许打开开发者选项", "允许打开开发者选项及其子页面，解除开发者磁贴和 WebView 实现选择限制", HookConfig.KEY_DEV_OPTIONS),
        HookItem("保留后台进程", "拦截划卡清理和厂商熄屏清理，按后台保留白名单保护应用", HookConfig.KEY_KEEP_BACKGROUND),
        HookItem("原版应用详情页设置", "恢复完整的 AOSP 原版应用信息页及应用通知设置，沿用系统控制器", HookConfig.KEY_AOSP_APP_DETAILS),
        HookItem("阻止重设默认浏览器", "拦截 SystemUI 开机时将 “学习网站” 设为默认浏览器", HookConfig.KEY_BLOCK_DEFAULT_BROWSER),
        HookItem("解除开机动画等待", "系统准备好显示桌面后立即结束开机动画，取消对原桌面的等待。适用于 Android 14", HookConfig.KEY_BOOT_ANIMATION_NO_WAIT),
        HookItem("屏蔽锁机广播", "拦截 ZpTcpService 发出的所有 login.fail 广播，以此防止云控锁机", HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL),
    ),
)

@Composable
internal fun HookPage(
    a: ComponentActivity,
    back: () -> Unit = a::finish,
    onTcpHistory: () -> Unit = { a.startActivity(Intent(a, TcpHistoryActivity::class.java)) },
    onBackgroundWhitelist: () -> Unit = { a.startActivity(Intent(a, BackgroundWhitelistActivity::class.java)) },
) {
    LaunchedEffect(a) {
        if (a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL, false) &&
            com.lijinmu.arashi.notifications.NotificationPreferences.enabled(a,
                com.lijinmu.arashi.notifications.NotificationPreferences.TCP)) {
            com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
        }
    }
    val ignoreHookRestrictions by rememberIgnoreHookRestrictions(a)
    var query by rememberSaveable { mutableStateOf("") }
    var showHookHelp by rememberSaveable { mutableStateOf(false) }
    var hookHelpKey by rememberSaveable { mutableStateOf(HookConfig.KEY_DISABLE_PADMS_WATCHDOG) }
    var showRestartScopes by rememberSaveable { mutableStateOf(false) }
    val rootAvailable = rememberRootAvailable(a)
    var stoppingScopes by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun restartScopes(restartSystemUi: Boolean) {
        showRestartScopes = false
        if (stoppingScopes || !rootAvailable) return
        stoppingScopes = true
        coroutineScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ScopedAppStopper.stop(a, restartSystemUi)
                }
                MiuixPages.showMessage(
                    a,
                    if (result.ok) "已快速重启作用域" else "重启作用域失败",
                    if (result.ok) "" else result.output,
                )
            } finally {
                stoppingScopes = false
            }
        }
    }

    val prefs = a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
    var backgroundSelected by remember {
        mutableStateOf(prefs.getStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, emptySet()).orEmpty().toSet())
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == HookConfig.KEY_KEEP_BACKGROUND_WHITELIST) {
                backgroundSelected = prefs.getStringSet(key, emptySet()).orEmpty().toSet()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var scopes by remember {
        mutableStateOf(HookScopes.Snapshot(isLsposedActive(a), false, emptySet<String>()))
    }
    LaunchedEffect(a) {
        while (true) {
            if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                scopes = withContext(Dispatchers.IO) { HookScopes.read(a) }
            }
            delay(1000)
        }
    }
    val developerMenuTitle = "注入开发者选项入口"
    val developerMenuSummary = "在系统设置的左侧菜单中添加 “开发者选项” 入口"
    val tcpHistoryTitle = "TCP 拦截记录"
    val tcpHistorySummary = "查看触发时间、错误码、响应状态和调用详情"
    val backgroundListTitle = "后台保留白名单"
    val backgroundListSummary = if (backgroundSelected.isEmpty()) "划卡及厂商熄屏清理时保护所有应用"
        else "划卡及厂商熄屏清理时只保护已选择的 ${backgroundSelected.size} 个应用"
    val searchQuery = query.trim()
    val visibleGroups = hookGroups.mapNotNull { (name, entries) ->
        val matching = entries.filter { entry ->
            val relatedText = when (entry.key) {
                HookConfig.KEY_DEV_OPTIONS -> developerMenuTitle + " " + developerMenuSummary
                HookConfig.KEY_KEEP_BACKGROUND -> backgroundListTitle + " " + backgroundListSummary
                HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL -> tcpHistoryTitle + " " + tcpHistorySummary
                else -> ""
            }
            searchQuery.isEmpty() || name.contains(searchQuery, ignoreCase = true) ||
                entry.title.contains(searchQuery, ignoreCase = true) ||
                entry.summary.contains(searchQuery, ignoreCase = true) ||
                relatedText.contains(searchQuery, ignoreCase = true)
        }
        if (matching.isEmpty()) null else name to matching
    }
    val listState = rememberLazyListState()
    var lastSearch by rememberSaveable { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (lastSearch != searchQuery) listState.scrollToItem(0)
        lastSearch = searchQuery
    }
    ListPage("Hook 设置", back,
        snackbarHost = { SnackbarHost(snackbar) },
        overlay = {
            OverlayDialog(
                show = showRestartScopes && rootAvailable,
                title = "重启作用域应用",
                summary = "将会立即杀死作用域应用的后台进程，包括设置、桌面等。同时会杀死 SystemUI，短暂黑屏几秒钟是正常现象。相应进程会自动恢复，你的后台应用不会受影响",
                onDismissRequest = { showRestartScopes = false },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        "不重启 SystemUI",
                        { restartScopes(false) },
                        Modifier.weight(1f),
                    )
                    TextButton(
                        "确定",
                        { restartScopes(true) },
                        Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
            OverlayDialog(
                show = showHookHelp,
                summary = hookDescription(hookHelpKey),
                onDismissRequest = { showHookHelp = false },
            ) {
                TextButton(
                    "知道了",
                    { showHookHelp = false },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
        actions = {
            if (rootAvailable) {
                IconButton(
                    onClick = { if (!stoppingScopes) showRestartScopes = true },
                    modifier = Modifier.semantics { contentDescription = "快速重启作用域" },
                ) {
                    Icon(
                        imageVector = MiuixIcons.Refresh,
                        contentDescription = "快速重启作用域",
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        },
    ) { padding ->
        ReadingPane(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                AppSearchBar(query, { query = it }, "搜索名称、说明或分类")
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(SectionGap),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                ) {
                    if (searchQuery.isEmpty()) {
                        item(key = "intro") {
                            IntroCard("首次使用请启用模块、勾选推荐作用域并重启系统。修改作用域后，请重启对应应用。部分修改需要重启系统。")
                        }
                    }
                    if (visibleGroups.isEmpty()) item { EmptyState("没有匹配的 Hook 功能") }
                    visibleGroups.forEach { (name, entries) ->
                        item(key = name) {
                            Group(name, "${entries.size} 项") {
                                entries.forEach { entry ->
                                    key(entry.key) {
                                        val available = ignoreHookRestrictions || scopes.isAvailable(entry.key)
                                        var checked by remember(entry.key, ignoreHookRestrictions) {
                                            mutableStateOf(
                                                HookConfig.isEnabled(prefs.all, entry.key, ignoreHookRestrictions),
                                            )
                                        }
                                        DisposableEffect(prefs, entry.key, ignoreHookRestrictions) {
                                            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                                                if (key == entry.key) {
                                                    a.runOnUiThread {
                                                        checked = HookConfig.isEnabled(prefs.all, entry.key, ignoreHookRestrictions)
                                                    }
                                                }
                                            }
                                            prefs.registerOnSharedPreferenceChangeListener(listener)
                                            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                                        }
                                        fun saveHook(enabled: Boolean) {
                                            checked = enabled
                                            prefs.edit().putBoolean(entry.key, enabled).apply()
                                            val effectMessage = when (entry.key) {
                                                HookConfig.KEY_NOTIFICATION_LONG_PRESS,
                                                HookConfig.KEY_SYSTEMUI_MONET,
                                                HookConfig.KEY_AOSP_STATUS_ICONS -> "重启 SystemUI 后生效"
                                                HookConfig.KEY_DISABLE_FORCED_FREEZE,
                                                HookConfig.KEY_DISABLE_PADMS_WATCHDOG,
                                                HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING,
                                                HookConfig.KEY_BLOCK_APP_UNINSTALL,
                                                HookConfig.KEY_BOOT_ANIMATION_NO_WAIT,
                                                HookConfig.KEY_CLEAR_BLACKLIST -> "重启系统后生效"
                                                HookConfig.KEY_STATUS_BAR_DATE -> "下一次时钟刷新后生效"
                                                HookConfig.KEY_ALLOW_WALLPAPER -> "重启系统后生效"
                                                HookConfig.KEY_FIX_FREEFORM -> "重启系统后生效"
                                                HookConfig.KEY_LAUNCHER_DRAWER,
                                                HookConfig.KEY_RESTORE_OVERVIEW, HookConfig.KEY_RECENTS_TASK_MENU -> "重启桌面后生效"
                                                HookConfig.KEY_IOS_ICONS -> "设置已保存，请重启桌面刷新图标"
                                                HookConfig.KEY_IOS_SYSTEM_ICON_MASK -> "系统遮罩已请求更新，部分系统图标需重启设备"
                                                else -> null
                                            }
                                            if (effectMessage != null && available) {
                                                coroutineScope.launch {
                                                    snackbar.newestSnackbarData()?.dismiss()
                                                    snackbar.showSnackbar(effectMessage)
                                                }
                                            }
                                            if (entry.key == HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL && enabled &&
                                                com.lijinmu.arashi.notifications.NotificationPreferences.enabled(a, com.lijinmu.arashi.notifications.NotificationPreferences.TCP)) {
                                                com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
                                            }

                                        }
                                        val hasHelp = hookDescription(entry.key) != null
                                        Box(if (hasHelp) Modifier.hookHelpLongPress {
                                            hookHelpKey = entry.key
                                            showHookHelp = true
                                        } else Modifier) {
                                            SwitchPreference(
                                                endActions = {
                                                    if (hasHelp) {
                                                        IconButton(onClick = {
                                                            hookHelpKey = entry.key
                                                            showHookHelp = true
                                                        }) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.HelpOutline,
                                                                contentDescription = "查看${entry.title}说明",
                                                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                        }
                                                    }
                                                },
                                                checked = available && checked,
                                                onCheckedChange = { enabled ->
                                                    if (available) saveHook(enabled)
                                                },
                                                title = entry.title,
                                                summary = entry.summary,
                                                enabled = available,
                                            )
                                            if (!available && !hasHelp) {
                                                Box(
                                                    Modifier.matchParentSize()
                                                        .semantics { contentDescription = entry.title + "，不可用，点击查看原因" }
                                                        .clickable {
                                                            coroutineScope.launch {
                                                                snackbar.newestSnackbarData()?.dismiss()
                                                                snackbar.showSnackbar(scopes.unavailableReason(entry.key))
                                                            }
                                                        },
                                                )
                                            }
                                        }
                                        if (entry.key == HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL) {
                                            ArrowPreference(
                                                title = tcpHistoryTitle,
                                                summary = tcpHistorySummary,
                                                onClick = onTcpHistory,
                                            )
                                        }
                                        if (entry.key == HookConfig.KEY_DEV_OPTIONS) {
                                            var injectDeveloperMenu by remember {
                                                mutableStateOf(
                                                    prefs.getBoolean(
                                                        HookConfig.KEY_DEV_OPTIONS_MENU,
                                                        HookConfig.defaultEnabled(HookConfig.KEY_DEV_OPTIONS_MENU),
                                                    ),
                                                )
                                            }
                                            DisposableEffect(prefs) {
                                                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                                                    if (key == HookConfig.KEY_DEV_OPTIONS_MENU) {
                                                        injectDeveloperMenu = prefs.getBoolean(
                                                            HookConfig.KEY_DEV_OPTIONS_MENU,
                                                            HookConfig.defaultEnabled(HookConfig.KEY_DEV_OPTIONS_MENU),
                                                        )
                                                    }
                                                }
                                                prefs.registerOnSharedPreferenceChangeListener(listener)
                                                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                                            }
                                            AnimatedVisibility(
                                                visible = available && checked,
                                                enter = expandVertically(
                                                    animationSpec = tween(250, easing = FastOutSlowInEasing),
                                                    expandFrom = Alignment.Top,
                                                ) + fadeIn(animationSpec = tween(200)),
                                                exit = shrinkVertically(
                                                    animationSpec = tween(250, easing = FastOutSlowInEasing),
                                                    shrinkTowards = Alignment.Top,
                                                ) + fadeOut(animationSpec = tween(150)),
                                            ) {
                                                SwitchPreference(
                                                    checked = available && injectDeveloperMenu,
                                                    onCheckedChange = {
                                                        if (available) {
                                                            injectDeveloperMenu = it
                                                            prefs.edit().putBoolean(HookConfig.KEY_DEV_OPTIONS_MENU, it).apply()
                                                        }
                                                    },
                                                    title = developerMenuTitle,
                                                    summary = developerMenuSummary,
                                                    enabled = available,
                                                )
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = entry.key == HookConfig.KEY_KEEP_BACKGROUND && available && checked,
                                            enter = expandVertically(
                                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                                expandFrom = Alignment.Top,
                                            ) + fadeIn(animationSpec = tween(200)),
                                            exit = shrinkVertically(
                                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                                shrinkTowards = Alignment.Top,
                                            ) + fadeOut(animationSpec = tween(150)),
                                        ) {
                                            ArrowPreference(
                                                title = backgroundListTitle,
                                                summary = backgroundListSummary,
                                                onClick = {
                                                    onBackgroundWhitelist()
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (visibleGroups.isNotEmpty()) item { InfoCard("修改后自动保存") }
                }
            }
        }
        MiuixPages.MessageDialog(a)
    }
}
