package com.lijinmu.arashi.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import android.system.Os
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.BuildConfig
import com.lijinmu.arashi.Main
import com.lijinmu.arashi.tools.DeviceOverview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HomePage(a: Main) =
    Page(a, "Arashi") {
        val active by rememberSystemServerActivation(a)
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
        ModuleStatus(active)
        Group("当前设备") {
            DeviceRow(Icons.Rounded.Badge, "型号名称", modelName.ifBlank { "未知" })
            DeviceRow(Icons.Rounded.TabletAndroid, "设备型号", Build.MODEL)
            DeviceRow(Icons.Rounded.Layers, "AIbangOS", osVersion.ifBlank { "未知" })
            DeviceRow(Icons.Rounded.Android, "安卓版本", "${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})")
            DeviceRow(Icons.Rounded.Memory, "内核版本", kernelVersion)
            if (showSerial) {
                DeviceRow(Icons.Rounded.Fingerprint, "设备 SN", serialNumber?.ifBlank { "未知" } ?: "读取中…",
                    copyable = !serialNumber.isNullOrBlank(), sensitive = true)
            } else {
                DeviceRow(Icons.Rounded.Fingerprint, "设备 SN", "点击查看", copyable = false, onClick = { showSerial = true })
            }
        }
    }

@Composable
private fun DeviceRow(
    icon: ImageVector,
    label: String,
    value: String,
    copyable: Boolean = value.isNotBlank() && value != "未知",
    sensitive: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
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
private fun ModuleStatus(active: Boolean) {
    val colors = MiuixTheme.colorScheme
    val accent by animateColorAsState(if (active) colors.primary else warningColor(), label = "activation")
    Card(Modifier.fillMaxWidth(), cornerRadius = 24.dp, colors = CardDefaults.defaultColors(
        color = accent.copy(alpha = 0.10f), contentColor = colors.onSurface,
    )) {
        Box(Modifier.fillMaxWidth().clipToBounds().semantics(mergeDescendants = true) {}) {
            // The wind lines occupy the trailing edge and scale with the status card.
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                repeat(10) { index ->
                    val rise = index * h * 0.048f
                    val wave = Path().apply {
                        moveTo(w * 0.38f, h * 1.12f + rise)
                        cubicTo(w * 0.61f, h * 0.48f + rise, w * 0.73f, h * 0.99f - rise,
                            w * 1.05f, h * 0.08f + rise)
                    }
                    drawPath(wave, accent.copy(alpha = 0.14f), style = Stroke(1.5.dp.toPx()))
                }
            }
            Column(Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(if (active) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Text("LSPosed", style = MiuixTheme.textStyles.body2, color = colors.onSurface)
                }
                Text(if (active) "已激活" else "未激活", color = colors.onSurface,
                    style = MiuixTheme.textStyles.title1.copy(fontWeight = FontWeight.SemiBold))
                Text("Arashi ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    color = colors.onSurfaceVariantSummary, style = MiuixTheme.textStyles.footnote1)
            }
        }
    }
}

@Composable
internal fun FeaturesPage(a: Main, onHookSettings: () -> Unit, onUninstallSettings: () -> Unit) =
    Page(a, "功能") {
        Destinations(
            Destination("Hook 设置", "管理模块功能和开关", Icons.Rounded.Extension, onHookSettings),
            Destination("包管理服务管控", "管理卸载、冻结等请求", Icons.Rounded.Apps, onUninstallSettings),
        )
    }

@Composable
internal fun ToolsPage(a: Main, onDeviceControl: () -> Unit, onSettingsEditor: () -> Unit, onConsole: () -> Unit) =
    Page(a, "工具") {
        Destinations(
            Destination("管控和云控", DEVICE_CONTROL_DESCRIPTION, Icons.Rounded.Block, onDeviceControl),
            Destination("设置编辑器", SETTINGS_EDITOR_DESCRIPTION, Icons.Rounded.Edit, onSettingsEditor),
            Destination("控制台", "查询与调用系统接口", Icons.Rounded.Terminal, onConsole),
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
                Icon(MiuixIcons.Basic.ArrowRight, contentDescription = null, modifier = Modifier.size(10.dp, 16.dp),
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
