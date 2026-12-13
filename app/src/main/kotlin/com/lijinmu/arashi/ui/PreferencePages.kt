package com.lijinmu.arashi.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lijinmu.arashi.BuildConfig
import com.lijinmu.arashi.tools.DeviceFreezeMode
import com.lijinmu.arashi.tools.QuickCommandController
import com.lijinmu.arashi.tools.WorkMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun WorkModePage(a: ComponentActivity, back: () -> Unit) {
    var mode by remember(a) { mutableStateOf(WorkMode.get(a)) }
    var canWrite by remember(a) { mutableStateOf(Settings.System.canWrite(a)) }
    var canWriteSecure by remember(a) { mutableStateOf(QuickCommandController.canWriteSecureSettings(a)) }
    var showSecureGrant by rememberSaveable { mutableStateOf(false) }
    var grantSecure by rememberSaveable { mutableStateOf(true) }
    val grantCommand = "pm ${if (grantSecure) "grant" else "revoke"} ${a.packageName} android.permission.WRITE_SECURE_SETTINGS"
    var shellReady by remember { mutableStateOf(WorkMode.shellReady()) }

    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canWrite = Settings.System.canWrite(a)
                canWriteSecure = QuickCommandController.canWriteSecureSettings(a)
                shellReady = WorkMode.shellReady()
            }
        }
        val received = Shizuku.OnBinderReceivedListener { shellReady = WorkMode.shellReady() }
        val dead = Shizuku.OnBinderDeadListener { shellReady = false }
        val permission = Shizuku.OnRequestPermissionResultListener { _, _ ->
            shellReady = WorkMode.shellReady()
        }
        a.lifecycle.addObserver(observer)
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
        onDispose {
            a.lifecycle.removeObserver(observer)
            Shizuku.removeBinderReceivedListener(received)
            Shizuku.removeBinderDeadListener(dead)
            Shizuku.removeRequestPermissionResultListener(permission)
        }
    }

    Page(a, "工作模式", back, overlay = {
        OverlayDialog(
            show = showSecureGrant,
            title = "写入安全设置",
            summary = "请在有权限的 Shell（例如 adb shell）中执行下面的指令${if (grantSecure) "授予" else "撤销"}权限，完成后返回 Arashi 检查授权状态。",
            onDismissRequest = { showSecureGrant = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoCard(grantCommand)
                TextButton(
                    "复制命令",
                    {
                        a.getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("ADB 授权命令", grantCommand))
                        showSecureGrant = false
                    },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }) {
        IntroCard("默认使用 Root；开启 Shell 后优先使用 Shell，失败时尝试 Root。设置写入失败时继续尝试已授予的写入权限，全部失败后报错")
        Group("备用权限") {
            SwitchPreference(
                title = "写入系统设置",
                summary = if (canWrite) "已授权，点击前往系统设置撤销" else "前往系统设置授权",
                checked = canWrite,
                onCheckedChange = {
                    try {
                        a.startActivity(Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            android.net.Uri.fromParts("package", a.packageName, null),
                        ))
                    } catch (_: android.content.ActivityNotFoundException) {
                        MiuixPages.showMessage(a, "无法打开设置", "此系统未提供修改系统设置的授权页面")
                    }
                },
            )
            SwitchPreference(
                title = "写入安全设置",
                summary = if (canWriteSecure) "已授权，查看撤销权限命令" else "查看并复制 ADB 授权命令",
                checked = canWriteSecure,
                onCheckedChange = { enabled ->
                    grantSecure = enabled
                    showSecureGrant = true
                },
            )
            SwitchPreference(
                title = "使用 Shell 权限执行指令",
                summary = "优先通过 Shizuku 或 Sui 执行指令，失败时尝试 Root",
                checked = mode == WorkMode.SHELL,
                onCheckedChange = { enabled ->
                    mode = if (enabled) WorkMode.SHELL else WorkMode.ROOT
                    mode.save(a)
                },
            )
        }
        when (mode) {
            WorkMode.SHELL -> Group("权限") {
                Link("Shizuku / Sui", if (shellReady) "已授权" else "检查服务并授权") {
                    try {
                        when {
                            !Shizuku.pingBinder() || Shizuku.isPreV11() ->
                                MiuixPages.showMessage(a, "服务不可用", "请启动受支持的 Shizuku 或 Sui")
                            WorkMode.shellReady() -> shellReady = true
                            Shizuku.shouldShowRequestPermissionRationale() ->
                                MiuixPages.showMessage(a, "需要授权", "请在 Shizuku 或 Sui 的应用管理中授权 Arashi")
                            else -> Shizuku.requestPermission(1302)
                        }
                    } catch (_: RuntimeException) {
                        MiuixPages.showMessage(a, "无法请求授权", "请检查 Shizuku 或 Sui 是否正在运行")
                    }
                }
            }
            WorkMode.ROOT -> InfoCard(" 请授予 Arashi 完整的超级用户权限，如果弹出授权对话框请选择允许")
        }

    }
}

