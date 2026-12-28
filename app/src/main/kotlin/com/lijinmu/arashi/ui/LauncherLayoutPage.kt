package com.lijinmu.arashi.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.tools.LauncherLayoutTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference

private enum class LayoutAction(val title: String, val description: String) {
    Export("备份桌面布局", "将所选布局库导出为 SQLite 数据库。读取时会短暂停止桌面，返回主屏幕即可重新加载。"),
    Import("还原桌面布局", "选择桌面数据库备份，覆盖所选布局库。还原前会保存当前数据库快照。"),
    Compact("一键补位", "在每一页内按原顺序填补空位。写入后会打开桌面并核对图标位置。"),
    Undo("撤销上次修改", "使用最近一次写入前的内部数据库快照还原所选布局库。此后对该布局的修改也会被撤销。"),
    Recover("恢复中断事务", "仅恢复因写入异常中断而留下的事务。如果没有中断事务，不会修改布局。"),
}

@Composable
internal fun LauncherLayoutPage(a: ComponentActivity, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf<LauncherLayoutTool.Target?>(null) }
    var selected by rememberSaveable { mutableStateOf("") }
    var targetKey by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var detecting by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<LayoutAction?>(null) }
    var status by rememberSaveable { mutableStateOf("") }
    var failed by rememberSaveable { mutableStateOf(false) }
    val app = a.applicationContext

    fun refresh() {
        if (busy || detecting) return
        detecting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { LauncherLayoutTool.detect(app) } }
            result.onSuccess { found ->
                val key = "${found.packageName()}/${found.versionCode()}/${found.userId()}"
                if (found.openDatabases().size == 1 || targetKey != key || selected !in found.databases()) {
                    selected = found.suggestedDatabase()
                }
                targetKey = key
                target = found
            }.onFailure {
                target = null
                failed = true
                status = it.localizedMessage ?: it.toString()
            }
            detecting = false
        }
    }

    fun perform(block: (LauncherLayoutTool.Target, String) -> LauncherLayoutTool.Result) {
        if (busy) return
        val expected = target
        val database = selected
        val key = targetKey
        if (database.isBlank()) return
        busy = true
        failed = false
        status = ""
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Activity recreation during a document picker must not change the target.
                    val current = expected ?: LauncherLayoutTool.detect(app)
                    check(key == "${current.packageName()}/${current.versionCode()}/${current.userId()}") {
                        "桌面已变化，请重新检测后再试"
                    }
                    check(database in current.databases()) { "布局库已变化，请重新选择" }
                    block(current, database)
                }
            }
            result.onSuccess { status = it.message() }.onFailure {
                failed = true
                status = it.localizedMessage ?: it.toString()
            }
            busy = false
        }
    }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) perform { t, db ->
            val output = java.io.ByteArrayOutputStream()
            val result = LauncherLayoutTool.exportDatabase(app, t, db, output)
            requireNotNull(app.contentResolver.openOutputStream(uri, "wt")) { "无法打开导出文件" }
                .use { output.writeTo(it) }
            result
        }
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform { t, db ->
            requireNotNull(app.contentResolver.openInputStream(uri)) { "无法读取备份文件" }
                .use { LauncherLayoutTool.restoreDatabase(app, t, db, it) }
        }
    }

    LaunchedEffect(Unit) { refresh() }
    BackHandler(enabled = busy || detecting) {}
    val available = target != null && selected in (target?.databases() ?: emptyList()) && !busy && !detecting

    Page(a, "桌面图标工具", back = { if (!busy && !detecting) back() }, overlay = {
        OverlayDialog(
            show = selecting && !busy,
            title = "选择布局数据库",
            onDismissRequest = { selecting = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                target?.databases()?.forEach { name ->
                    ArrowPreference(
                        title = name,
                        summary = when {
                            name == selected && target?.openDatabases()?.contains(name) == true -> "当前选择 · 桌面已打开"
                            name == selected -> "当前选择"
                            target?.openDatabases()?.contains(name) == true -> "桌面已打开"
                            else -> null
                        },
                        onClick = { selected = name; selecting = false; status = ""; failed = false },
                    )
                }
                TextButton("取消", { selecting = false }, Modifier.fillMaxWidth())
            }
        }
        val action = pending
        OverlayDialog(
            show = action != null && !busy,
            title = action?.title.orEmpty(),
            summary = action?.description.orEmpty(),
            onDismissRequest = { pending = null },
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton("取消", { pending = null }, Modifier.weight(1f))
                TextButton("确定", {
                    pending = null
                    when (action) {
                        LayoutAction.Export -> exportPicker.launch("Arashi-layout-${selected.removeSuffix(".db")}-${System.currentTimeMillis()}.db")
                        LayoutAction.Import -> importPicker.launch(arrayOf("*/*"))
                        LayoutAction.Compact -> perform { t, db -> LauncherLayoutTool.compact(app, t, db) }
                        LayoutAction.Undo -> perform { t, db -> LauncherLayoutTool.undo(app, t, db) }
                        LayoutAction.Recover -> perform { t, db -> LauncherLayoutTool.recoverInterrupted(app, t, db) }
                        null -> Unit
                    }
                }, Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
            }
        }
        OverlayDialog(show = busy || detecting, title = "正在处理", onDismissRequest = {}) {
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator("正在处理桌面布局")
            }
        }
    }) {
        Group("桌面状态") {
            ArrowPreference(
                title = if (target == null) "检测桌面与 Root 权限" else "重新检测桌面",
                summary = target?.let { "${it.packageName()} · ${it.versionName()}" } ?: "仅支持 Root",
                enabled = !busy && !detecting,
                onClick = { refresh() },
            )
            ArrowPreference(
                title = "布局数据库",
                summary = selected.ifBlank { "请选择正在使用的布局库" },
                enabled = target != null && !busy && !detecting,
                onClick = { selecting = true },
            )
        }
        InfoCard("如果存在多个布局库，请选择需要操作的学习模式。工具不会修改其他布局库。")
        Group("布局管理") {
            ArrowPreference(title = "备份桌面布局", summary = "导出 SQLite 数据库文件",
                enabled = available, onClick = { pending = LayoutAction.Export })
            ArrowPreference(title = "还原桌面布局", summary = "从数据库文件还原布局",
                enabled = available, onClick = { pending = LayoutAction.Import })
            ArrowPreference(title = "一键补位", summary = "在每一页内整理空位",
                enabled = available, onClick = { pending = LayoutAction.Compact })
        }
        Group("回滚与恢复") {
            ArrowPreference(title = "撤销上次修改", summary = "恢复写入前的内部快照",
                enabled = available, onClick = { pending = LayoutAction.Undo })
            ArrowPreference(title = "恢复中断事务", summary = "修复异常中断的数据库替换",
                enabled = available, onClick = { pending = LayoutAction.Recover })
        }
        if (status.isNotEmpty()) IntroCard(status, warning = failed)
        InfoCard("请使用同设备、同桌面版本的数据库备份。还原会覆盖所选布局库，请妥善保存备份。")
    }
}
