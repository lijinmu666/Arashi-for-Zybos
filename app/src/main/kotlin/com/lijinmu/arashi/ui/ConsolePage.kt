package com.lijinmu.arashi.ui

import android.app.Activity
import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class ConsoleSection { Display, Status, Apps, Pages, Packages }

@Composable
private fun ConsoleRow(title: String, actions: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body1)
        actions()
    }
}

@Composable
private fun ConsoleResult(running: Boolean, output: String) {
    if (!running && output.isEmpty()) return
    androidx.compose.foundation.text.selection.SelectionContainer {
        Text(
            if (running) "正在执行…" else output,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
    }
}

@Composable
internal fun ZybosConsolePage(a: ComponentActivity, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var output by rememberSaveable { mutableStateOf("") }
    var resultSection by rememberSaveable { mutableStateOf<ConsoleSection?>(null) }
    var showApps by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf("") }
    var pagePackage by rememberSaveable { mutableStateOf("") }
    var pageClass by rememberSaveable { mutableStateOf("") }
    var apkPath by rememberSaveable { mutableStateOf("") }
    var packageName by rememberSaveable { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppPickerFilter.USER) }
    val apps = rememberAppPickerData(a) {
        val manager = a.packageManager
        manager.getInstalledApplications(0).map { info ->
            BackgroundChoice(info.packageName,
                runCatching { info.loadLabel(manager).toString() }.getOrDefault(info.packageName),
                (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0)
        }.sortedBy { it.label.lowercase() }
    }

    fun execute(
        section: ConsoleSection,
        title: String,
        transaction: Int,
        arguments: String = "",
        booleanResult: Boolean = false,
        submittedResult: Boolean = false,
        argumentsProvider: (() -> String)? = null,
    ) {
        if (running) return
        resultSection = section
        output = ""
        running = true
        scope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.lijinmu.arashi.tools.ZybosConsole.call(transaction, argumentsProvider?.invoke() ?: arguments) }
            }
            output = result.fold(
                onSuccess = { raw ->
                    val value = Regex("Parcel\\(\\s*00000000\\s+([0-9a-fA-F]{8})").find(raw)?.groupValues?.get(1)
                    if (submittedResult) {
                        "$title\n请求已提交，请检查应用的实际状态。\n$raw"
                    } else if (booleanResult && value != null) {
                        "$title\n结果为 " + if (value == "00000000") "否" else "是"
                    } else "$title\n$raw"
                },
                onFailure = { "$title\n执行失败\n" + (it.message ?: it.toString()) },
            )
            running = false
        }
    }

    val display: @Composable () -> Unit = {
        Group("显示") {
            ConsoleRow("阅读模式") {
                TextButton("开启", {
                    execute(ConsoleSection.Display, "开启阅读模式", 35, "i32 1")
                }, enabled = !running)
                TextButton("关闭", {
                    execute(ConsoleSection.Display, "关闭阅读模式", 35, "i32 0")
                }, enabled = !running)
            }
            ConsoleRow("夜间显示") {
                TextButton("开启", {
                    execute(ConsoleSection.Display, "开启夜间显示", 18, "i32 1")
                }, enabled = !running)
                TextButton("关闭", {
                    execute(ConsoleSection.Display, "关闭夜间显示", 18, "i32 0")
                }, enabled = !running)
            }
            if (resultSection == ConsoleSection.Display) ConsoleResult(running, output)
        }
    }

    val status: @Composable () -> Unit = {
        Group("状态查询") {
            val checks = listOf(
                "阅读模式是否开启" to 36,
                "夜间显示是否开启" to 21,
                "ADB 是否开启" to 37,
                "是否禁止安装应用" to 3,
            )
            for ((title, transaction) in checks) {
                ConsoleRow(title) {
                    TextButton("查询", {
                        execute(ConsoleSection.Status, title, transaction, booleanResult = true)
                    }, enabled = !running)
                }
            }
            if (resultSection == ConsoleSection.Status) ConsoleResult(running, output)
        }
    }

    val appControl: @Composable () -> Unit = {
        Group("应用管控") {
            val selectedApp = apps.choices.firstOrNull { it.packageName == selected }
            val selectionSummary = when {
                selectedApp != null && selectedApp.label != selected -> "${selectedApp.label} · $selected"
                selected.isNotEmpty() -> selected
                else -> "尚未选择"
            }
            ArrowPreference(
                title = "选择应用",
                summary = selectionSummary,
                enabled = !running,
                onClick = { showApps = true },
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton("查询是否在禁止列表", {
                    execute(
                        ConsoleSection.Apps, "查询 $selected", 1,
                        com.lijinmu.arashi.tools.ZybosConsole.packageArgument(selected),
                        booleanResult = true,
                    )
                }, modifier = Modifier.fillMaxWidth(), enabled = !running && selected.isNotEmpty())
                if (resultSection == ConsoleSection.Apps) ConsoleResult(running, output)
                Text(
                    "覆盖后仅保留所选应用。清空会移除全部条目。实际拦截效果由系统决定。",
                    modifier = Modifier.padding(top = 8.dp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                )
                TextButton("用所选应用覆盖禁止列表", {
                    execute(
                        ConsoleSection.Apps, "设置禁止列表", 4,
                        "i32 1 " + com.lijinmu.arashi.tools.ZybosConsole.packageArgument(selected),
                    )
                }, modifier = Modifier.fillMaxWidth(), enabled = !running && selected.isNotEmpty())
                TextButton("清空禁止列表", {
                    execute(ConsoleSection.Apps, "清空禁止列表", 4, "i32 0")
                }, modifier = Modifier.fillMaxWidth(), enabled = !running)
            }
        }
    }

    val pageControl: @Composable () -> Unit = {
        Group("页面管控") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextField(
                    value = pagePackage, onValueChange = { pagePackage = it },
                    modifier = Modifier.fillMaxWidth(), label = "应用包名",
                    singleLine = true, enabled = !running,
                )
                TextField(
                    value = pageClass, onValueChange = { pageClass = it },
                    modifier = Modifier.fillMaxWidth(), label = "Activity 类名（完整类名或 .开头）",
                    singleLine = true, enabled = !running,
                )
                Text(
                    "使用系统的页面禁止列表，按类名包含匹配。覆盖后仅保留输入的页面；清空会移除全部条目。系统重启或策略更新后可能重置。",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                )
                TextButton("查询页面是否被禁止", {
                    val pkg = pagePackage.trim()
                    val cls = pageClass.trim()
                    execute(ConsoleSection.Pages, "查询页面 $cls", 2, booleanResult = true,
                        argumentsProvider = { com.lijinmu.arashi.tools.ZybosConsole.classArgument(pkg, cls) })
                }, Modifier.fillMaxWidth(), enabled = !running && pagePackage.isNotBlank() && pageClass.isNotBlank())
                TextButton("用此页面覆盖禁止列表", {
                    val pkg = pagePackage.trim()
                    val cls = pageClass.trim()
                    execute(ConsoleSection.Pages, "禁止页面 $cls", 5,
                        argumentsProvider = { "i32 1 " + com.lijinmu.arashi.tools.ZybosConsole.classArgument(pkg, cls) })
                }, Modifier.fillMaxWidth(), enabled = !running && pagePackage.isNotBlank() && pageClass.isNotBlank())
                TextButton("清空页面禁止列表", {
                    execute(ConsoleSection.Pages, "清空页面禁止列表", 5, "i32 0")
                }, Modifier.fillMaxWidth(), enabled = !running)
                if (resultSection == ConsoleSection.Pages) ConsoleResult(running, output)
            }
        }
    }

    val packageControl: @Composable () -> Unit = {
        Group("静默装卸") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextField(
                    value = apkPath, onValueChange = { apkPath = it },
                    modifier = Modifier.fillMaxWidth(), label = "APK 绝对路径",
                    singleLine = true, enabled = !running,
                )
                TextField(
                    value = packageName, onValueChange = { packageName = it },
                    modifier = Modifier.fillMaxWidth(), label = "应用包名（卸载必填，安装选填）",
                    singleLine = true, enabled = !running,
                )
                Text(
                    "路径需能被系统服务读取，建议使用 /data/media/0/…；/sdcard/… 可能不可用。卸载会删除所有用户的应用及数据。装卸结果以实际应用状态为准。",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                )
                TextButton("静默安装", {
                    val path = apkPath.trim()
                    val pkg = packageName.trim()
                    execute(ConsoleSection.Packages, "静默安装 $path", 25, submittedResult = true,
                        argumentsProvider = { com.lijinmu.arashi.tools.ZybosConsole.installArguments(path, pkg) })
                }, Modifier.fillMaxWidth(), enabled = !running && apkPath.isNotBlank())
                TextButton("静默卸载", {
                    val pkg = packageName.trim()
                    execute(ConsoleSection.Packages, "静默卸载 $pkg", 24, submittedResult = true,
                        argumentsProvider = { com.lijinmu.arashi.tools.ZybosConsole.uninstallArguments(pkg) })
                }, Modifier.fillMaxWidth(), enabled = !running && packageName.isNotBlank())
                if (resultSection == ConsoleSection.Packages) ConsoleResult(running, output)
            }
        }
    }

    Page(a, "控制台", back) {
        Text(
            "需要 Root · 适配 AIbangOS 9.1.2。系统 Hook 可能影响查询和执行结果。",
            modifier = Modifier.padding(horizontal = 12.dp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
        AdaptiveSections(first = {
            display()
            status()
            packageControl()
        }, second = {
            appControl()
            pageControl()
        })
    }
    OverlayDialog(show = showApps, title = "选择应用", onDismissRequest = { showApps = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppSearchBar(query = query, onQueryChange = { query = it }, label = "搜索应用名或包名")
            AppPickerFilterTags(filter, { filter = it })
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                state = rememberSearchListState(query, filter),
            ) {
                items(apps.choices.filter {
                    filter.matches(if (it.isSystem == true) 2 else 1, it.packageName == selected) &&
                        (query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true))
                }, key = { it.packageName }) { choice ->
                    AppPickerCheckbox(
                        checked = choice.packageName == selected,
                        onCheckedChange = { selected = choice.packageName; showApps = false },
                        title = choice.label,
                        summary = choice.packageName,
                        icon = remember(choice.packageName) { appPickerIcon(a.packageManager, choice.packageName) },
                    )
                }
            }
            TextButton("取消", { showApps = false })
        }
    }
}
