package com.lijinmu.arashi.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import top.yukonga.miuix.kmp.basic.Card
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.All
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Tasks
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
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
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.LocalContentColor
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
internal fun SetupWizard(a: Main, replay: Boolean = false, finish: () -> Unit) {
    val prefs = remember(a) { a.getSharedPreferences("first_run", Context.MODE_PRIVATE) }
    var step by rememberSaveable {
        mutableStateOf(if (replay) Step.Welcome
            else Step.entries.find { it.name == prefs.getString("step", null) } ?: Step.Welcome)
    }
    // A manually opened wizard is a fresh session, separate from first-launch progress.
    LaunchedEffect(step) {
        if (!replay) prefs.edit().putString("step", step.name).apply()
    }
    var skippedModule by rememberSaveable { mutableStateOf(!replay && prefs.getBoolean("skip_module", false)) }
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
    val state = snapshot
    val connected = state?.scopeKnown == true
    val selected = state?.selectedPackages.orEmpty()
    val framework = "system" in selected
    val current = step
    fun advance(next: Step) {
        if (step != current || requesting) return
        if (current == Step.Activation) {
            skippedModule = next == Step.Permission
            if (!replay) prefs.edit().putBoolean("skip_module", skippedModule).apply()
        }
        step = next
    }
    fun requestRoot() {
        if (step != Step.Permission || requesting) return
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

    // Full-screen onboarding has no Card/Scaffold to supply the theme content color.
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(colors.background)
                .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.09f),
                    colors.primary.copy(alpha = 0f)))).safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            val wide = maxWidth > maxHeight && maxWidth >= 680.dp
            val compact = maxHeight < 480.dp
            val steps = Step.entries.filterNot {
                it == Step.Scopes && skippedModule && current >= Step.Permission
            }
            val progress = steps.indexOf(current) + 1
            Column(
                Modifier.widthIn(max = if (wide) 960.dp else 520.dp).fillMaxSize()
                    .padding(horizontal = if (wide) 32.dp else 24.dp, vertical = if (compact) 10.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Arashi", style = MiuixTheme.textStyles.body1, color = colors.primary)
                    Text("设置向导  ·  $progress / ${steps.size}",
                        style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary)
                }
                Row(
                    Modifier.fillMaxWidth().semantics {
                        contentDescription = "第 ${progress} 步，共 ${steps.size} 步"
                    },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    steps.forEachIndexed { index, _ ->
                        val color = if (index < progress) colors.primary else colors.onSurface.copy(alpha = 0.12f)
                        Spacer(Modifier.weight(1f).height(4.dp).background(color, CircleShape))
                    }
                }
                AnimatedContent(
                    targetState = current,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        val sign = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (fadeIn(tween(150)) + slideInHorizontally(tween(190)) { sign * it / 9 })
                            .togetherWith(fadeOut(tween(110)) + slideOutHorizontally(tween(160)) { -sign * it / 9 })
                    },
                    label = "setupStep",
                ) { page ->
                    val details: @Composable () -> Unit = {
                        when (page) {
                            Step.Welcome -> {
                                Text("选择你想在学习机上使用的功能。", style = MiuixTheme.textStyles.body1)
                                WizardLine("01", "在 LSPosed 中启用 Arashi")
                                WizardLine("02", "选择模块生效的应用")
                                WizardLine("03", "按需授予 Root 权限")
                                Text("你可以随时在设置中重新打开向导。",
                                    color = colors.onSurfaceVariantSummary, style = MiuixTheme.textStyles.footnote1)
                            }
                            Step.Activation -> {
                                Text("打开 LSPosed 管理器，进入「模块」。")
                                WizardLine("01", "找到 Arashi，打开「启用模块」。")
                                WizardLine("02", "返回这里查看连接状态。")
                                Text(when {
                                    state == null -> "正在连接 LSPosed…"
                                    connected -> "已连接 LSPosed，模块已激活"
                                    else -> "尚未连接。若已启用，请重新打开 Arashi。"
                                }, color = colors.primary)
                            }
                            Step.Scopes -> {
                                Text("在 LSPosed 的 Arashi 模块页按需勾选。系统级功能需要「系统框架」，桌面功能只需勾选设备当前使用的桌面。")
                                if (connected) {
                                    val scopes = remember {
                                        listOf(
                                            listOf("system"),
                                            listOf("com.android.systemui"),
                                            listOf("com.android.launcher3", "com.zuoyebang.iot.pad.launcher14"),
                                            listOf("com.android.settings"),
                                            listOf("com.android.packageinstaller"),
                                            listOf("com.zuoyebang.iot.zptcpservice"),
                                            listOf("com.android.captiveportallogin"),
                                        ).map { packages -> packages to HookScopes.scopeLabel(a, packages.toTypedArray()) }
                                    }
                                    scopes.forEach { (packages, name) ->
                                        val active = packages.any { it in selected }
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text(name, modifier = Modifier.weight(1f))
                                            Text(if (active) "已勾选" else "未勾选",
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = if (active) colors.primary else colors.onSurfaceVariantSummary)
                                        }
                                    }
                                    if (framework && state?.systemActive != true) Text("已勾选系统框架，请在设置完成后重启设备。")
                                } else Text(if (state == null) "正在读取作用域…" else "无法读取作用域，请检查模块是否已启用。")
                            }
                            Step.Permission -> {
                                Text("部分系统工具需要 Root 权限。点击下方授权按钮后，在弹窗中允许 Arashi 使用 Root。")
                                Text("如果使用 Shizuku 或 Sui，可先跳过，稍后在「工作模式」中配置。",
                                    style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary)
                                when {
                                    requesting -> Text("正在等待授权…")
                                    root == true -> Text("已验证 Root 权限", color = colors.primary)
                                    root == false -> Text("未获得 Root 权限，请检查授权管理器中的设置。")
                                    else -> Unit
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
                            }
                        }
                    }
                    if (wide) {
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                            WizardPane(Modifier.weight(0.42f)) { WizardHeading(page, compact) }
                            WizardPane(Modifier.weight(0.58f)) { WizardCard(details) }
                        }
                    } else {
                        WizardPane(Modifier.fillMaxWidth()) {
                            WizardHeading(page, compact)
                            WizardCard(details)
                        }
                    }
                }
                val primaryLabel = when (current) {
                    Step.Welcome -> "开始设置"
                    Step.Activation -> when {
                        connected -> "选择作用域"
                        state == null -> "正在检测…"
                        else -> "重新检测"
                    }
                    Step.Scopes -> if (selected.any { it != a.packageName }) "继续" else "稍后设置"
                    Step.Permission -> when {
                        requesting -> "等待授权…"
                        root == true -> "继续"
                        root == false -> "重新请求"
                        else -> "请求授权"
                    }
                    Step.Done -> "进入 Arashi"
                }
                val secondary = when (current) {
                    Step.Welcome -> "跳过向导"
                    Step.Activation -> if (!connected) "暂不使用 Hook" else null
                    Step.Scopes -> "刷新作用域"
                    Step.Permission -> if (root != true) "暂不授权" else null
                    Step.Done -> null
                }
                Column(
                    Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        primaryLabel,
                        {
                            if (step == current && !requesting) {
                                when (current) {
                                    Step.Welcome -> advance(Step.Activation)
                                    Step.Activation -> if (connected) advance(Step.Scopes) else refresh++
                                    Step.Scopes -> advance(Step.Permission)
                                    Step.Permission -> if (root == true) advance(Step.Done) else requestRoot()
                                    Step.Done -> finish()
                                }
                            }
                        },
                        Modifier.fillMaxWidth(),
                        enabled = !requesting && (current != Step.Activation || state != null),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (current != Step.Welcome) {
                            TextButton("上一步", { if (step == current) back() }, Modifier.weight(1f),
                                enabled = !requesting)
                        }
                        if (secondary != null) {
                            TextButton(secondary, {
                                if (step == current && !requesting) {
                                    when (current) {
                                        Step.Welcome -> finish()
                                        Step.Activation -> advance(Step.Permission)
                                        Step.Scopes -> refresh++
                                        Step.Permission -> advance(Step.Done)
                                        Step.Done -> Unit
                                    }
                                }
                            }, Modifier.weight(1f), enabled = !requesting)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardCard(details: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            details()
        }
    }
}

@Composable
private fun WizardLine(number: String, label: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(number, color = MiuixTheme.colorScheme.primary,
            style = MiuixTheme.textStyles.footnote1)
        Text(label, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun WizardPane(modifier: Modifier, body: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = body,
        )
    }
}

@Composable
private fun WizardHeading(page: Step, compact: Boolean) {
    val colors = MiuixTheme.colorScheme
    val icon = when (page) {
        Step.Welcome -> MiuixIcons.Home
        Step.Activation -> MiuixIcons.All
        Step.Scopes -> MiuixIcons.Tasks
        Step.Permission -> MiuixIcons.Lock
        Step.Done -> MiuixIcons.Ok
    }
    Box(
        Modifier.size(if (compact) 80.dp else 132.dp)
            .background(Brush.radialGradient(listOf(colors.primary.copy(alpha = 0.22f),
                colors.primary.copy(alpha = 0f))), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(if (compact) 56.dp else 86.dp)
            .background(colors.primary.copy(alpha = 0.16f), RoundedCornerShape(32)),
            contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(if (compact) 30.dp else 46.dp),
                tint = colors.primary)
        }
    }
    Text(page.title, color = colors.onSurface,
        style = MiuixTheme.textStyles.title1, textAlign = TextAlign.Center)
}
