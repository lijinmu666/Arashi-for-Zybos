package com.lijinmu.arashi.ui

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.tools.DeviceFreezeMode
import com.lijinmu.arashi.tools.QuickCommandController
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog

internal const val DEVICE_CONTROL_DESCRIPTION = "控制系统管控和云控组件"

@Composable
internal fun QuickCommandItem(title: String, summary: String? = null, action: () -> Unit) =
    BasicComponent(title = title, summary = summary, onClick = action)

internal data class QuickOption(
    val label: String,
    val primary: Boolean = false,
    val execute: (QuickCommandController.Completion) -> Unit,
)
internal data class QuickAction(val title: String, val options: List<QuickOption>, val successMessageOnly: Boolean = false)

@Composable
internal fun QuickActionDialog(
    selected: QuickAction?,
    running: Boolean,
    dismiss: () -> Unit,
    execute: (QuickOption) -> Unit,
) {
    // Keep the last visible content intact while the overlay animates out.
    val visible = selected != null
    val current = selected?.let { it to running }
    var retained by remember { mutableStateOf(current) }
    SideEffect {
        if (current != null) retained = current
    }
    val displayed = current ?: retained
    OverlayDialog(
        show = visible,
        title = displayed?.first?.title.orEmpty(),
        onDismissRequest = { if (!running) dismiss() },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (displayed?.second == true) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    top.yukonga.miuix.kmp.basic.CircularProgressIndicator()
                    Text("正在处理…")
                }
            } else {
                displayed?.first?.options?.forEach { option ->
                    val onClick = { if (visible && !running) execute(option) }
                    val modifier = Modifier.fillMaxWidth()
                    if (option.primary) {
                        TextButton(option.label, onClick, modifier, colors = ButtonDefaults.textButtonColorsPrimary())
                    } else {
                        TextButton(option.label, onClick, modifier)
                    }
                }
            }
        }
    }
}

private val deviceControlComponents = mapOf(
    "PadMs" to listOf("com.zuoyebang.padms", "com.zuoyebang.iot.padms"),
    "ZpReport" to listOf("com.zuoyebang.iot.pad.zpreport"),
    "系统升级" to listOf("com.zuoyebang.iot.zp.lib.ota.server"),
    "管控服务" to listOf("com.zuoyebang.iot.pad.supervise"),
    "护眼中心" to listOf("com.zuoyebang.iot.pad.zpeyecare"),
    "应用商店" to listOf("com.zuoyebang.iot.pad.appstore"),
    "学习网站" to listOf("com.zuoyebang.iot.pad.zplearningwebsite"),
    "日志服务" to listOf("com.zuoyebang.iot.zlog"),
    "SlardarOsClient" to listOf("com.bytedance.os.slardar"),
    "Robust" to listOf("com.tct.robust"),
)

@Suppress("DEPRECATION")
private fun installedDeviceControlComponents(pm: PackageManager, knownPackages: Set<String>): Map<String, List<String>> {
    val systemPackages = pm.getInstalledApplications(
        PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
    ).map { it.packageName }.toSet() + knownPackages

    return deviceControlComponents.mapValues { (title, candidates) ->
        val installed = candidates.filter { target ->
            target.substringBefore('/') in systemPackages &&
                ('/' !in target || try {
                    pm.getActivityInfo(
                        requireNotNull(ComponentName.unflattenFromString(target)),
                        PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
                    )
                    true
                } catch (_: PackageManager.NameNotFoundException) {
                    target.substringBefore('/') in knownPackages
                })
        }
        if (title == "PadMs" && installed.isEmpty()) {
            systemPackages.filter { it.contains("padms", ignoreCase = true) }.sorted()
        } else {
            installed
        }
    }.filterValues { it.isNotEmpty() }
}