@Composable
internal fun FreezeModePage(a: ComponentActivity, back: () -> Unit) {
    var mode by remember(a) { mutableStateOf(DeviceFreezeMode.get(a)) }
    val rootAvailable = rememberRootAvailable(a)
    val effectiveMode = if (mode.available(rootAvailable)) mode else DeviceFreezeMode.USER
    Page(a, "冻结方式", back) {
        IntroCard("仅用于「管控和云控」")
        Group("冻结方式") {
            DeviceFreezeMode.values().forEach { option ->
                CheckboxPreference(
                    title = option.title,
                    summary = "pm ${option.command} · ${option.summary}",
                    checked = effectiveMode == option,
                    enabled = option.available(rootAvailable),
                    checkboxLocation = CheckboxLocation.End,
                    onCheckedChange = { checked ->
                        if (option.available(rootAvailable) && checked) {
                            option.save(a)
                            mode = option
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun SettingsPage(
    a: androidx.activity.ComponentActivity,
    onWorkMode: () -> Unit,
    onFreezeMode: () -> Unit,
    onNotifications: () -> Unit,
    onAbout: () -> Unit,
    onLogs: () -> Unit,
) = Page(a, "设置") {
    val updatePackagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) com.lijinmu.arashi.tools.UpdatePackageInstaller.install(a, uri)
    }
    val prefs = a.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val logPrefs = remember(a) {
        a.getSharedPreferences(com.lijinmu.arashi.logs.RuntimeLogStore.PREFS, Context.MODE_PRIVATE)
    }
    var loggingEnabled by remember(logPrefs) {
        mutableStateOf(com.lijinmu.arashi.logs.RuntimeLogStore.isEnabled(a))
    }
    var togglingLogs by remember { mutableStateOf(false) }
    val logsScope = rememberCoroutineScope()
    DisposableEffect(logPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == com.lijinmu.arashi.logs.RuntimeLogStore.KEY_ENABLED) {
                loggingEnabled = changed.getBoolean(key, false)
            }
        }
        logPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { logPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val themeNames = listOf("跟随系统", "开启", "关闭")
    val themeModes = listOf(0, 2, 1)
    var selectedTheme by remember {
        mutableIntStateOf(themeModes.indexOf(prefs.getInt("mode", 0)).coerceAtLeast(0))
    }
    // Keep persisted values: 0 = purple, 1 = blue, 2 = system Monet.
    val colorSchemeValues = listOf(1, 0, 2)
    var selectedColorScheme by remember {
        mutableIntStateOf(colorSchemeValues.indexOf(prefs.getInt("color_scheme", 1)).coerceAtLeast(0))
    }
    val launcher = remember(a) { android.content.ComponentName(a, "com.lijinmu.arashi.LauncherAlias") }
    var hidden by remember {
        mutableStateOf(a.packageManager.getComponentEnabledSetting(launcher) ==
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
    }
    var navigationStyle by remember { mutableIntStateOf(prefs.getInt("navigation_style", 0).coerceIn(0, 1)) }
    var moduleActive by rememberSystemServerActivation(a)
    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                moduleActive = isLsposedActive(a)
            }
        }
        a.lifecycle.addObserver(observer)
        onDispose { a.lifecycle.removeObserver(observer) }
    }
    val workPrefs = remember(a) { a.getSharedPreferences("work_mode", Context.MODE_PRIVATE) }
    var workMode by remember(a) { mutableStateOf(WorkMode.get(a)) }
    val rootAvailable = rememberRootAvailable(a)
    var freezeMode by remember(a) { mutableStateOf(DeviceFreezeMode.get(a)) }
    DisposableEffect(workPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            workMode = WorkMode.get(a)
            freezeMode = DeviceFreezeMode.get(a)
        }
        workPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { workPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var useInter by remember(prefs) { mutableStateOf(prefs.getBoolean("use_inter", true)) }
    AdaptiveSections(first = {
        Group("外观") {
            OverlayDropdownPreference(
                items = listOf("蓝色", "紫色", "Monet"),
                selectedIndex = selectedColorScheme,
                title = "主题色",
                onSelectedIndexChange = { index ->
                    selectedColorScheme = index
                    prefs.edit().putInt("color_scheme", colorSchemeValues[index]).apply()
                },
            )
            OverlayDropdownPreference(
                items = themeNames,
                selectedIndex = selectedTheme,
                title = "深色模式",
                onSelectedIndexChange = { index ->
                    selectedTheme = index
                    prefs.edit().putInt("mode", themeModes[index]).apply()
                },
            )
            OverlayDropdownPreference(
                items = listOf("默认", "悬浮"),
                selectedIndex = navigationStyle,
                title = "导航栏样式",
                onSelectedIndexChange = { index ->
                    navigationStyle = index
                    prefs.edit().putInt("navigation_style", index).apply()
                },
            )
            SwitchPreference(
                title = "使用 Inter 字体",
                summary = "中文沿用系统字体",
                checked = useInter,
                onCheckedChange = { enabled ->
                    useInter = enabled
                    prefs.edit().putBoolean("use_inter", enabled).apply()
                },
            )
        }
        Group("运行设置") {
            Link("工作模式", workMode.label, Icons.Rounded.Tune) { onWorkMode() }
            Link("冻结方式", (if (freezeMode.available(rootAvailable)) freezeMode else DeviceFreezeMode.USER).title, Icons.Rounded.AcUnit) { onFreezeMode() }
            Link("通知设置", "包管理服务与 TCP 拦截通知", Icons.Rounded.Notifications) {
                onNotifications()
            }
        }
    }, second = {
        Group("高级设置") {
            var ignoreHookRestrictions by rememberIgnoreHookRestrictions(a)
            SwitchPreference(
                title = "关闭 Hook 版本限制",
                checked = ignoreHookRestrictions,
                onCheckedChange = { enabled ->
                    ignoreHookRestrictions = enabled
                    prefs.edit().putBoolean(IGNORE_HOOK_VERSION_LIMITS, enabled).apply()
                },
            )
            SwitchPreference(
                checked = loggingEnabled,
                onCheckedChange = { requested ->
                    if (!togglingLogs) {
                        togglingLogs = true
                        loggingEnabled = requested
                        logsScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                            try {
                                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                                    com.lijinmu.arashi.logs.RuntimeLogger.setEnabled(a, requested)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                MiuixPages.showMessage(a, "切换日志失败", failure.message ?: "无法更新运行日志状态")
                            } finally {
                                loggingEnabled = com.lijinmu.arashi.logs.RuntimeLogStore.isEnabled(a)
                                togglingLogs = false
                            }
                        }
                    }
                },
                title = "运行日志",
                summary = "仅保留最近 12 小时的运行信息与异常",
                enabled = !togglingLogs,
            )
            AnimatedVisibility(
                visible = loggingEnabled,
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
                    title = "查看日志",
                    summary = "查看、复制、导出或清除运行日志",
                    enabled = !togglingLogs,
                    onClick = { if (!togglingLogs && loggingEnabled) onLogs() },
                )
            }
            SwitchPreference(
                checked = hidden,
                onCheckedChange = { requested ->
                    if (!isLsposedActive(a)) {
                        moduleActive = false
                    } else {
                        try {
                            a.packageManager.setComponentEnabledSetting(
                                launcher,
                                if (requested) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                                else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                                android.content.pm.PackageManager.DONT_KILL_APP,
                            )
                            hidden = requested
                            com.lijinmu.arashi.logs.RuntimeLogger.info("Settings", "隐藏桌面图标 = $requested")
                        } catch (error: RuntimeException) {
                            MiuixPages.showMessage(a, "切换失败", "无法更改桌面图标状态：${error.message}")
                        }
                    }
                },
                title = "隐藏桌面图标",
                summary = if (moduleActive) "隐藏后仍可从 LSPosed 管理器打开" else "需要先激活 LSPosed 才能隐藏桌面图标",
                enabled = moduleActive,
            )

        }
        Group("应用信息") {
            Link("本地更新", "选择 Arashi 安装包", Icons.Rounded.SystemUpdate) {
                updatePackagePicker.launch(arrayOf("application/vnd.android.package-archive"))
            }
            Link("关于 Arashi", "版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Icons.Rounded.Info) {
                onAbout()
            }
        }
    })

}

@Composable
internal fun NotificationSettingsPage(a: androidx.activity.ComponentActivity, back: () -> Unit) = Page(a, "通知设置", back) {
    val prefs = a.getSharedPreferences(com.lijinmu.arashi.notifications.NotificationPreferences.PREFS, Context.MODE_PRIVATE)
    IntroCard("按类型设置消息提醒，点按通知可查看对应记录")
    Group("包管理服务管控") {
        listOf(
            com.lijinmu.arashi.notifications.NotificationPreferences.BLOCKED_TARGET to "保护名单拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.BLACKLIST to "黑名单拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.WHITELIST_ONLY_DENIED to "非白名单拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.WHITELIST to "白名单放行",
            com.lijinmu.arashi.notifications.NotificationPreferences.TIMEOUT to "验证超时自动拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.SCREEN_OFF to "息屏自动拒绝",
        ).forEach { (key, title) ->
            var checked by remember(key) { mutableStateOf(prefs.getBoolean(key, true)) }
            SwitchPreference(
                checked = checked,
                onCheckedChange = {
                    checked = it
                    prefs.edit().putBoolean(key, it).apply()
                    if (it) com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
                },
                title = title,
            )
        }
    }
    Group("TCP 服务") {
        val key = com.lijinmu.arashi.notifications.NotificationPreferences.TCP
        var checked by remember { mutableStateOf(prefs.getBoolean(key, true)) }
        SwitchPreference(
            checked = checked,
            onCheckedChange = {
                checked = it
                prefs.edit().putBoolean(key, it).apply()
                if (it) com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
            },
            title = "login.fail 拦截成功",
        )
    }
    Group("系统") {
        Link("系统通知权限", "允许 Arashi 发送通知，或调整各类通知的声音与显示方式") {
            com.lijinmu.arashi.notifications.AppNotifications.openSettings(a)
        }
    }
}
