package com.lijinmu.arashi.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import com.lijinmu.arashi.settings.BackgroundWhitelistActivity
import com.lijinmu.arashi.tcp.TcpHistoryActivity
import com.lijinmu.arashi.tools.ScopedAppStopper
import com.lijinmu.arashi.wallpaper.LiveWallpaperPickerPolicy
import com.lijinmu.arashi.xposed.HookConfig
import com.lijinmu.arashi.xposed.HookScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Help
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Settings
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
    HookConfig.KEY_DEV_OPTIONS -> "解除系统设置的特殊页面限制。开启后会放行所有被 ZybSecurityPolicy 拦截的外部设置页面，并同时解除其关联的功能限制。\n\n包括但不限于：\n\n• 开发者选项及其子页面\n• 无障碍设置及其子页面\n• WebView 实现选择\n• VPN 设置\n• 从存储安装 CA 证书\n• 代理设置\n\n系统新增同类受限页面时，也会自动包含在内。"
    HookConfig.KEY_DISABLE_PADMS_WATCHDOG -> "禁止系统重新拉起、恢复 PadMs (com.zuoyebang.padms)，该看门狗机制最早于 V7.14.0 出现，用于解决杀 PadMs 后复活诈尸。该 Hook 与拦截 PadMs 行为无关，仅阻止系统强制干预 PadMs，所以你仍然需要自行处理 PadMs"
    HookConfig.KEY_DISABLE_INSTALLER_AUTH -> "特权安装者的定义是安装方为系统应用，或UID1000、UID0，UID2000 需要构建类型为非 user 的系统才能判定为特权安装者；无特权的安装者仅允许更新自身。(终止安装: Non-privileged caller can only self-update)；即便被判定为特权安装者，系统还会再查一遍安装者包名。安装者包名为null时 (空字符串\"\"与\"null\"有区别)，或安装者是系统应用会通过检查。如果根据安装来源包名找不到对应应用或不为系统应用，则该检查系统不予通过。(终止安装: Installer package not authorized)\n\n如果遇到上述错误，可尝试打开该 Hook 以禁用验证"
    HookConfig.KEY_DISABLE_FORCED_FREEZE -> "禁止系统框架 (system_server) 强制冻结应用。系统框架会尝试冻结黑名单应用，并且拒绝解冻它们，冻结状态不会随卸载后解除。该冻结与 PadMs 是有区别的，PadMs 在新版本中也会冻结应用，两者不能混为一谈。该 Hook 不会干预其它冻结"
    HookConfig.KEY_CLEAR_BLACKLIST -> "系统框架无条件禁止以下包名安装，名单因系统版本而异。系统框架仅作包名检查，如果更换包名，不绕过该限制同样也可以安装\n\nbin.mt.plus\ncom.modosa.apkinstaller\ncom.tencent.jkchess\ncom.tencent.tmgp.pubgmhd\ncom.guoshi.httpcanary\n\n它们分别对应为 MT管理器正式版、安装狮、金铲铲之战、和平精英、HttpCanary"
    HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER -> "高版本系统中作业帮移除了 LiveWallpaperPicker，导致动态壁纸无法正常设置。如果壁纸引擎提示「您的设备无法应用壁纸，可能不支持 Android 动态壁纸。」时，可以尝试打开这个功能，建议同时打开「壁纸设置支持」。"
    else -> null
}

private data class HookItem(val title: String, val summary: String, val key: String)

private data class HookCategory(
    // Keep the existing title as a stable saved navigation key, not the displayed app label.
    val title: String,
    val icon: ImageVector,
    val entries: List<HookItem>,
    val packages: List<String> = emptyList(),
)

private data class HookCategoryAppearance(val label: String, val icon: Drawable?, val packageName: String?)