private fun isDeviceControlTargetFrozen(pm: PackageManager, target: String): Boolean {
    try {
        pm.getApplicationInfo(target.substringBefore('/'), 0)
    } catch (_: PackageManager.NameNotFoundException) {
        // Hidden applications remain in the uninstalled-inclusive picker list.
        return true
    }
    val state = try {
        if ('/' in target) {
            pm.getComponentEnabledSetting(requireNotNull(ComponentName.unflattenFromString(target)))
        } else {
            pm.getApplicationEnabledSetting(target)
        }
    } catch (_: IllegalArgumentException) {
        return false
    } catch (_: SecurityException) {
        return false
    }
    return state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
        state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
        state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
}

@Composable
internal fun DeviceControlPage(a: ComponentActivity, back: () -> Unit, onFreezeApps: () -> Unit) {
    val commands = remember(a) { QuickCommandController(a) }
    var selected by remember { mutableStateOf<QuickAction?>(null) }
    var running by remember { mutableStateOf(false) }
    Page(a, "管控和云控", back, overlay = {
        QuickActionDialog(selected, running, { selected = null }) { option ->
            if (!running) {
                running = true
                option.execute(QuickCommandController.Completion { success, output ->
                    running = false
                    selected = null
                    MiuixPages.showMessage(a, if (success) "执行完毕" else "执行失败", output)
                })
            }
        }
    }) {
        IntroCard(DEVICE_CONTROL_DESCRIPTION)
        Group("应用") {
            QuickCommandItem("冻结 / 解冻", "冻结或解冻作业帮的系统组件", onFreezeApps)
            QuickCommandItem("桌面 ErrorActivity", "使用 disable 禁用桌面的错误页面，需要 Root 权限") {
                selected = QuickAction("桌面 ErrorActivity", listOf(
                    QuickOption("禁用", primary = true) { done ->
                        commands.run("禁用桌面 ErrorActivity",
                            com.lijinmu.arashi.tools.LauncherErrorActivityCommands.command(false), done)
                    },
                    QuickOption("启用") { done ->
                        commands.run("启用桌面 ErrorActivity",
                            com.lijinmu.arashi.tools.LauncherErrorActivityCommands.command(true), done)
                    },
                ))
            }
        }
    }
}

private data class FreezeChoice(
    val title: String,
    val targets: List<String>,
    val frozen: Boolean,
)

