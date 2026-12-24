package com.lijinmu.arashi.ui

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lijinmu.arashi.UninstallPromptActivity
import com.lijinmu.arashi.uninstall.UninstallConfig
import com.lijinmu.arashi.uninstall.UninstallHistoryActivity
import com.lijinmu.arashi.uninstall.UninstallListActivity
import com.lijinmu.arashi.xposed.SettingsProvider
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun UninstallPage(
    a: ComponentActivity,
    back: () -> Unit = a::finish,
    onWhitelist: () -> Unit = { a.startActivity(Intent(a, UninstallListActivity::class.java).putExtra("blacklist", false)) },
    onBlacklist: () -> Unit = { a.startActivity(Intent(a, UninstallListActivity::class.java).putExtra("blacklist", true)) },
    onHistory: () -> Unit = { a.startActivity(Intent(a, UninstallHistoryActivity::class.java)) },
    onBlockedTargets: () -> Unit = { a.startActivity(Intent(a, UninstallListActivity::class.java).putExtra("blocked_targets", true)) },
    onUnmanagedTargets: () -> Unit = { a.startActivity(Intent(a, UninstallListActivity::class.java).putExtra("unmanaged_targets", true)) },
) = Page(a, "包管理服务管控", back) {
    IntroCard("管控应用的卸载、冻结、隐藏、暂停和清空数据请求，支持名单策略与弹窗确认")
    val prefs = a.getSharedPreferences(UninstallConfig.PREF_NAME, Context.MODE_PRIVATE)
    var moduleActive by rememberSystemServerActivation(a)
    var enabled by remember { mutableStateOf(prefs.getBoolean(UninstallConfig.ENABLED, false)) }
    DisposableEffect(a, prefs) {
        val runtime = a.getSharedPreferences(SettingsProvider.STATUS_PREF_NAME, Context.MODE_PRIVATE)
        fun refreshActivation() {
            moduleActive = isLsposedActive(a)
            enabled = UninstallConfig.syncActivation(a, moduleActive)
        }
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SettingsProvider.KEY_SYSTEM_SERVER_BOOT) {
                refreshActivation()
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshActivation()
        }
        runtime.registerOnSharedPreferenceChangeListener(listener)
        a.lifecycle.addObserver(observer)
        refreshActivation()
        onDispose {
            runtime.unregisterOnSharedPreferenceChangeListener(listener)
            a.lifecycle.removeObserver(observer)
        }
    }
    var whitelistOnly by remember { mutableStateOf(prefs.getBoolean(UninstallConfig.WHITELIST_ONLY, false)) }
    var response by remember {
        val previous = if (prefs.getBoolean(UninstallConfig.SPOOF_RESULT, false))
            UninstallConfig.SPOOF_SUCCESS else UninstallConfig.DEFAULT_RESPONSE
        mutableIntStateOf(prefs.getInt(UninstallConfig.DENIAL_RESPONSE, previous)
            .takeIf { it in UninstallConfig.DEFAULT_RESPONSE..UninstallConfig.CUSTOM_RESPONSE }
            ?: UninstallConfig.DEFAULT_RESPONSE)
    }
    var editResponse by remember { mutableStateOf(false) }
    var denialMessage by remember { mutableStateOf("") }
    var keepData by remember { mutableStateOf(prefs.getBoolean(UninstallConfig.KEEP_DATA, false)) }
    val durations = listOf(5, 10, 15, 20, 30)
    var duration by remember {
        mutableIntStateOf(durations.indexOf(UninstallConfig.normalizeTimeoutSeconds(
            prefs.getInt(UninstallConfig.TIMEOUT_SECONDS, UninstallConfig.DEFAULT_TIMEOUT))))
    }
    Group("请求验证") {
        SwitchPreference(
            checked = enabled && moduleActive,
            onCheckedChange = { requested ->
                moduleActive = isLsposedActive(a)
                enabled = requested && moduleActive
                prefs.edit().putBoolean(UninstallConfig.ENABLED, enabled)
                    .putBoolean(UninstallConfig.RESTORE_ENABLED, requested && !moduleActive).apply()
                if (enabled && com.lijinmu.arashi.notifications.NotificationPreferences.uninstallEnabled(a)) {
                    com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
                }
            },
            title = "启用管控验证",
            summary = if (moduleActive) "是否启用管控，有请求时会询问你是否允许"
                else "等待 system_server Hook 激活",
            enabled = moduleActive,
        )
        Column {
            BasicComponent(
                title = "验证秒数",
                summary = "设置验证超时时间：${durations[duration]} 秒",
            )
            Slider(
                value = duration.toFloat(),
                onValueChange = { value ->
                    val index = kotlin.math.round(value).toInt().coerceIn(durations.indices)
                    if (duration != index) {
                        duration = index
                        prefs.edit().putInt(UninstallConfig.TIMEOUT_SECONDS, durations[index]).apply()
                    }
                },
                valueRange = 0f..durations.lastIndex.toFloat(),
                steps = durations.size - 2,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp)
                    .semantics {
                        contentDescription = "验证秒数，${durations[duration]} 秒"
                    },
            )
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                durations.forEach { seconds ->
                    Text(
                        text = "$seconds 秒",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        OverlayDropdownPreference(
            items = listOf("默认", "伪装", "自定义"),
            selectedIndex = response,
            title = "拒绝回调",
            summary = "设置拒绝请求时的回调",
            onSelectedIndexChange = { index ->
                response = index
                prefs.edit().putInt(UninstallConfig.DENIAL_RESPONSE, index).apply()
            },
        )
        if (response == UninstallConfig.CUSTOM_RESPONSE) {
            Link("自定义回调", "设置拒绝请求时的回调，留空则使用预设的回调") {
                denialMessage = prefs.getString(UninstallConfig.DENIAL_MESSAGE, "").orEmpty()
                editResponse = true
            }
        }
        SwitchPreference(
            checked = keepData,
            onCheckedChange = {
                keepData = it
                prefs.edit().putBoolean(UninstallConfig.KEEP_DATA, it).apply()
            },
            title = "默认保留数据卸载",
            summary = "卸载应用时默认以保留数据的方式卸载",
        )
    }

    AdaptiveSections(first = {
        Group("发起方策略") {
            Link("白名单", "直接允许白名单发起的请求") {
                onWhitelist()
            }
            Link("黑名单", "直接拒绝黑名单发起的请求") {
                onBlacklist()
            }
            SwitchPreference(
                checked = whitelistOnly,
                onCheckedChange = {
                    whitelistOnly = it
                    prefs.edit().putBoolean(UninstallConfig.WHITELIST_ONLY, it).apply()
                },
                title = "白名单模式",
                summary = "仅允许白名单发起的请求，目标方策略和黑名单优先",
            )
        }
    }, second = {
        Group("目标方策略") {
            Link("保护名单", "始终拒绝目标为保护名单应用的请求") {
                onBlockedTargets()
            }
            Link("不干预名单", "始终允许目标为不干预名单应用的请求，保护名单优先") {
                onUnmanagedTargets()
            }
        }
    })
    Group("记录") {
        Link("管控记录", "查看历史的详细管控记录") {
            onHistory()
        }
    }
    OverlayDialog(
        show = editResponse,
        title = "自定义回调",
        onDismissRequest = { editResponse = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = denialMessage,
                onValueChange = { denialMessage = it.take(UninstallConfig.MAX_MESSAGE_LENGTH) },
                modifier = Modifier.fillMaxWidth(),
                label = "留空则使用默认的文案",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton("取消", { editResponse = false }, Modifier.weight(1f))
                TextButton(
                    "保存",
                    {
                        prefs.edit()
                            .putString(UninstallConfig.DENIAL_MESSAGE, denialMessage.trim()).apply()
                        editResponse = false
                    },
                    Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

@Composable
internal fun UninstallPrompt(
    a: UninstallPromptActivity,
    target: String?,
    uid: Int,
    packages: Array<String>?,
    deadline: Long,
) {
    val callerName = remember(uid, packages) {
        val callerPackage = packages?.firstOrNull()
        if (callerPackage != null) {
            runCatching {
                a.packageManager.getApplicationInfo(callerPackage, 0)
                    .loadLabel(a.packageManager).toString()
            }.getOrDefault(callerPackage)
        } else {
            when (uid) {
                0 -> "root"
                1 -> "daemon"
                2 -> "bin"
                3 -> "sys"
                1000 -> "system"
                2000 -> "shell"
                else -> runCatching { a.packageManager.getNameForUid(uid) }
                    .getOrNull()?.takeIf { it.isNotBlank() } ?: "进程"
            }
        }
    }
    val targetName = remember(target) {
        if (target == null) "未知应用" else runCatching {
            a.packageManager.getApplicationInfo(target, 0)
                .loadLabel(a.packageManager).toString()
        }.getOrDefault(target)
    }
    val targetIcon = remember(target) {
        if (target == null) a.packageManager.defaultActivityIcon else runCatching {
            a.packageManager.getApplicationIcon(target)
        }.getOrElse { a.packageManager.defaultActivityIcon }
    }
    var remaining by remember { mutableIntStateOf(((deadline - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)) }
    LaunchedEffect(deadline) {
        while (remaining > 0) {
            delay(250)
            remaining = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
        }
        a.timeout()
    }
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 480.dp).fillMaxWidth(), cornerRadius = 28.dp, insideMargin = PaddingValues(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val action = UninstallConfig.operationLabel(a.intent.getStringExtra(UninstallConfig.OPERATION))
                Text("允许 $callerName ($uid) 执行「$action」吗？", style = MiuixTheme.textStyles.title2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AndroidView(
                        factory = { context ->
                            ImageView(context).apply {
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                setImageDrawable(targetIcon)
                            }
                        },
                        update = { it.setImageDrawable(targetIcon) },
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(targetName, style = MiuixTheme.textStyles.body1)
                        Text(target ?: "未知包名", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
                Text(
                    "剩余 $remaining 秒",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton("拒绝", { a.decide(false) }, Modifier.weight(1f))
                    TextButton(
                        "允许", { a.decide(true) }, Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}