private fun hookCategoryAppearance(
    manager: PackageManager,
    group: HookCategory,
    locale: java.util.Locale,
    homePackage: String?,
): HookCategoryAppearance {
    // Prefer the launcher matching the OS generation when both packages exist.
    val preferredLauncher = if (group.packages.size > 1) when (android.os.Build.VERSION.SDK_INT) {
        31, 32 -> "com.android.launcher3" // Android 12 / 12L
        34 -> "com.zuoyebang.iot.pad.launcher14" // Android 14
        else -> null
    } else null
    val candidates = (listOfNotNull(preferredLauncher, homePackage) + group.packages)
        .filter { it in group.packages }.distinct()
    val app = candidates.firstNotNullOfOrNull { pkg ->
        runCatching { manager.getApplicationInfo(pkg, 0) }.getOrNull()
    }
    val label = app?.let {
        runCatching { it.loadLabel(manager).toString().trim() }.getOrNull()
            ?.takeIf { value -> value.isNotBlank() && value != it.packageName }
    }
    val displayLabel = if (group.packages == listOf("android")) {
        "系统框架"
    } else if (group.packages == listOf("com.android.settings")) {
        // Disambiguate the system app from Arashi's own settings.
        when (locale.language) {
            "zh" -> if (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO"))
                "系統設定" else "系统设置"
            "en" -> "System Settings"
            "ja" -> "システム設定"
            else -> label?.let { "$it (Android)" } ?: "System Settings"
        }
    } else label ?: group.title
    val icon = app?.let {
        runCatching { it.loadIcon(manager) }.getOrNull()
    } ?: if (group.packages.isNotEmpty() && group.packages != listOf("android")) {
        runCatching { manager.getApplicationIcon("com.android.shell") }.getOrNull()
    } else null
    val subtitlePackage = when {
        group.packages.isEmpty() || group.packages == listOf("android") -> null
        app != null -> app.packageName
        preferredLauncher != null -> preferredLauncher
        group.packages.size > 1 -> group.packages.firstOrNull()
        else -> group.packages.firstOrNull()
    }
    return HookCategoryAppearance(displayLabel, icon, subtitlePackage)
}

// An adaptive icon uses the same device mask as the installed application icons.
// The three dots stay inside the central safe area of the foreground layer.
private fun otherCategoryIcon(dark: Boolean, layerSize: Int): Drawable {
    val foreground = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) android.graphics.Color.WHITE else android.graphics.Color.BLACK
        }

        // Without an intrinsic size, AdaptiveIconDrawable can report 0x0 to ImageView.
        override fun getIntrinsicWidth(): Int = layerSize
        override fun getIntrinsicHeight(): Int = layerSize

        override fun draw(canvas: Canvas) {
            val unit = minOf(bounds.width(), bounds.height()).toFloat()
            val centerX = bounds.exactCenterX()
            val centerY = bounds.exactCenterY()
            for (index in -1..1) {
                canvas.drawCircle(centerX + index * unit * 0.11f, centerY, unit * 0.031f, paint)
            }
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Suppress("DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
    val background = ColorDrawable(if (dark) 0xFF424242.toInt() else 0xFFE0E0E0.toInt())
    return AdaptiveIconDrawable(background, foreground)
}

@Composable
private fun HookCategoryLink(group: HookCategory, appearance: HookCategoryAppearance, onClick: () -> Unit) {
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.4f
    val icon = appearance.icon ?: if (group.packages.isEmpty()) {
        val layerSize = with(LocalDensity.current) { 108.dp.roundToPx() }.coerceAtLeast(1)
        remember(dark, layerSize) { otherCategoryIcon(dark, layerSize) }
    } else null
    ArrowPreference(
        title = appearance.label,
        summary = appearance.packageName,
        startAction = {
            if (icon != null) {
                AndroidView(
                    factory = { context ->
                        ImageView(context).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }
                    },
                    update = { it.setImageDrawable(icon) },
                    modifier = Modifier.padding(end = 14.dp).size(40.dp)
                        .then(if (group.packages == listOf("android")) Modifier
                            else Modifier.clip(RoundedCornerShape(22))),
                )
            } else {
                MonochromePreferenceIcon(group.icon)
            }
        },
        onClick = onClick,
    )
}

