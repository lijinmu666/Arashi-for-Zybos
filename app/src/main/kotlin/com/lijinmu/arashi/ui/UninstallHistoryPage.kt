package com.lijinmu.arashi.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.uninstall.UninstallConfig
import com.lijinmu.arashi.uninstall.UninstallHistoryStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun UninstallHistoryPage(a: ComponentActivity, back: () -> Unit = a::finish) {
    var records by remember { mutableStateOf<List<UninstallHistoryStore.Record>>(emptyList()) }
    var request by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var initialLoading by remember { mutableStateOf(true) }
    var refreshingRequested by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var clearError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var readJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(request) {
        if (clearing) return@LaunchedEffect
        readJob = currentCoroutineContext().job
        loading = true
        try {
            val before = records.lastOrNull()?.id ?: Long.MAX_VALUE
            val batch = withContext(Dispatchers.IO) { UninstallHistoryStore.read(a, before, 101) }
            records = records + batch.take(100)
            hasMore = batch.size > 100
            loadError = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            loadError = error.message ?: "读取记录失败"
        } finally {
            loading = false
            initialLoading = false
            refreshingRequested = false
        }
    }
    fun refreshRecords() {
        if (loading || clearing) return
        refreshingRequested = true
        records = emptyList()
        hasMore = true
        request++
    }
    fun clearRecords() {
        if (clearing) return
        clearing = true
        scope.launch {
            try {
                readJob?.cancelAndJoin()
                val (count, batch) = withContext(Dispatchers.IO) {
                    val count = UninstallHistoryStore.clear(a)
                    count to UninstallHistoryStore.read(a, Long.MAX_VALUE, 101)
                }
                records = batch.take(100)
                hasMore = batch.size > 100
                loadError = null
                clearError = null
                MiuixPages.showMessage(a, "清空完成", "已清空 $count 条管控记录")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                clearError = error.message ?: "清空记录失败"
                MiuixPages.showMessage(a, "清空失败", clearError.orEmpty())
            } finally {
                clearing = false
                loading = false
            }
        }
    }
    ListPage(
        "管控记录", back,
    ) { innerPadding ->
        PullToRefresh(
            isRefreshing = refreshingRequested || (loading && !initialLoading),
            onRefresh = ::refreshRecords,
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
            refreshTexts = listOf("下拉刷新", "松开刷新", "正在刷新", "刷新完成"),
        ) {
            PageList {
                item {
                    IntroCard("记录包管理服务管控的放行与拒绝决定。放行后的执行结果由系统决定")
                }
                item {
                    LoadingTextButton(
                        "清空记录",
                        { confirmClear = true },
                        Modifier.fillMaxWidth(),
                        enabled = records.isNotEmpty() && !loading && !clearing,
                        loading = clearing,
                    )
                }
                items(records, key = { it.id }) { record ->
                    val time = remember(record.time) {
                        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(record.time))
                    }
                    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    if (record.allowed) "允许" else "拒绝",
                                    color = if (record.allowed) Color(0xFF36A866) else Color(0xFFE05252),
                                    style = MiuixTheme.textStyles.title3,
                                )
                                Text(time, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            Text("操作：" + UninstallConfig.operationLabel(record.operation))
                            if (record.operation == UninstallConfig.FREEZE) {
                                val state = when (record.requestedState) {
                                    2 -> "disabled"
                                    3 -> "disabled-user"
                                    4 -> "disabled-until-used"
                                    else -> record.requestedState.toString()
                                }
                                Text("请求状态：$state · 用户：${record.userId}")
                            }
                            Text("目标应用：" + (record.targetName ?: record.targetPackage ?: "未知应用"))
                            if (!record.targetPackage.isNullOrBlank()
                                && record.targetPackage != record.targetName) {
                                Text(record.targetPackage.orEmpty(),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            Text("发起方：" + (record.callerName ?: "进程") + " (" + record.callerUid + ")")
                            if (!record.callerPackage.isNullOrBlank()
                                && record.callerPackage != record.callerName) {
                                Text(record.callerPackage.orEmpty(),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                            if (record.callerPid > 0) Text("发起进程 PID：${record.callerPid}")
                            Text("原因：" + (record.reason ?: "未知"),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                }
                if (records.isEmpty() && !loading && loadError == null) {
                    item { EmptyState("暂无管控记录", Icons.Rounded.History) }
                }
                if (loading) {
                    item { LoadingCard("加载记录") }
                }
                if (loadError != null) {
                    item { InfoCard("读取失败：" + loadError) }
                }
                if (clearError != null) {
                    item { InfoCard("清空失败：" + clearError) }
                }
                if (hasMore && !loading && !clearing && loadError == null) {
                    item {
                        TextButton("加载更多", { request++ }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        // Miuix overlays must share the Scaffold's popup host; siblings have no host.
        MiuixPages.MessageDialog(a)
        OverlayDialog(
            show = confirmClear,
            title = "清空管控记录",
            summary = "确定清空全部管控记录吗？",
            onDismissRequest = { confirmClear = false },
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton("取消", { confirmClear = false }, Modifier.weight(1f))
                TextButton(
                    "清空",
                    {
                        confirmClear = false
                        clearRecords()
                    },
                    Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
