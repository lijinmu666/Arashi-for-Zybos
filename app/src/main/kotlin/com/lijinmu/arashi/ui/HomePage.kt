package com.lijinmu.arashi.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.PersistableBundle
import android.system.Os
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lijinmu.arashi.BuildConfig
import com.lijinmu.arashi.Main
import com.lijinmu.arashi.R
import com.lijinmu.arashi.security.SystemBrandCheck
import com.lijinmu.arashi.xposed.ModuleRuntimeStatus
import com.lijinmu.arashi.xposed.HookConflictPolicy
import com.lijinmu.arashi.xposed.HookScopes
import androidx.lifecycle.Lifecycle
import com.lijinmu.arashi.tools.DeviceOverview
import com.lijinmu.arashi.tools.OnlineUpdateChecker
import com.lijinmu.arashi.tools.OnlineUpdateInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.All
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Report
import top.yukonga.miuix.kmp.icon.extended.Scan
import top.yukonga.miuix.kmp.icon.extended.ScreenMirroring
import top.yukonga.miuix.kmp.icon.extended.SearchDevice
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun HomePage(a: Main, onAbout: () -> Unit) {
    val prefs = remember(a) { OnlineUpdateChecker.preferences(a) }
    var update by remember(prefs) { mutableStateOf(OnlineUpdateChecker.available(prefs)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            update = OnlineUpdateChecker.available(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        update = OnlineUpdateChecker.available(prefs)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var showUpdate by remember { mutableStateOf(false) }
    val info = update
    LaunchedEffect(info?.versionCode) { showUpdate = false }
    val ignoreHookRestrictions by rememberIgnoreHookRestrictions(a)
    val conflictStatus by produceState<Pair<Boolean?, Boolean>>(null to false, a) {
        while (true) {
            if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                val detected = withContext(Dispatchers.IO) {
                    if (SystemBrandCheck.isOverrideEnabled()) null to true
                    else HookConflictPolicy.installed(a) to false
                }
                if (detected != value) {
                    if (detected.second || detected.first != null || value.second) {
                        value = detected
                        if (!detected.second && detected.first != null) {
                            HookScopes.refreshConflictSettings(a)
                        }
                    }
                }
            }
            delay(1500)
        }
    }
    val (conflictInstalled, personalOverride) = conflictStatus
    var conflictAcknowledged by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(conflictInstalled, ignoreHookRestrictions, personalOverride) {
        if (conflictInstalled == false || ignoreHookRestrictions || personalOverride) conflictAcknowledged = false
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Page(a, "Arashi", contentWidth = if (landscape) 1120.dp else 880.dp, overlay = {
        if (info != null) {
            UpdateVersionDialog(a, info, showUpdate) { showUpdate = false }
        }
        OverlayDialog(
            show = conflictInstalled == true && !personalOverride && !ignoreHookRestrictions && !conflictAcknowledged,
            title = "Hook 兼容性提示",
            summary = "该设备当前可能已安装 Arashi 的其它版本，当前 Arashi 不会加载系统框架、系统界面和桌面的 Hook。如果需要解除限制，请打开「关闭 Hook 版本限制」",
            onDismissRequest = { conflictAcknowledged = true },
        ) {
            TextButton(
                "知道了",
                { conflictAcknowledged = true },
                Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }) {
        val moduleStatus by rememberModuleRuntimeStatus(a)
        val modelName by produceState(initialValue = "") {
            value = withContext(Dispatchers.IO) { DeviceOverview.modelName() }
        }
        val osVersion by produceState(initialValue = "") {
            value = withContext(Dispatchers.IO) { DeviceOverview.osVersion() }
        }
        val kernelVersion = remember { runCatching { Os.uname().release }.getOrDefault("未知") }
        var showSerial by remember(a) { mutableStateOf(false) }
        val serialNumber by produceState<String?>(null, a, showSerial) {
            if (showSerial) {
                value = withContext(Dispatchers.IO) { DeviceOverview.serialNumber(a) }
            }
        }
        val entries = listOf(
            DeviceOverviewItem(ArashiSymbols.Device, "型号名称", modelName.ifBlank { "未知" }),
            DeviceOverviewItem(ArashiSymbols.PadDevice, "设备型号", Build.MODEL),
            DeviceOverviewItem(ArashiSymbols.Tags, "AIbangOS", osVersion.ifBlank { "未知" }),
            DeviceOverviewItem(MiuixIcons.Info, "安卓版本", "${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})"),
            DeviceOverviewItem(ArashiSymbols.Processor, "内核版本", kernelVersion),
            if (showSerial) {
                DeviceOverviewItem(ArashiSymbols.Fingerprint, "设备 SN", serialNumber?.ifBlank { "未知" } ?: "读取中…",
                    copyable = !serialNumber.isNullOrBlank(), sensitive = true)
            } else {
                DeviceOverviewItem(ArashiSymbols.Fingerprint, "设备 SN", "点击查看", copyable = false, onClick = { showSerial = true })
            },
        )
        if (info != null) {
            UpdateNotice(info) { showUpdate = true }
        }
        ModuleStatus(moduleStatus, compact = landscape)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Group {
                entries.forEach { DeviceRow(it) }
            }
            Group {
                Link("关于 Arashi", "版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", ArashiSymbols.Help) {
                    onAbout()
                }
            }
        }
    }
}

@Composable
internal fun UpdateVersionDialog(
    a: androidx.activity.ComponentActivity,
    info: OnlineUpdateChecker.UpdateInfo,
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    val downloadProgress = remember { MutableStateFlow(OnlineUpdateInstaller.UNKNOWN_PROGRESS) }
    val progress by downloadProgress.collectAsState()
    val tint = MiuixTheme.colorScheme.primary
    OverlayDialog(
        show = show,
        title = if (downloading) "正在下载更新" else "发现新版本",
        summary = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) → ${info.versionName} (${info.versionCode})",
        onDismissRequest = { if (!downloading) onDismiss() },
    ) {
        if (downloading) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when {
                    progress == OnlineUpdateInstaller.PREPARING_INSTALL -> "准备安装…"
                    progress < 0 -> "正在下载…"
                    else -> "已下载 ${progress}%"
                })
                if (progress < 0) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        height = 6.dp,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        progress = progress / 100f,
                        height = 6.dp,
                    )
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton("确定", onDismiss, Modifier.weight(1f))
                TextButton("下载", {
                    if (!downloading) {
                        downloading = true
                        downloadProgress.value = OnlineUpdateInstaller.UNKNOWN_PROGRESS
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    OnlineUpdateInstaller.downloadAndInstall(a.applicationContext, info) {
                                        downloadProgress.value = it
                                    }
                                }
                                onDismiss()
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                android.util.Log.w("Arashi-Update", "Online update failed", error)
                                onDismiss()
                                MiuixPages.showMessage(a, "更新失败：${error.message ?: "请稍后重试"}")
                            } finally {
                                downloading = false
                            }
                        }
                    }
                }, Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
            }
        }
    }
}