// Each switch appears once, under its primary application. Shared scopes are described below.
private val hookGroups = listOf(
    HookCategory("系统框架", MiuixIcons.Layers, listOf(
        HookItem("允许命令行安装应用", "绕过系统的 Shell 指令安装限制，允许 ADB 和 pm install 安装应用", HookConfig.KEY_SHELL_INSTALL),
        HookItem("禁用安装器验证", "允许非特权安装器安装和更新其它应用", HookConfig.KEY_DISABLE_INSTALLER_AUTH),
        HookItem("禁用安装黑名单", "允许安装被硬编码 mZybBlacklistApp 中的包名", HookConfig.KEY_CLEAR_BLACKLIST),
        HookItem("允许使用无线调试", "阻止系统强制禁用无线调试", HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING),
        HookItem("阻止卸载应用", "清空系统自动清理应用的硬编码黑名单并阻止清理卸载执行", HookConfig.KEY_BLOCK_APP_UNINSTALL),
        HookItem("阻止强制冻结应用", "解除系统强制禁用名单、禁止解冻及安装卸载时保留禁用状态的限制", HookConfig.KEY_DISABLE_FORCED_FREEZE),
        HookItem("禁用 PadMs 看门狗", "阻止系统恢复 PadMs", HookConfig.KEY_DISABLE_PADMS_WATCHDOG),
        HookItem("允许 USB 文件传输", "允许挂载外部 USB 设备和使用数据传输", HookConfig.KEY_ALLOW_USB),
        HookItem("修复自由窗口", "尝试修复从最近任务切换应用时，小窗变为全屏的问题", HookConfig.KEY_FIX_FREEFORM),
        HookItem("保留后台进程", "拦截划卡清理和厂商熄屏清理，按后台保留白名单保护应用", HookConfig.KEY_KEEP_BACKGROUND),
        HookItem("解除开机动画等待", "系统准备好显示桌面后立即结束开机动画，取消对原桌面的等待。适用于 Android 14", HookConfig.KEY_BOOT_ANIMATION_NO_WAIT),
    ), packages = listOf("android")),
    HookCategory("软件包安装程序", MiuixIcons.GridView, listOf(
        HookItem("允许安装应用", "解除全新安装的厂商限制", HookConfig.KEY_PACKAGE_INSTALL),
        HookItem("允许更新应用", "解除已安装应用的厂商更新来源限制", HookConfig.KEY_PACKAGE_UPDATE),
        HookItem("修复安装错误提示", "恢复解析失败和 APK 无效时的错误文案", HookConfig.KEY_PACKAGE_INSTALLER_ERROR_TEXT),
    ), packages = listOf("com.android.packageinstaller")),
    HookCategory("设置", MiuixIcons.Settings, listOf(
        HookItem("允许打开受限页面", "允许直接打开无障碍、开发者选项、VPN、证书、代理等受限页面", HookConfig.KEY_DEV_OPTIONS),
        HookItem("注入开发者选项入口", "在系统设置左侧添加「开发者选项」入口", HookConfig.KEY_DEV_OPTIONS_MENU),
        HookItem("移除用户手册", "隐藏系统设置侧边栏的「用户手册」入口", HookConfig.KEY_HIDE_SETTINGS_USER_MANUAL),
        HookItem("移除问题反馈", "隐藏系统设置侧边栏的「问题反馈」入口", HookConfig.KEY_HIDE_SETTINGS_FEEDBACK),
        HookItem("原版应用详情页设置", "恢复完整的 AOSP 原版应用信息页及应用通知设置，沿用系统控制器", HookConfig.KEY_AOSP_APP_DETAILS),
    ), packages = listOf("com.android.settings")),
    HookCategory("系统界面", MiuixIcons.GridView, listOf(
        HookItem("恢复通知长按操作", "允许使用通知卡片的长按菜单", HookConfig.KEY_NOTIFICATION_LONG_PRESS),
        HookItem("恢复通知快捷回复", "修复 SystemUI 通知回复框出现后立即关闭的问题", HookConfig.KEY_NOTIFICATION_REPLY),
        HookItem("解除通知图标数量限制", "取消普通状态栏通知图标的固定数量上限，按可用宽度显示", HookConfig.KEY_UNLIMITED_NOTIFICATION_ICONS),
        HookItem("恢复 Monet 颜色", "修复基于壁纸的动态配色", HookConfig.KEY_SYSTEMUI_MONET),
        HookItem("恢复录屏声音", "修复 SystemUI 录屏菜单的设备声音、麦克风及混合音源选择选项", HookConfig.KEY_RECORD_INTERNAL_AUDIO),
        HookItem("始终使用传统电源菜单", "将长按电源键与下拉面板的电源菜单改为系统传统对话框。需要系统框架和系统界面作用域", HookConfig.KEY_LEGACY_POWER_MENU),
        HookItem("阻止重设默认浏览器", "拦截 SystemUI 开机时将 “学习网站” 设为默认浏览器", HookConfig.KEY_BLOCK_DEFAULT_BROWSER),
    ), packages = listOf("com.android.systemui")),
    HookCategory("桌面", MiuixIcons.Home, listOf(
        HookItem("恢复应用抽屉", "恢复桌面上滑打开全部应用列表，并允许移除桌面应用图标。适用于 AIbangOS V7.10.0、P20 V7.13.0 和 V9.1.2", HookConfig.KEY_LAUNCHER_DRAWER),
        HookItem("恢复桌面空白长按", "长按桌面空白处打开菜单，可添加小组件。适用于 AIbangOS V7.10.0、P20 V7.13.0 和 V9.1.2", HookConfig.KEY_LAUNCHER_LONG_PRESS),
        HookItem("恢复应用图标长按菜单", "长按主屏或底栏的应用图标打开菜单，按住继续滑动可拖拽图标", HookConfig.KEY_LAUNCHER_ICON_MENU),
        HookItem("恢复桌面移除操作", "允许将桌面快捷方式和小组件拖至移除区域删除", HookConfig.KEY_LAUNCHER_SHORTCUT_REMOVAL),
        HookItem("桌面通知数字角标", "在应用和文件夹的通知圆点中显示数量", HookConfig.KEY_LAUNCHER_NOTIFICATION_COUNT),
        HookItem("桌面图标大小", "调整主屏、底栏和文件夹的图标大小，重启桌面后生效", HookConfig.KEY_LAUNCHER_ICON_SIZE),
        HookItem("恢复系统图标遮罩", "移除桌面自定义图标裁剪，使普通应用图标跟随系统遮罩。重启桌面后生效", HookConfig.KEY_RESTORE_SYSTEM_ICON_MASK),
        HookItem("恢复原版最近任务页面", "恢复 Quickstep 平板网格任务卡片、截图操作及原生全部清除，移除厂商标题和底部清理按钮。重启桌面后生效", HookConfig.KEY_RESTORE_OVERVIEW),
        HookItem("恢复最近任务菜单", "恢复最近任务图标菜单，并解除分屏菜单的卡片位置限制", HookConfig.KEY_RECENTS_TASK_MENU),
    ), packages = listOf("com.zuoyebang.iot.pad.launcher14", "com.android.launcher3")),
    HookCategory("其它", MiuixIcons.More, listOf(
        HookItem("TCP 拦截", "拦截 ZpTcpService 发出的所有 login.fail 广播，以此防止云控锁机", HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL),
        HookItem("登录到网络", "允许连接到认证型 WiFi 并正常跳转到 “登录到网络” 登录验证网页", HookConfig.KEY_CAPTIVE_PORTAL),
        HookItem("阻止禁用下拉面板和导航栏", "拦截返回、主页、最近任务及下拉面板的禁用限制。需要系统框架、系统界面和桌面的作用域", HookConfig.KEY_KEEP_NAVIGATION),
        HookItem("解除应用详情页限制", "允许打开 WebView、 ZpReport 和 PadMs 的应用设置详情页", HookConfig.KEY_CLEAR_DETAIL_BLACK),
        HookItem("iOS 样式图标遮罩", "修改系统全局自适应图标遮罩，需要 Android 14 及更新版本", HookConfig.KEY_IOS_SYSTEM_ICON_MASK),
        HookItem("壁纸设置支持", "解除应用设置壁纸的限制，让桌面显示系统壁纸，并启用 Android 14 锁屏动态壁纸支持。动态壁纸需可用的壁纸选择器", HookConfig.KEY_ALLOW_WALLPAPER),
        HookItem("接管系统 LiveWallpaperPicker", "仅在没有可用的动态壁纸选择器时，补齐应用调用系统壁纸服务的入口", HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER),
        HookItem("状态栏显示日期", "仿 iPadOS 在状态栏左侧时间后显示月日与星期，如 16:40  10月17日周六", HookConfig.KEY_STATUS_BAR_DATE),
        HookItem("原版状态栏图标", "将电池、WLAN、蓝牙图标恢复为 AOSP 原版样式", HookConfig.KEY_AOSP_STATUS_ICONS),
    )),
)

