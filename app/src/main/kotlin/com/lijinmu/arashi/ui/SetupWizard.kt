package com.lijinmu.arashi.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lijinmu.arashi.Main
import com.lijinmu.arashi.tools.QuickCommandController
import com.lijinmu.arashi.xposed.HookScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class Step(val title: String) {
    Welcome("欢迎使用 Arashi"), Activation("启用 Arashi 模块"),
    Scopes("选择作用域"), Permission("授予 Root 权限"), Done("设置完成")
}

@Composable
internal fun LaunchPage(a: Main) {
    val prefs = remember(a) { a.getSharedPreferences("first_run", Context.MODE_PRIVATE) }
    // Older versions have no onboarding flag. Remember the initial decision across updates.
    var finished by remember(a) {
        val done = if (prefs.contains("finished")) prefs.getBoolean("finished", false)
        else {
            val info = a.packageManager.getPackageInfo(a.packageName, 0)
            val upgraded = info.lastUpdateTime > info.firstInstallTime
            prefs.edit().putBoolean("finished", upgraded).apply()
            upgraded
        }
        mutableStateOf(done)
    }
    if (finished) MainNavigationPage(a)
    else SetupWizard(a) {
        prefs.edit().remove("step").putBoolean("finished", true).apply()
        finished = true
    }
}

