package com.lijinmu.arashi.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.tools.QuickCommandController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val SHOW_EXTRA_SETTINGS_EDITOR_ITEMS = false
internal const val SETTINGS_EDITOR_DESCRIPTION = "系统设置和属性修改"

private data class EditorToggle(val title: String, val key: String, val system: Boolean, val warning: String? = null)

@Composable
internal fun SettingsEditorPage(
    a: ComponentActivity,
    back: () -> Unit,
    onZybosEnv: () -> Unit,
) {
    val commands = remember(a) { QuickCommandController(a) }
    var selected by remember { mutableStateOf<EditorToggle?>(null) }
    var showToggle by remember { mutableStateOf(false) }
    var showLearningAppsNotice by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    val setting = selected
    var commandAction by remember { mutableStateOf<QuickAction?>(null) }

    LaunchedEffect(showToggle, setting) {
        if (showToggle && setting != null) {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (setting.system) Settings.System.getString(a.contentResolver, setting.key)
                    else Settings.Global.getString(a.contentResolver, setting.key)
                }
            }
            checked = result.getOrNull() == "1"
            ready = true
        }
    }

    fun openToggle(title: String, key: String, system: Boolean = false, warning: String? = null) {
        ready = false
        checked = false
        selected = EditorToggle(title, key, system, warning)
        val learningApps = key == "zyb_suyang_enabled" || key == "zyb_selected_app_enabled"
        showLearningAppsNotice = learningApps && !FeatureNotice.LEARNING_APPS.isSuppressed(a)
        showToggle = !showLearningAppsNotice
    }

    Page(a, "设置编辑器", back, overlay = {
        FeatureNoticeDialog(a, FeatureNotice.LEARNING_APPS.takeIf { showLearningAppsNotice }) {
            showLearningAppsNotice = false
            showToggle = true
        }
        QuickActionDialog(commandAction, running, { commandAction = null }) { option ->
            if (!running) {
                running = true
                option.execute(QuickCommandController.Completion { success, output ->
                    running = false
                    val message = if (success && commandAction?.successMessageOnly == true) "" else output
                    commandAction = null
                    MiuixPages.showMessage(a, if (success) "执行完毕" else "执行失败", message)
                })
            }
        }
        OverlayDialog(
            show = showToggle,
            title = setting?.title.orEmpty(),
            onDismissRequest = { if (!running) showToggle = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val warning = setting?.warning
                if (warning != null) {
                    Text(
                        warning,
                        style = MiuixTheme.textStyles.body2,
                        color = warningColor(),
                    )
                }
                if (setting != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(
                                if (setting.system) "SYSTEM" else "GLOBAL",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Text(
                                setting.key,
                                modifier = Modifier.clickable(enabled = showToggle && !running, onClickLabel = "复制键名") {
                                    val namespace = if (setting.system) "system" else "global"
                                    a.getSystemService(android.content.ClipboardManager::class.java)
                                        ?.setPrimaryClip(android.content.ClipData.newPlainText(
                                            "设置键名", "$namespace ${setting.key}",
                                        ))
                                }.padding(vertical = 6.dp),
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            )
                            if (!ready) Text("正在读取…", style = MiuixTheme.textStyles.footnote1)
                        }
                        Switch(
                            checked = checked,
                            enabled = showToggle && ready && !running,
                            onCheckedChange = { checked = it },
                            modifier = Modifier.semantics {
                                contentDescription = if (setting.key == "control_panelbar") "禁用下拉面板" else setting.title
                            },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        "取消",
                        { if (!running) showToggle = false },
                        Modifier.weight(1f),
                        enabled = !running,
                    )
                    TextButton(
                        if (running) "正在写入…" else "确定",
                        {
                            if (showToggle && setting != null && ready && !running) {
                                running = true
                                commands.writeSettingsToggle(setting.title, setting.key, setting.system, checked) { success, output ->
                                    running = false
                                    showToggle = false
                                    MiuixPages.showMessage(a, if (success) "执行完毕" else "执行失败", output)
                                }
                            }
                        },
                        Modifier.weight(1f),
                        enabled = showToggle && ready && !running,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }) {
        IntroCard("集成了作业帮系统的自定义设置和属性")
        AdaptiveSections(first = {
            Group("系统功能") {
                QuickCommandItem("USB 调试") {
                    openToggle("USB 调试", "adb_enabled")
                }
                QuickCommandItem("启用自由窗口模式") {
                    openToggle("启用自由窗口模式", "enable_freeform_support")
                }
            }
            Group("管控") {
                QuickCommandItem("启用素养") {
                    openToggle("启用素养", "zyb_suyang_enabled", system = true)
                }
                QuickCommandItem("启用精选应用") {
                    openToggle("启用精选应用", "zyb_selected_app_enabled", system = true)
                }
                // Keep these settings available in source while their entries are hidden.
                if (SHOW_EXTRA_SETTINGS_EDITOR_ITEMS) {
                    QuickCommandItem("息屏关闭 WLAN") {
                        openToggle("息屏关闭 WLAN", "zyb_power_screen_off_wifi")
                    }
                    QuickCommandItem("三指下拉截屏") {
                        openToggle("三指下拉截屏", "zyb_three_pointer_touch_screenshot")
                    }
                }
            }
        }, second = {
            Group("厂商功能") {
                QuickCommandItem("启用投屏功能") {
                    val title = "启用投屏功能"
                    commandAction = QuickAction(title, listOf(true, false).map { enabled ->
                        QuickOption(if (enabled) "开启" else "关闭") { done ->
                            val command =
                            "settings put global wifi_display_on ${if (enabled) 1 else 0} && am broadcast --user current -a com.android.systemui.cast.${if (enabled) "Add" else "Remove"} -p com.android.systemui"
                            commands.run(title, command, done)
                        }
                    })
                }
                QuickCommandItem("截屏音效") {
                    openToggle("截屏音效", "zyb_screenshot_sounds_enabled")
                }
                QuickCommandItem("认证型 WLAN") {
                    openToggle(
                        "认证型 WLAN", "zyb_captiveportal_enabled", system = true,
                        warning = "该设置跟随家长端「认证型 WiFi」管控，如果在这里干预可能会稍后被管控服务写回原值。",
                    )
                }
                QuickCommandItem("禁用下拉面板") {
                    openToggle("禁用下拉面板", "control_panelbar")
                }
                Link("环境控制", "切换作业帮系统环境") {
                    onZybosEnv()
                }
            }
        })
    }
}

@Composable
internal fun ZybosEnvPage(a: ComponentActivity, back: () -> Unit = a::finish) = Page(a, "环境控制", back) {
    val environments = listOf("PRODUCTION", "TEST", "MOCK")
    var original by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var environment by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var showTools by remember { mutableStateOf(false) }
    var tips by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(original == null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun accept(config: com.lijinmu.arashi.tools.ZybosEnvConfig) {
        original = config.json
        environment = environments.indexOf(config.environment)
        error = null
    }
    LaunchedEffect(Unit) {
        if (original == null) {
            busy = true
            try {
                accept(withContext(Dispatchers.IO) { com.lijinmu.arashi.tools.ZybosEnvController.readConfig(a) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "无法读取环境配置"
            } finally {
                busy = false
            }
        }
    }
    IntroCard("更改环境会影响登录和激活，请谨慎操作。重启应用或系统后生效。", warning = true)
    if (busy) LoadingCard("读取或写入环境配置")
    if (error != null) InfoCard("操作失败：${error.orEmpty()}")
    Group("环境配置") {
        OverlayDropdownPreference(
            items = environments,
            selectedIndex = environment,
            title = "环境",
            enabled = !busy && original != null,
            onSelectedIndexChange = { environment = it },
        )
        SwitchPreference(
            checked = showTools,
            onCheckedChange = { showTools = it },
            title = "启用作业帮调试工具悬浮窗",
            enabled = !busy && original != null,
        )
        SwitchPreference(
            checked = tips,
            onCheckedChange = { tips = it },
            title = "启用tips环境",
            enabled = !busy && original != null,
        )
    }
    TextButton(
        "应用并写入",
        {
            val base = original
            if (!busy && base != null) {
                busy = true
                val selectedEnv = environments[environment]
                val selectedTools = showTools
                val selectedTips = tips
                scope.launch {
                    try {
                        accept(withContext(Dispatchers.IO) { com.lijinmu.arashi.tools.ZybosEnvController.applyConfig(a, base, selectedEnv, selectedTools, selectedTips) })
                        MiuixPages.showMessage(a, "", "写入完毕")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message ?: "写入失败"
                        MiuixPages.showMessage(a, "写入失败", error.orEmpty())
                    } finally {
                        busy = false
                    }
                }
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !busy && original != null,
        colors = ButtonDefaults.textButtonColorsPrimary(),
    )
    TextButton(
        "查看当前配置",
        {
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        val json = withContext(Dispatchers.IO) { com.lijinmu.arashi.tools.ZybosEnvController.readFormattedProperty(a) }
                        MiuixPages.showDetails(a, "当前环境配置", json)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        MiuixPages.showMessage(a, "读取失败", failure.message ?: "无法读取环境配置")
                    } finally {
                        busy = false
                    }
                }
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !busy,
    )
    TextButton(
        "重置为默认",
        {
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        accept(withContext(Dispatchers.IO) { com.lijinmu.arashi.tools.ZybosEnvController.resetConfig(a) })
                        showTools = false
                        tips = false
                        MiuixPages.showMessage(a, "", "已重置为默认")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = failure.message ?: "重置失败"
                        MiuixPages.showMessage(a, "重置失败", error.orEmpty())
                    } finally {
                        busy = false
                    }
                }
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !busy,
    )
}