@Composable
internal fun HookPage(
    a: ComponentActivity,
    back: () -> Unit = a::finish,
    onTcpHistory: () -> Unit = { a.startActivity(Intent(a, TcpHistoryActivity::class.java)) },
    onBackgroundWhitelist: () -> Unit = { a.startActivity(Intent(a, BackgroundWhitelistActivity::class.java)) },
    categoryKey: String? = null,
    onCategory: ((String) -> Unit)? = null,
    searchPage: Boolean = false,
    onSearch: (() -> Unit)? = null,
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
    var featureNotice by rememberSaveable { mutableStateOf<FeatureNotice?>(null) }
    var hookHelpKey by rememberSaveable { mutableStateOf(HookConfig.KEY_DISABLE_PADMS_WATCHDOG) }
    val rootAvailable = rememberRootAvailable(a)
    val coroutineScope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val prefs = a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
    var hookValues by remember(prefs) { mutableStateOf(prefs.all) }
    var backgroundSelected by remember {
        mutableStateOf(prefs.getStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, emptySet()).orEmpty().toSet())
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            hookValues = prefs.all
            if (key == HookConfig.KEY_KEEP_BACKGROUND_WHITELIST) {
                backgroundSelected = prefs.getStringSet(key, emptySet()).orEmpty().toSet()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var scopes by remember {
        mutableStateOf(HookScopes.Snapshot(a, isLsposedActive(a), false, emptySet<String>()))
    }
    var nativePicker by remember { mutableStateOf(LiveWallpaperPickerPolicy.NativePicker.UNKNOWN) }
    LaunchedEffect(a) {
        while (true) {
            if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                scopes = withContext(Dispatchers.IO) { HookScopes.read(a) }
                nativePicker = withContext(Dispatchers.IO) { LiveWallpaperPickerPolicy.syncRegistration(a) }
            }
            delay(1000)
        }
    }
    val tcpHistoryTitle = "TCP 拦截记录"
    val tcpHistorySummary = "查看触发时间、错误码、响应状态和调用详情"
    val backgroundListTitle = "后台保留白名单"
    val backgroundListSummary = if (backgroundSelected.isEmpty()) "划卡及厂商熄屏清理时保护所有应用"
        else "划卡及厂商熄屏清理时只保护已选择的 ${backgroundSelected.size} 个应用"
    val localCategory = rememberSaveable { mutableStateOf<String?>(null) }
    val currentCategory = localCategory
    var selectedCategory by currentCategory
    // Clear any search when the navigation layer dismisses a category.
    LaunchedEffect(selectedCategory) {
        if (selectedCategory == null) query = ""
    }
    fun closeCategory() {
        selectedCategory = null
        query = ""
    }
    BackHandler(enabled = selectedCategory != null) { closeCategory() }
    val searchQuery = query.trim()
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val appearances = remember(a, configuration.locales.toLanguageTags(), configuration.densityDpi, configuration.uiMode) {
        val manager = a.packageManager
        val homePackage = runCatching {
            manager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()
        hookGroups.associateWith { hookCategoryAppearance(manager, it, locale, homePackage) }
    }
    val category = hookGroups.find { it.title == (categoryKey ?: selectedCategory) }
    val restartTarget = if (searchPage) null else category?.let {
        if (it.packages == listOf("android")) "android"
        else appearances.getValue(it).packageName
    }
    val restartLabel = category?.let { appearances.getValue(it).label }.orEmpty()
    val restartSystem = restartTarget == "android"
    val restartTitle = if (restartSystem) "软重启系统" else "重启$restartLabel"
    var showRestartScope by rememberSaveable(restartTarget) { mutableStateOf(false) }
    var restartingScope by remember { mutableStateOf<String?>(null) }

    fun restartScope() {
        val target = restartTarget ?: return
        showRestartScope = false
        if (restartingScope != null || !rootAvailable) return
        restartingScope = restartTitle
        coroutineScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ScopedAppStopper.stop(a, target)
                }
                if (result.ok) {
                    MiuixPages.showMessage(a, if (restartSystem) "已请求软重启系统" else "已重启$restartLabel")
                } else {
                    MiuixPages.showMessage(a, "${restartTitle}失败", result.output)
                }
            } finally {
                restartingScope = null
            }
        }
    }
    val visibleGroups = hookGroups.filter { category == null || it.title == category.title }
        .mapNotNull { group ->
            val matching = group.entries.filter { entry ->
                val relatedText = when (entry.key) {
                    HookConfig.KEY_KEEP_BACKGROUND -> backgroundListTitle + " " + backgroundListSummary
                    HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL -> tcpHistoryTitle + " " + tcpHistorySummary
                    else -> ""
                }
                searchQuery.isEmpty() || group.title.contains(searchQuery, ignoreCase = true) ||
                    appearances.getValue(group).label.contains(searchQuery, ignoreCase = true) ||
                    entry.title.contains(searchQuery, ignoreCase = true) ||
                    entry.summary.contains(searchQuery, ignoreCase = true) ||
                    relatedText.contains(searchQuery, ignoreCase = true)
            }
            if (matching.isEmpty()) null else group to matching
        }

    fun isAvailable(entry: HookItem) =
        (entry.key != HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER ||
            nativePicker == LiveWallpaperPickerPolicy.NativePicker.MISSING) &&
            (ignoreHookRestrictions || scopes.isAvailable(entry.key))
    fun unavailableReason(entry: HookItem): String =
        if (entry.key == HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER &&
            nativePicker != LiveWallpaperPickerPolicy.NativePicker.MISSING) {
            if (nativePicker == LiveWallpaperPickerPolicy.NativePicker.AVAILABLE) "系统已有动态壁纸选择器"
            else "暂时无法确认系统动态壁纸选择器状态"
        } else scopes.unavailableReason(entry.key)
    fun isChecked(entry: HookItem) =
        isAvailable(entry) && HookConfig.isEnabled(hookValues, entry.key, ignoreHookRestrictions)

    val renderEntry: @Composable ColumnScope.(HookItem) -> Unit = render@{ entry ->
        val available = isAvailable(entry)
        val checked = isChecked(entry)
        fun saveHook(enabled: Boolean) {
            prefs.edit().putBoolean(entry.key, enabled).apply()
            if (entry.key == HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER) {
                coroutineScope.launch {
                    nativePicker = withContext(Dispatchers.IO) { LiveWallpaperPickerPolicy.syncRegistration(a) }
                }
            }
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
                HookConfig.KEY_RESTORE_SYSTEM_ICON_MASK -> "设置已保存，请重启桌面刷新图标"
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
        if (entry.key == HookConfig.KEY_LAUNCHER_ICON_SIZE) {
            val sizes = listOf("小", "中", "默认")
            fun readSize(values: Map<String, *>): Int = when {
                !HookConfig.isEnabled(values, entry.key) -> sizes.lastIndex
                HookConfig.isEnabled(values, HookConfig.KEY_LAUNCHER_ICON_SIZE_SMALL) -> 0
                else -> 1
            }
            val size = readSize(hookValues)
            Column {
                BasicComponent(
                    title = entry.title,
                    summary = if (available) null else scopes.unavailableReason(entry.key),
                    enabled = available,
                )
                Slider(
                    value = size.toFloat(),
                    onValueChange = { value ->
                        val index = kotlin.math.round(value).toInt().coerceIn(sizes.indices)
                        if (available && index != readSize(prefs.all)) {
                            prefs.edit()
                                .putBoolean(entry.key, index != sizes.lastIndex)
                                .putBoolean(HookConfig.KEY_LAUNCHER_ICON_SIZE_SMALL, index == 0)
                                .apply()
                            coroutineScope.launch {
                                snackbar.newestSnackbarData()?.dismiss()
                                snackbar.showSnackbar("重启桌面后生效")
                            }
                        }
                    },
                    enabled = available,
                    valueRange = 0f..sizes.lastIndex.toFloat(),
                    steps = sizes.size - 2,
                    showKeyPoints = true,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 16.dp)
                        .semantics { contentDescription = "${entry.title}，${sizes[size]}" },
                )
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 16.dp),
                ) {
                    sizes.forEachIndexed { index, label ->
                        Text(
                            text = label,
                            modifier = Modifier.align(when (index) {
                                0 -> Alignment.CenterStart
                                sizes.lastIndex -> Alignment.CenterEnd
                                else -> Alignment.Center
                            }),
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (available) MiuixTheme.colorScheme.onSurfaceVariantSummary
                                else MiuixTheme.colorScheme.disabledOnSurface,
                        )
                    }
                }
            }
            return@render
        }
        val hasHelp = hookDescription(entry.key) != null
        val showHelp = {
            hookHelpKey = entry.key
            showHookHelp = true
        }
        val onCheckedChange: (Boolean) -> Unit = { enabled ->
            if (available) {
                saveHook(enabled)
                if (enabled) {
                    val notice = when (entry.key) {
                        HookConfig.KEY_DEV_OPTIONS -> FeatureNotice.RESTRICTED_SETTINGS
                        HookConfig.KEY_FIX_FREEFORM -> FeatureNotice.FREEFORM
                        HookConfig.KEY_LAUNCHER_NOTIFICATION_COUNT -> FeatureNotice.NOTIFICATION_DOTS
                        else -> null
                    }
                    featureNotice = notice?.takeUnless { it.isSuppressed(a) }
                }
            }
        }
        val summary = if (entry.key == HookConfig.KEY_TAKEOVER_LIVE_WALLPAPER_PICKER) {
            if (available) entry.summary else unavailableReason(entry)
        } else null
        Box(if (hasHelp) Modifier.hookHelpLongPress(showHelp) else Modifier) {
            if (hasHelp) {
                BasicComponent(
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    endActions = {
                        Switch(
                            checked = checked,
                            onCheckedChange = onCheckedChange,
                            enabled = available,
                        )
                    },
                    onClick = { onCheckedChange(!checked) },
                    role = Role.Switch,
                    enabled = available,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = entry.title,
                            modifier = Modifier.weight(1f, fill = false),
                            fontSize = MiuixTheme.textStyles.headline1.fontSize,
                            fontWeight = FontWeight.Medium,
                            color = if (available) MiuixTheme.colorScheme.onBackground
                                else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
                        )
                        IconButton(onClick = showHelp) {
                            Icon(
                                imageVector = MiuixIcons.Help,
                                contentDescription = "查看${entry.title}说明",
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (summary != null) {
                        Text(
                            text = summary,
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = if (available) MiuixTheme.colorScheme.onSurfaceVariantSummary
                                else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
                        )
                    }
                }
            } else {
                SwitchPreference(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    title = entry.title,
                    summary = summary,
                    enabled = available,
                )
            }
            if (!available && !hasHelp) {
                Box(
                    Modifier.matchParentSize()
                        .semantics { contentDescription = entry.title + "，不可用，点击查看原因" }
                        .clickable {
                            coroutineScope.launch {
                                snackbar.newestSnackbarData()?.dismiss()
                                snackbar.showSnackbar(unavailableReason(entry))
                            }
                        },
                )
            }
        }
        if (entry.key == HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL) {
            ArrowPreference(
                title = tcpHistoryTitle,
                summary = null,
                onClick = onTcpHistory,
            )
        }
        AnimatedVisibility(
            visible = entry.key == HookConfig.KEY_KEEP_BACKGROUND && checked,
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

    val listState = rememberSearchListState((selectedCategory ?: "") + ":" + searchQuery)
    ListPage(if (searchPage) "搜索 Hook" else category?.let { appearances.getValue(it).label } ?: "Hook 设置", { if (categoryKey == null && selectedCategory != null) closeCategory() else back() },
        snackbarHost = { SnackbarHost(snackbar) },
        overlay = {
            FeatureNoticeDialog(a, featureNotice) { featureNotice = null }
            OverlayDialog(
                show = showRestartScope && rootAvailable && restartTarget != null,
                title = restartTitle,
                summary = if (restartSystem) "将软重启 Android 系统，当前运行的应用会被关闭。请先保存未完成的工作"
                    else "将结束${restartLabel}的进程，使其下次启动时重新加载 Hook" +
                        (if (restartTarget == "com.android.systemui") "，期间可能短暂黑屏" else ""),
                onDismissRequest = { showRestartScope = false },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        "取消",
                        { showRestartScope = false },
                        Modifier.weight(1f),
                    )
                    TextButton(
                        "确定",
                        { restartScope() },
                        Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
            OverlayDialog(
                show = restartingScope != null,
                title = "正在${restartingScope.orEmpty()}",
                onDismissRequest = {},
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("请稍候…")
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        height = 6.dp,
                    )
                }
            }
            OverlayDialog(
                show = showHookHelp,
                onDismissRequest = { showHookHelp = false },
            ) {
                // Bound the content to the current window so long descriptions, especially
                // in landscape or with large fonts, cannot consume the button's space.
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.70f).dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    key(hookHelpKey) {
                        Text(
                            text = hookDescription(hookHelpKey).orEmpty(),
                            modifier = Modifier.weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                    TextButton(
                        "知道了",
                        { showHookHelp = false },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
        actions = {
            if (category == null && !searchPage && onSearch != null) {
                IconButton(onClick = onSearch) {
                    Icon(ArashiSymbols.Search, contentDescription = "搜索 Hook",
                        tint = MiuixTheme.colorScheme.onSurface)
                }
            }
            if (rootAvailable && restartTarget != null) {
                IconButton(
                    onClick = { if (restartingScope == null) showRestartScope = true },
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                    modifier = Modifier.semantics { contentDescription = restartTitle },
                ) {
                    Icon(
                        imageVector = ArashiSymbols.Power,
                        contentDescription = restartTitle,
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        },
    ) { padding ->
        val listContent: @Composable () -> Unit = {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(SectionGap),
                contentPadding = PaddingValues(
                    start = if (searchPage) 0.dp else 16.dp,
                    end = if (searchPage) 0.dp else 16.dp,
                    top = 12.dp,
                    bottom = 28.dp,
                ),
            ) {
                if (!searchPage && category == null && searchQuery.isEmpty()) {
                    item(key = "categories") {
                        Card(Modifier.fillMaxWidth()) {
                            Column {
                                hookGroups.forEach { group ->
                                    HookCategoryLink(group, appearances.getValue(group)) {
                                        if (onCategory != null) onCategory(group.title)
                                        else selectedCategory = group.title
                                        query = ""
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (searchPage && searchQuery.isEmpty()) item { EmptyState("输入名称、说明或分类进行搜索") }
                    else if (visibleGroups.isEmpty()) item { EmptyState("没有匹配的 Hook 功能") }
                    (if (searchPage && searchQuery.isEmpty()) emptyList() else visibleGroups).forEach { (group, entries) ->
                        item(key = group.title) {
                            if (category == null) {
                                Group(appearances.getValue(group).label) {
                                    entries.forEach { entry -> key(entry.key) { renderEntry(entry) } }
                                }
                            } else {
                                Card(Modifier.fillMaxWidth()) {
                                    Column {
                                        entries.forEach { entry -> key(entry.key) { renderEntry(entry) } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        val paneModifier = Modifier.padding(padding).consumeWindowInsets(padding)
        if (searchPage) {
            SearchListPane(query, { query = it }, "搜索名称、说明或分类", paneModifier, listContent)
        } else {
            ReadingPane(paneModifier, content = listContent)
        }
        MiuixPages.MessageDialog(a)
    }
}