@Composable
private fun SetupWizard(a: Main, finish: () -> Unit) {
    val prefs = remember(a) { a.getSharedPreferences("first_run", Context.MODE_PRIVATE) }
    var step by rememberSaveable {
        mutableStateOf(Step.entries.find { it.name == prefs.getString("step", null) } ?: Step.Welcome)
    }
    LaunchedEffect(step) { prefs.edit().putString("step", step.name).apply() }
    var skippedModule by rememberSaveable { mutableStateOf(prefs.getBoolean("skip_module", false)) }
    var snapshot by remember { mutableStateOf<HookScopes.Snapshot?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var resumed by remember { mutableStateOf(false) }
    var root by remember { mutableStateOf<Boolean?>(null) }
    var requesting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            if (event == Lifecycle.Event.ON_PAUSE) resumed = false
        }
        a.lifecycle.addObserver(observer)
        onDispose { a.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(step, resumed, refresh) {
        if (!resumed || step !in listOf(Step.Activation, Step.Scopes, Step.Done)) return@LaunchedEffect
        snapshot = null
        // The service listener may bind shortly after the activity resumes.
        repeat(4) {
            val result = withContext(Dispatchers.IO) { HookScopes.read(a) }
            if (result.scopeKnown || it == 3) {
                snapshot = result
                return@LaunchedEffect
            }
            delay(500)
        }
    }
    fun back() {
        if (!requesting && step != Step.Welcome) {
            step = if (step == Step.Permission && skippedModule) Step.Activation
                else Step.entries[step.ordinal - 1]
        }
    }
    BackHandler(enabled = step != Step.Welcome) { back() }
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Card(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            insideMargin = PaddingValues(20.dp),
            colors = CardDefaults.defaultColors(color = colors.tertiaryContainer, contentColor = colors.onSurface),
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val sign = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(tween(150)) + slideInHorizontally(tween(190)) { sign * it / 9 })
                        .togetherWith(fadeOut(tween(110)) + slideOutHorizontally(tween(160)) { -sign * it / 9 })
                        .using(SizeTransform(clip = false) { _, _ -> tween(190) })
                },
                label = "setupStep",
            ) { page ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val icon = when (page) {
                        Step.Welcome -> Icons.Rounded.Home
                        Step.Activation -> Icons.Rounded.Extension
                        Step.Scopes -> Icons.Rounded.FactCheck
                        Step.Permission -> Icons.Rounded.Shield
                        Step.Done -> Icons.Rounded.CheckCircle
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(44.dp).background(colors.primary.copy(alpha = 0.12f), CircleShape),
                            contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp), tint = colors.primary)
                        }
                        Text(page.title, style = MiuixTheme.textStyles.title3)
                    }
                    val state = snapshot
                    val connected = state?.scopeKnown == true
                    val selected = state?.selectedPackages.orEmpty()
                    val framework = "system" in selected
                    fun advance(next: Step) {
                        if (step == page && !requesting) {
                            if (page == Step.Activation) {
                                skippedModule = next == Step.Permission
                                prefs.edit().putBoolean("skip_module", skippedModule).apply()
                            }
                            step = next
                        }
                    }
                    @Composable
                    fun primary(label: String, action: () -> Unit) {
                        TextButton(label, action, Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColorsPrimary())
                    }
                    when (page) {
                        Step.Welcome -> {
                            Text("先在 LSPosed 中启用模块，选择要使用 Hook 的应用，再按需授权。你也可以稍后再设置。")
                            primary("开始设置") { advance(Step.Activation) }
                            TextButton("跳过向导", { if (step == page) finish() })
                        }
                        Step.Activation -> {
                            Text("打开 LSPosed 管理器，在「模块」中找到 Arashi，打开「启用模块」，然后返回这里。")
                            Text(when {
                                state == null -> "正在连接 LSPosed…"
                                connected -> "已连接 LSPosed，模块已激活"
                                else -> "尚未连接。若已启用，请重新打开 Arashi。"
                            }, color = colors.primary)
                            if (connected) primary("选择作用域") { advance(Step.Scopes) }
                            else if (state != null) primary("重新检测") { refresh++ }
                            if (!connected) TextButton("暂不使用 Hook", { advance(Step.Permission) })
                        }
                        Step.Scopes -> {
                            Text("在 LSPosed 的 Arashi 模块页按需勾选。系统级功能需要「系统框架」，桌面功能只需勾选设备当前使用的桌面。")
                            if (connected) {
                                val names = listOf(
                                    "系统框架" to listOf("system"),
                                    "系统界面" to listOf("com.android.systemui"),
                                    "桌面" to listOf("com.android.launcher3", "com.zuoyebang.iot.pad.launcher14"),
                                    "设置" to listOf("com.android.settings"),
                                    "软件包安装程序" to listOf("com.android.packageinstaller"),
                                    "ZPTCP 服务" to listOf("com.zuoyebang.iot.zptcpservice"),
                                    "网络登录" to listOf("com.android.captiveportallogin"),
                                )
                                Text(names.joinToString("\n") { (name, packages) ->
                                    if (packages.any { it in selected }) "✓  $name" else "○  $name"
                                })
                                if (framework && state?.systemActive != true) Text("已勾选系统框架，请在设置完成后重启设备。")
                            } else Text(if (state == null) "正在读取作用域…" else "无法读取作用域，请检查模块是否已启用。")
                            TextButton("刷新作用域", { refresh++ })
                            primary(if (selected.any { it != a.packageName }) "继续" else "稍后设置") {
                                advance(Step.Permission)
                            }
                        }
                        Step.Permission -> {
                            Text("部分系统工具需要超级用户权限。点击下方按钮后，请在授权窗口中允许 Arashi 使用 Root。也可以稍后在「工作模式」中配置 Shizuku 或 Sui。")
                            when {
                                requesting -> Text("正在等待授权…")
                                root == true -> {
                                    Text("已验证 Root 权限", color = colors.primary)
                                    primary("继续") { advance(Step.Done) }
                                }
                                else -> {
                                    if (root == false) Text("未获得 Root 权限，请检查授权管理器中的设置。")
                                    primary(if (root == false) "重新请求" else "请求授权") {
                                        if (step == page && !requesting) {
                                            requesting = true
                                            scope.launch {
                                                try {
                                                    root = withContext(Dispatchers.IO) {
                                                        try {
                                                            QuickCommandController.isRootAvailable()
                                                        } catch (_: RuntimeException) {
                                                            false
                                                        }
                                                    }
                                                } finally {
                                                    requesting = false
                                                }
                                            }
                                        }
                                    }
                                    TextButton("暂不授权", { advance(Step.Done) })
                                }
                            }
                        }
                        Step.Done -> {
                            Text(when {
                                state == null -> "正在核对模块状态…"
                                !connected -> "LSPosed 尚未连接，可稍后在管理器中启用模块。"
                                framework && !state.systemActive -> "已连接 LSPosed。请重启设备，让系统框架 Hook 生效。"
                                !framework -> "已连接 LSPosed。系统框架未勾选，部分功能不可用。"
                                else -> "已连接 LSPosed，系统框架已生效。"
                            })
                            Text(when (root) {
                                true -> "已获得 Root 权限"
                                false -> "未获得 Root 权限"
                                null -> "未检查 Root 权限"
                            })
                            primary("进入 Arashi") { if (step == page) finish() }
                        }
                    }
                    if (page != Step.Welcome && !requesting) {
                        TextButton("上一步", { if (step == page) back() })
                    }
                }
            }
        }
    }
}