@Composable
internal fun FreezeAppsPage(a: ComponentActivity, back: () -> Unit) {
    val commands = remember(a) { QuickCommandController(a) }
    val rootAvailable = rememberRootAvailable(a)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var showOperation by remember { mutableStateOf(false) }
    var componentAction by remember { mutableStateOf<QuickAction?>(null) }
    val apps = rememberAppPickerData(a) {
        val pm = a.packageManager
        installedDeviceControlComponents(pm, QuickCommandController.listKnownPackages(a)).map { (title, targets) ->
            FreezeChoice(title, targets, targets.any { isDeviceControlTargetFrozen(pm, it) })
        }.sortedBy { !it.frozen }
    }
    var checkedComponents by remember(apps.generation) {
        mutableStateOf(apps.choices.filter { it.frozen }.map { it.title }.toSet())
    }
    val visible = apps.choices.filter { app ->
        val matchesFilter = when (filter) {
            1 -> app.frozen
            2 -> !app.frozen
            else -> true
        }
        matchesFilter && (query.isBlank() || app.title.contains(query, true) ||
            app.targets.any { it.substringBefore('/').contains(query, true) })
    }
    val selectionScope = if (query.isBlank()) apps.choices else visible
    val hasSelectionInScope = selectionScope.any { it.title in checkedComponents }
    val ready = !apps.loading && componentAction == null
    val canExecute = ready && checkedComponents.isNotEmpty()

    fun setComponentsFrozen(freeze: Boolean) {
        if (componentAction != null || checkedComponents.isEmpty()) return
        val freshComponents = apps.choices.associate { it.title to it.targets }
        val freezeMode = DeviceFreezeMode.effective(a, rootAvailable)
        val action = if (freeze) "冻结" else "解冻"
        val commandsByItem = checkedComponents.map { title ->
            val attempts = freshComponents[title].orEmpty().joinToString("\n") { target ->
                freezeMode.attempt(target, freeze)
            }
            "item_ok=0\n$attempts\n" +
                """if [ "${'$'}item_ok" -eq 0 ]; then printf '%s\n' '$title：${action}失败'; failed=1; fi"""
        }
        val rootCheck = if (freeze && (freezeMode == DeviceFreezeMode.SYSTEM || freezeMode == DeviceFreezeMode.HIDDEN)) {
            """if [ "$(id -u)" != 0 ]; then printf '%s\n' '禁用和隐藏需要 Root 权限'; exit 1; fi""" + "\n"
        } else {
            ""
        }
        val script = commandsByItem.joinToString("\n", prefix = rootCheck + "failed=0\n", postfix = "\nexit \$failed")
        showOperation = false
        val count = checkedComponents.size
        componentAction = QuickAction(action, emptyList())
        commands.run(action, script, QuickCommandController.Completion { success, output ->
            componentAction = null
            apps.refresh()
            if (success) {
                scope.launch { snackbar.showSnackbar("已${action} ${count} 个应用") }
            } else {
                MiuixPages.showMessage(a, "执行失败", output)
            }
        })
    }

    ListPage(
        "冻结 / 解冻", back,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
                Row(Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        if (hasSelectionInScope) "反选" else "全选",
                        {
                            val scopeTitles = selectionScope.mapTo(mutableSetOf()) { it.title }
                            checkedComponents = (checkedComponents - scopeTitles) + (scopeTitles - checkedComponents)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = ready && selectionScope.isNotEmpty(),
                    )
                    TextButton(
                        "取消",
                        { checkedComponents = emptySet() },
                        modifier = Modifier.weight(1f),
                        enabled = canExecute,
                    )
                    TextButton(
                        "完成",
                        { showOperation = true },
                        modifier = Modifier.weight(1f),
                        enabled = canExecute,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    ) { padding ->
        AppPickerRefreshList(
            data = apps,
            query = query,
            onQueryChange = { query = it },
            filter = filter,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
        ) {
            if (query.isBlank()) item {
                IntroCard("这里包括了作业帮的系统组件，你可以选择冻结或解冻它们。请选择要操作的应用")
            }
            item {
                AppPickerFilterTags(listOf("全部", "已冻结", "未冻结"), filter) { filter = it }
            }
            item {
                val hiddenCount = checkedComponents.size - visible.count { it.title in checkedComponents }
                val extra = if (query.isNotBlank() && hiddenCount > 0) " · 含未显示的 ${hiddenCount} 项" else ""
                AppPickerStatus("已选择 ${checkedComponents.size} 项$extra")
            }
            items(visible, key = { it.title }) { app ->
                val packageName = app.targets.first().substringBefore('/')
                val icon = remember(packageName, apps.generation) {
                    appPickerIcon(a.packageManager, packageName)
                }
                AppPickerCheckbox(
                    checked = app.title in checkedComponents,
                    onCheckedChange = { checked ->
                        if (ready) {
                            checkedComponents = if (checked) checkedComponents + app.title
                                else checkedComponents - app.title
                        }
                    },
                    title = app.title,
                    summary = packageName,
                    icon = icon,
                )
            }
            if (!apps.loading && apps.error == null && visible.isEmpty()) item { EmptyState("未找到匹配的系统组件") }
        }
        MiuixPages.MessageDialog(a)
        OverlayDialog(show = showOperation, onDismissRequest = { showOperation = false }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton("解冻", { setComponentsFrozen(false) }, Modifier.weight(1f), enabled = canExecute)
                TextButton(
                    "冻结", { setComponentsFrozen(true) }, Modifier.weight(1f),
                    enabled = canExecute, colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
        QuickActionDialog(componentAction, componentAction != null, {}) {}
    }
}