@Composable
private fun UpdateNotice(info: OnlineUpdateChecker.UpdateInfo, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val dark = colors.background.luminance() < 0.4f
    val noticeBackground = if (dark) Color(0xFF2E2E2E) else Color(0xFFEFEFEF)
    val noticeForeground = if (dark) Color(0xFFFF7B72) else Color(0xFFD32F2F)
    val noticeIcon = noticeForeground
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        pressFeedbackType = PressFeedbackType.Tilt,
        colors = CardDefaults.defaultColors(
            color = noticeBackground, contentColor = noticeForeground,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(MiuixIcons.Update, contentDescription = null, tint = noticeIcon,
                modifier = Modifier.size(22.dp))
            Text("发现新版本：${info.versionName} (${info.versionCode})",
                modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body2,
                color = noticeForeground)
            Icon(RowChevron, contentDescription = null,
                modifier = Modifier.size(10.dp, 16.dp), tint = noticeForeground.copy(alpha = 0.70f))
        }
    }
}

private data class DeviceOverviewItem(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val copyable: Boolean = value.isNotBlank() && value != "未知",
    val sensitive: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

@Composable
private fun DeviceRow(info: DeviceOverviewItem) {
    val (icon, label, value, copyable, sensitive, onClick) = info
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val copy: () -> Unit = {
        val clip = ClipData.newPlainText(label, value)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard?.setPrimaryClip(clip)
    }
    val interaction = when {
        onClick != null -> Modifier.clickable(onClick = onClick)
        copyable -> Modifier
            .pointerInput(clipboard, label, value, sensitive) {
                detectTapGestures(onLongPress = { copy() })
            }
            .semantics { onLongClick(label = "复制${label}") { copy(); true } }
        else -> Modifier
    }
    Row(Modifier.fillMaxWidth().then(interaction).semantics(mergeDescendants = true) {}
        .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MonochromePreferenceIcon(icon)
        Text(label, style = MiuixTheme.textStyles.body1)
        Spacer(Modifier.width(12.dp))
        Text(value, modifier = Modifier.weight(1f), textAlign = TextAlign.End, style = MiuixTheme.textStyles.body2,
            color = if (onClick != null) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun ModuleStatus(status: ModuleRuntimeStatus?, compact: Boolean) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val uiPrefs = remember(context) { context.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    var monet by remember(uiPrefs) { mutableStateOf(uiPrefs.getInt("color_scheme", 1) == 2) }
    DisposableEffect(uiPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "color_scheme") monet = prefs.getInt("color_scheme", 1) == 2
        }
        uiPrefs.registerOnSharedPreferenceChangeListener(listener)
        monet = uiPrefs.getInt("color_scheme", 1) == 2
        onDispose { uiPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val dark = colors.background.luminance() < 0.4f
    // Tonal cards use a bright accent for the large status symbol, rather than
    // a dark, saturated background. Keep the warning visibly yellow at night too.
    val background = when (status) {
        ModuleRuntimeStatus.INACTIVE -> if (dark) Color(0xFF502324) else Color(0xFFFDE3E2)
        ModuleRuntimeStatus.PENDING, ModuleRuntimeStatus.PARTIAL ->
            if (dark) Color(0xFF3F3824) else Color(0xFFFFF1B8)
        ModuleRuntimeStatus.ACTIVE -> if (monet) colors.secondaryContainer
            else if (dark) Color(0xFF1D3928) else Color(0xFFE3F8E8)
        null -> colors.surfaceContainer
    }
    val foreground = when (status) {
        ModuleRuntimeStatus.INACTIVE -> if (dark) Color(0xFFFFE5E5) else Color(0xFF4C1414)
        ModuleRuntimeStatus.PENDING, ModuleRuntimeStatus.PARTIAL ->
            if (dark) Color(0xFFFFE8A3) else Color(0xFF493500)
        ModuleRuntimeStatus.ACTIVE -> if (monet) colors.onSecondaryContainer
            else if (dark) Color(0xFFE0F8E7) else Color(0xFF163B24)
        null -> colors.onSurface
    }
    val iconColor = when (status) {
        ModuleRuntimeStatus.INACTIVE -> if (dark) Color(0xFFFF6863) else Color(0xFFE53935)
        ModuleRuntimeStatus.PENDING, ModuleRuntimeStatus.PARTIAL ->
            if (dark) Color(0xFFFFA726) else Color(0xFFEF8500)
        ModuleRuntimeStatus.ACTIVE -> if (monet) colors.primary else Color(0xFF36C866)
        null -> Color.Transparent
    }
    val accent by animateColorAsState(background, label = "activation")
    val title = when (status) {
        null -> "正在检测"
        ModuleRuntimeStatus.INACTIVE -> "未激活"
        else -> "已激活"
    }
    val subtitle = when (status) {
        null -> "正在连接 LSPosed"
        ModuleRuntimeStatus.INACTIVE -> "LSPosed 未激活"
        ModuleRuntimeStatus.PENDING -> "Hook 未生效"
        ModuleRuntimeStatus.PARTIAL -> "Hook 部分生效"
        ModuleRuntimeStatus.ACTIVE -> "Hook 已生效"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        colors = CardDefaults.defaultColors(color = accent, contentColor = foreground),
        // Visual feedback only: no click action or navigation is registered.
        pressFeedbackType = PressFeedbackType.Tilt,
    ) {
        Box(Modifier.fillMaxWidth().clipToBounds().semantics(mergeDescendants = true) {}) {
            if (status != null) {
                StatusIllustration(
                    status, iconColor.copy(alpha = 0.90f),
                    Modifier.align(Alignment.BottomEnd).offset(x = 24.dp, y = 29.dp)
                        .size(if (compact) 108.dp else 132.dp),
                )
            }
            Column(
                Modifier.fillMaxWidth().heightIn(min = if (compact) 116.dp else 146.dp)
                    .padding(start = 20.dp, top = 16.dp, end = if (compact) 80.dp else 102.dp, bottom = 16.dp),
            ) {
                Text(title, color = foreground, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(subtitle, color = foreground, style = MiuixTheme.textStyles.body1)
                Spacer(Modifier.height(if (compact) 14.dp else 24.dp))
                Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    color = foreground, style = MiuixTheme.textStyles.footnote1)
            }
        }
    }
}

@Composable
private fun StatusIllustration(status: ModuleRuntimeStatus, color: Color, modifier: Modifier) {
    // Open-source rounded Material icons, intentionally independent of proprietary manager assets.
    val icon = when (status) {
        ModuleRuntimeStatus.INACTIVE -> R.drawable.arashi_status_remove
        ModuleRuntimeStatus.PENDING, ModuleRuntimeStatus.PARTIAL -> R.drawable.arashi_status_warning
        ModuleRuntimeStatus.ACTIVE -> R.drawable.arashi_status_check
    }
    Image(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = modifier,
        colorFilter = ColorFilter.tint(color),
    )
}

@Composable
internal fun FeaturesPage(a: Main, onHookSettings: () -> Unit, onUninstallSettings: () -> Unit) =
    Page(a, "功能") {
        Destinations(
            Destination("Hook 设置", "管理模块功能和开关", ArashiSymbols.ControlCenter, onHookSettings),
            Destination("包管理服务管控", "管理卸载、冻结等请求", ArashiSymbols.Security1, onUninstallSettings),
        )
    }

@Composable
internal fun ToolsPage(a: Main, onDeviceControl: () -> Unit, onSettingsEditor: () -> Unit,
                       onLauncherLayout: () -> Unit) =
    Page(a, "工具") {
        Destinations(
            Destination("管控和云控", DEVICE_CONTROL_DESCRIPTION, ArashiSymbols.Prohibit, onDeviceControl),
            Destination("设置编辑器", SETTINGS_EDITOR_DESCRIPTION, ArashiSymbols.Tune, onSettingsEditor),
            Destination("桌面图标工具", "备份、还原与整理桌面布局", ArashiSymbols.HomeScreen, onLauncherLayout),
        )
    }

private data class Destination(
    val title: String, val summary: String, val icon: ImageVector, val open: () -> Unit,
)

@Composable
private fun Destinations(vararg items: Destination) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp && LocalDensity.current.fontScale <= 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items.toList().chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { item -> DestinationTile(item, Modifier.weight(1f).fillMaxHeight()) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    items.forEach { item -> Link(item.title, item.summary, item.icon, item.open) }
                }
            }
        }
    }
}

@Composable
private fun DestinationTile(item: Destination, modifier: Modifier) {
    Card(modifier = modifier, onClick = item.open, insideMargin = PaddingValues(20.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                PreferenceIcon(item.icon)
                Icon(RowChevron, contentDescription = null, modifier = Modifier.size(10.dp, 16.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
            }
            Spacer(Modifier.height(4.dp))
            Text(item.title, style = MiuixTheme.textStyles.title3)
            Text(item.summary, style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
internal fun UnsupportedDevicePage(a: Main) = Page(a, "Arashi") {
    OverlayDialog(
        show = true,
        summary = "当前系统不支持 Arashi",
        onDismissRequest = a::exitUnsupportedDevice,
    ) {
        TextButton(
            "确定",
            a::exitUnsupportedDevice,
            Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
    }
}
