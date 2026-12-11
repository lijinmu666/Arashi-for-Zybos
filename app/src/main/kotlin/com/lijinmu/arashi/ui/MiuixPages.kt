package com.lijinmu.arashi.ui

import com.lijinmu.arashi.BuildConfig
import com.lijinmu.arashi.Main
import com.lijinmu.arashi.UninstallPromptActivity
import com.lijinmu.arashi.settings.HookSettings
import com.lijinmu.arashi.settings.BackgroundWhitelistActivity
import com.lijinmu.arashi.xposed.BackgroundPolicy
import com.lijinmu.arashi.tools.QuickCommandController
import com.lijinmu.arashi.tools.ScopedAppStopper
import com.lijinmu.arashi.tools.WorkMode
import com.lijinmu.arashi.tools.DeviceFreezeMode
import rikka.shizuku.Shizuku
import com.lijinmu.arashi.tcp.TcpHistoryActivity
import com.lijinmu.arashi.uninstall.UninstallHistoryActivity
import com.lijinmu.arashi.uninstall.UninstallListActivity
import com.lijinmu.arashi.uninstall.UninstallSettings

import android.app.Activity
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowInsetsController
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lijinmu.arashi.xposed.HookConfig
import com.lijinmu.arashi.xposed.HookScopes
import com.lijinmu.arashi.xposed.SettingsProvider
import com.lijinmu.arashi.uninstall.UninstallHistoryStore
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.popup.OverlayDropdownPopup
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import java.util.WeakHashMap
import java.util.Date
import java.util.Locale
import java.text.SimpleDateFormat
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.lijinmu.arashi.uninstall.UninstallConfig

object MiuixPages {
    private data class Message(
        val title: String,
        val body: String,
        val buttonLabel: String = "知道了",
        val feedback: Boolean = false,
        val id: Long = System.nanoTime(),
    )
    private val messages = WeakHashMap<Activity, MutableState<Message?>>()

    @JvmStatic fun renderHome(a: Main) = render(a) { MainNavigationPage(a) }
    @JvmStatic fun renderHookSettings(a: HookSettings) = render(a) { HookPage(a) }
    @JvmStatic fun renderBackgroundWhitelist(a: BackgroundWhitelistActivity) =
        render(a) { BackgroundWhitelistPage(a) }
    @JvmStatic fun renderUninstallSettings(a: UninstallSettings) = render(a) { UninstallPage(a) }
    @JvmStatic fun renderTcpHistory(a: TcpHistoryActivity) = render(a) { TcpHistoryPage(a) }
    @JvmStatic fun renderUninstallHistory(a: UninstallHistoryActivity) = render(a) { UninstallHistoryPage(a) }
    @JvmStatic fun renderUninstallList(a: UninstallListActivity, blacklist: Boolean) =
        render(a) {
            UninstallListPage(a, blacklist,
                blockedTargets = a.intent.getBooleanExtra("blocked_targets", false),
                unmanagedTargets = a.intent.getBooleanExtra("unmanaged_targets", false))
        }
    @JvmStatic fun renderUninstallPrompt(
        a: UninstallPromptActivity,
        target: String?,
        uid: Int,
        packages: Array<String>?,
        deadline: Long,
    ) = render(a) { UninstallPrompt(a, target, uid, packages, deadline) }
    @JvmStatic fun renderZybosEnvController(a: com.lijinmu.arashi.tools.ZybosEnvController) = render(a) { ZybosEnvPage(a) }


    @JvmStatic fun renderUnsupportedDevice(a: Main) = render(a) { UnsupportedDevicePage(a) }
    @JvmStatic fun showMessage(a: Activity, title: String, body: String) {
        com.lijinmu.arashi.logs.RuntimeLogger.record(
            if (title.contains("失败") || title.contains("错误")) "WARN" else "INFO",
            "Operation", (title + "\n" + body).trim(), null,
        )
        a.runOnUiThread { messageState(a).value = Message(title, body, feedback = true) }
    }

    @JvmStatic fun showDetails(a: Activity, title: String, body: String) {
        a.runOnUiThread { messageState(a).value = Message(title, body) }
    }

    @JvmStatic fun showSignatureWarning(a: Activity) {
        a.runOnUiThread {
            messageState(a).value = Message(
                "签名验证",
                "当前应用与原作者签名不匹配，安装包可能被篡改！",
                "哦",
            )
        }
    }

    private fun messageState(a: Activity): MutableState<Message?> = synchronized(messages) {
        messages.getOrPut(a) { mutableStateOf(null) }
    }

    private fun render(a: Activity, page: @Composable () -> Unit) {
        a.setContentView(ComposeView(a).apply {
            if (a is Main) id = android.R.id.content
            setContent {
                val uiPrefs = remember(a) { a.getSharedPreferences("ui", Context.MODE_PRIVATE) }
                var useInter by remember(uiPrefs) { mutableStateOf(uiPrefs.getBoolean("use_inter", true)) }
                var mode by remember(uiPrefs) { mutableIntStateOf(uiPrefs.getInt("mode", 0)) }
                var colorScheme by remember(uiPrefs) {
                    mutableIntStateOf(uiPrefs.getInt("color_scheme", 1))
                }
                DisposableEffect(uiPrefs) {
                    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                        when (key) {
                            "use_inter" -> useInter = prefs.getBoolean("use_inter", true)
                            "mode" -> mode = prefs.getInt("mode", 0)
                            "color_scheme" -> colorScheme = prefs.getInt("color_scheme", 1)
                        }
                    }
                    uiPrefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose { uiPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
                }
                val usePurple = colorScheme != 1
                val dark = when (mode) {
                    1 -> false
                    2 -> true
                    else -> isSystemInDarkTheme()
                }
                val systemTheme = remember(dark) {
                    ThemeController(if (dark) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight)
                }
                val colors = if (colorScheme == 2) {
                    val dynamic = systemTheme.currentColors()
                    // Miuix maps these containers to Monet's accent2/accent3 palettes.
                    // Arashi uses them as main-theme highlights, so keep their paired
                    // backgrounds/text on accent1 in both light and dark appearances.
                    dynamic.copy(
                        secondaryContainer = dynamic.primaryContainer,
                        onSecondaryContainer = dynamic.onPrimaryContainer,
                        tertiaryContainer = dynamic.primaryContainer,
                        onTertiaryContainer = dynamic.onPrimaryContainer,
                        tertiaryContainerVariant = dynamic.onPrimaryContainer,
                    )
                } else if (!usePurple) {
                    if (dark) darkColorScheme() else lightColorScheme()
                } else if (dark) {
                    darkColorScheme(
                        primary = Color(0xFFB69CFF),
                        primaryVariant = Color(0xFF9B7BFA),
                        onPrimaryVariant = Color(0xFFE6DEFF),
                        disabledPrimary = Color(0xFF493F66),
                        disabledPrimaryButton = Color(0xFF493F66),
                        disabledPrimarySlider = Color(0xFF5B5078),
                        primaryContainer = Color(0xFF7655D9),
                        tertiaryContainer = Color(0xFF382D57),
                        onTertiaryContainer = Color(0xFFC8B6FF),
                    )
                } else {
                    lightColorScheme(
                        primary = Color(0xFF7655D9),
                        primaryVariant = Color(0xFF6845CC),
                        onPrimaryVariant = Color(0xFFE3D9FF),
                        disabledPrimary = Color(0xFFD9CEF5),
                        disabledPrimaryButton = Color(0xFFD9CEF5),
                        disabledPrimarySlider = Color(0xFFC8BAEA),
                        primaryContainer = Color(0xFF8768E7),
                        tertiaryContainer = Color(0xFFF0EBFF),
                        onTertiaryContainer = Color(0xFF6845CC),
                    )
                }

                SideEffect {
                    if (a is UninstallPromptActivity) {
                        a.window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                    } else {
                        applySystemBars(a, dark, colors.background.toArgb())
                    }
                }
                MiuixTheme(colors = colors, textStyles = arashiTextStyles(useInter)) {
                    if (a is UninstallPromptActivity) {
                        page()
                    } else {
                        // Paint behind transparent system bars as well as the page.
                        Box(Modifier.fillMaxSize().background(colors.background)) { page() }
                    }
                }
            }
        })
    }

    @Suppress("DEPRECATION")
    private fun applySystemBars(a: Activity, dark: Boolean, background: Int) {
        a.window.statusBarColor = android.graphics.Color.TRANSPARENT
        a.window.navigationBarColor = android.graphics.Color.TRANSPARENT
        // Draw the chosen background directly, without Android's contrast scrim.
        a.window.isStatusBarContrastEnforced = false
        a.window.isNavigationBarContrastEnforced = false
        a.window.setBackgroundDrawable(ColorDrawable(background))
        val lightAppearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        a.window.insetsController?.setSystemBarsAppearance(
            if (dark) 0 else lightAppearance,
            lightAppearance,
        )
    }

    @Composable
    fun MessageDialog(a: Activity) {
        val message = messageState(a)
        val current = message.value
        val feedbackHost = remember(current?.id) { SnackbarHostState() }
        LaunchedEffect(current?.id) {
            val result = current ?: return@LaunchedEffect
            if (!result.feedback) return@LaunchedEffect
            val body = result.body.trim()
            val detailed = body.length > 80 || body.lines().size > 2
            val preview = body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            val summary = if (detailed) {
                (if (result.title.isBlank()) "" else result.title + if (preview.isEmpty()) "" else "：") +
                    preview.take(70) + if (body.length > preview.take(70).length) "…" else ""
            } else if (result.title.isBlank()) {
                body
            } else {
                result.title + if (body.isEmpty() || body == result.title) "" else "\n" + body
            }
            val response = feedbackHost.showSnackbar(
                message = summary,
                actionLabel = if (detailed) "查看详情" else null,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (message.value?.id == result.id) {
                message.value = if (response == top.yukonga.miuix.kmp.basic.SnackbarResult.ActionPerformed)
                    result.copy(feedback = false, id = System.nanoTime()) else null
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(feedbackHost)
        }
        // Visibility can change immediately, but the overlay still draws its
        // content during the exit animation. Retain the last displayed message
        // until replacement or composition disposal rather than blanking it.
        var retained by remember(a) { mutableStateOf(current) }
        SideEffect {
            if (current != null) retained = current
        }
        val displayed = current ?: retained
        OverlayDialog(
            show = current != null && !current.feedback,
            title = displayed?.title,
            summary = displayed?.body,
            onDismissRequest = { message.value = null },
        ) {
            TextButton(
                displayed?.buttonLabel ?: "知道了",
                { message.value = null },
                Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun Page(
    activity: Activity,
    title: String,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    body: @Composable ColumnScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        snackbarHost = snackbarHost,
        bottomBar = bottomBar,
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = title,
                largeTitle = title,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (back != null) {
                        IconButton(onClick = back) {
                            Icon(MiuixIcons.Back, contentDescription = "返回")
                        }
                    }
                },
                actions = actions,
            )
        },
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = LocalNavigationContentPadding.current),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item { Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = body) }
            }
            MiuixPages.MessageDialog(activity)
            overlay()
        }
    }
}

@Composable
private fun Group(title: String, body: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            modifier = Modifier.padding(start = 12.dp),
            color = MiuixTheme.colorScheme.primary,
            style = MiuixTheme.textStyles.footnote1,
        )
        Card(Modifier.fillMaxWidth()) { Column(content = body) }
    }
}

@Composable
private fun InfoCard(text: String) {
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Text(text, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun IntroCard(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
        colors = CardDefaults.defaultColors(
            color = MiuixTheme.colorScheme.tertiaryContainer,
            contentColor = MiuixTheme.colorScheme.onSurface,
        ),
    ) {
        Text(text, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun Link(
    title: String,
    summary: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    action: () -> Unit,
) = ArrowPreference(
    title = title,
    summary = summary,
    startAction = if (icon == null) null else {
        {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 16.dp).size(24.dp),
            )
        }
    },
    onClick = action,
)

private fun isLsposedActive(context: Context): Boolean {
    return HookScopes.isSystemServerActive(context)
}

@Composable
private fun rememberSystemServerActivation(a: androidx.activity.ComponentActivity): MutableState<Boolean> {
    val active = remember(a) { mutableStateOf(isLsposedActive(a)) }
    LaunchedEffect(a) {
        while (true) {
            if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                active.value = withContext(Dispatchers.IO) { HookScopes.read(a).systemActive }
            }
            delay(1000)
        }
    }
    return active
}

private const val DEVICE_CONTROL_DESCRIPTION = "控制系统管控和云控组件"

// Enum names form a stable, Bundle-saveable route format without reflection/serialization.
internal enum class ArashiRoute : NavKey {
    Main, HookSettings, BackgroundWhitelist, TcpHistory, UninstallSettings,
    UninstallWhitelist, UninstallBlacklist, UninstallBlockedTargets, UninstallUnmanagedTargets, UninstallHistory, Notifications, About, Logs, ZybosEnv, DeviceControl, FreezeApps, SettingsEditor, WorkModeSettings, FreezeModeSettings,
}

private val ArashiBackStackSaver = Saver<NavBackStack, ArrayList<String>>(
    save = { stack -> ArrayList(stack.map { (it as ArashiRoute).name }) },
    restore = { names ->
        val routes = names.mapNotNull { name -> ArashiRoute.entries.find { it.name == name } }
        navBackStackOf(*routes.ifEmpty { listOf(ArashiRoute.Main) }.toTypedArray())
    },
)

@Composable
private fun MainNavigationPage(a: Main) {
    val stack = rememberSaveable(saver = ArashiBackStackSaver) { navBackStackOf(ArashiRoute.Main) }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    val open: (ArashiRoute) -> Unit = { route ->
        // The library requires unique entry identities, including during rapid repeated taps.
        if (route !in stack) stack.add(route)
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl)
        NavSwipeDirection.RightToLeft else NavSwipeDirection.LeftToRight
    // Keep an Activity-level fallback below NavDisplay and the dialogs in back priority.
    BackHandler(enabled = stack.lastOrNull() == ArashiRoute.HookSettings, onBack = back)
    NavDisplay(
        backStack = stack,
        modifier = Modifier.fillMaxSize(),
        onBack = back,
        effects = NavDisplayEffects(
            cornerClipRadius = rememberNavSystemCornerRadius(),
            backdropColor = MiuixTheme.colorScheme.background,
        ),
    ) {
        entry<ArashiRoute>(swipeDismiss = direction) { destination ->
            when (destination) {
                ArashiRoute.HookSettings -> HookPage(a, back,
                    { open(ArashiRoute.TcpHistory) }, { open(ArashiRoute.BackgroundWhitelist) })
                ArashiRoute.BackgroundWhitelist -> BackgroundWhitelistPage(a, back)
                ArashiRoute.TcpHistory -> TcpHistoryPage(a, back)
                ArashiRoute.UninstallSettings -> UninstallPage(a, back,
                    { open(ArashiRoute.UninstallWhitelist) }, { open(ArashiRoute.UninstallBlacklist) },
                    { open(ArashiRoute.UninstallHistory) }, { open(ArashiRoute.UninstallBlockedTargets) },
                    { open(ArashiRoute.UninstallUnmanagedTargets) })
                ArashiRoute.UninstallWhitelist -> UninstallListPage(a, false, back)
                ArashiRoute.UninstallBlacklist -> UninstallListPage(a, true, back)
                ArashiRoute.UninstallBlockedTargets -> UninstallListPage(a, true, back, blockedTargets = true)
                ArashiRoute.UninstallUnmanagedTargets -> UninstallListPage(a, false, back, unmanagedTargets = true)
                ArashiRoute.UninstallHistory -> UninstallHistoryPage(a, back)
                ArashiRoute.DeviceControl -> DeviceControlPage(a, back) { open(ArashiRoute.FreezeApps) }
                ArashiRoute.FreezeApps -> FreezeAppsPage(a, back)
                ArashiRoute.SettingsEditor -> SettingsEditorPage(a, back) { open(ArashiRoute.ZybosEnv) }
                ArashiRoute.ZybosEnv -> ZybosEnvPage(a, back)
                ArashiRoute.WorkModeSettings -> WorkModePage(a, back)
                ArashiRoute.FreezeModeSettings -> FreezeModePage(a, back)
                ArashiRoute.Notifications -> NotificationSettingsPage(a, back)
                ArashiRoute.About -> AboutPage(a, back)
                ArashiRoute.Logs -> RuntimeLogPage(a, back)
                ArashiRoute.Main -> ArashiNavigation(a) { tab ->
                    when (tab) {
                        ArashiTab.Home -> HomePage(a,
                            onHookSettings = { open(ArashiRoute.HookSettings) },
                            onUninstallSettings = { open(ArashiRoute.UninstallSettings) })
                        ArashiTab.Jailbreak -> JailbreakPage(a)
                        ArashiTab.Console -> ZybosConsolePage(a)
                        ArashiTab.Toolbox -> ToolboxPage(a,
                            onDeviceControl = { open(ArashiRoute.DeviceControl) },
                            onSettingsEditor = { open(ArashiRoute.SettingsEditor) })
                        ArashiTab.Settings -> SettingsPage(a,
                            onWorkMode = { open(ArashiRoute.WorkModeSettings) },
                            onFreezeMode = { open(ArashiRoute.FreezeModeSettings) },
                            onNotifications = { open(ArashiRoute.Notifications) },
                            onAbout = { open(ArashiRoute.About) },
                            onLogs = { open(ArashiRoute.Logs) })
                    }
                }
            }
        }
    }
}


/** Guided UI only: no privileged native code is loaded or executed here. */
@Composable
private fun JailbreakPage(a: Main) = Page(a, "越狱") {
    var stage by rememberSaveable { mutableIntStateOf(0) }
    var disableModules by rememberSaveable { mutableStateOf(false) }
    var softReboot by rememberSaveable { mutableStateOf(false) }
    val operation by JailbreakController.state.collectAsState()
    LaunchedEffect(operation) {
        stage = when {
            operation.running -> 4
            operation.finished && operation.success -> 5
            operation.finished -> 6
            stage == 4 -> 6 // The process died before it could report a result.
            else -> stage
        }
    }
    var deviceModel by remember { mutableStateOf("") }
    var androidVersion by remember { mutableStateOf("") }
    var kernelVersion by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    var managerInstalled by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var rootWarning by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val error = stage == 1 || stage == 6 || stage == 7 || stage == 8 || stage == 9
    val cardColor by animateColorAsState(
        targetValue = if (error) Color(0xFFB3261E).copy(alpha = 0.20f)
            else MiuixTheme.colorScheme.tertiaryContainer,
        animationSpec = tween(durationMillis = 320),
        label = "jailbreakCardColor",
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(20.dp),
        colors = CardDefaults.defaultColors(color = cardColor, contentColor = MiuixTheme.colorScheme.onSurface),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AnimatedContent(
                targetState = stage,
                transitionSpec = {
                    (fadeIn(tween(150)) +
                        slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { it / 9 })
                        .togetherWith(
                            fadeOut(tween(110)) +
                                slideOutHorizontally(tween(160)) { -it / 9 }
                        ).using(
                            // One size animation owns the card height; avoid the default spring
                            // and an outer animateContentSize chasing its intermediate sizes.
                            SizeTransform(clip = false) { _, _ ->
                                tween(durationMillis = 190, easing = FastOutSlowInEasing)
                            },
                        )
                },
                label = "jailbreakStage",
            ) { visibleStage ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val statusTitle = when (visibleStage) {
                        1 -> "无法继续"
                        2 -> "请核对信息"
                        3 -> "准备提权"
                        4 -> "正在提权"
                        5 -> "越狱成功"
                        6 -> "提权失败"
                        7 -> "安装 KernelSU"
                        8 -> "已获得超级用户权限"
                        9 -> "无需提权"
                        else -> "准备越狱"
                    }
                    val statusIcon = when (visibleStage) {
                        1, 6, 8, 9 -> Icons.Rounded.ErrorOutline
                        2 -> Icons.Rounded.FactCheck
                        4 -> Icons.Rounded.HourglassTop
                        5 -> Icons.Rounded.CheckCircle
                        7 -> Icons.Rounded.Download
                        else -> Icons.Rounded.Shield
                    }
                    val statusColor = if (visibleStage == 1 || visibleStage == 6 || visibleStage == 7 || visibleStage == 8 || visibleStage == 9)
                        Color(0xFFB3261E) else MiuixTheme.colorScheme.primary
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp)
                                .background(statusColor.copy(alpha = 0.12f),
                                    androidx.compose.foundation.shape.CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(statusIcon, contentDescription = null,
                                modifier = Modifier.size(26.dp), tint = statusColor)
                        }
                        Text(statusTitle, style = MiuixTheme.textStyles.title3,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurface)
                    }
                    val summary = when (visibleStage) {
                        1 -> problem
                        2 -> "确认设备信息后继续"
                        3 -> "Arashi 即将开始提权操作。"
                        4 -> "正在处理，请稍候…"
                        5 -> "提权完毕，请前往 KernelSU 继续。"
                        6 -> "提权未完成，可查看详情了解原因。"
                        7 -> "未安装 KernelSU（me.weishu.kernelsu），请先安装。"
                        8 -> "Arashi 已获得超级用户权限，不建议继续提权"
                        9 -> "Arashi 已获得 KernelSU 的超级用户权限，无需提权"
                        else -> "在不修改系统的情况下使用 KernelSU 的越狱模式。Arashi 将会执行提权操作，以此越狱获得超级用户权限。"
                    }
                    Text(summary, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    if (visibleStage == 2) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                                .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.5f))
                                .padding(horizontal = 16.dp),
                        ) {
                            val deviceInfo = listOf(
                                "产品型号" to deviceModel,
                                "Android 版本" to androidVersion,
                                "内核版本" to kernelVersion,
                            )
                            deviceInfo.forEachIndexed { index, (label, value) ->
                                if (index > 0) {
                                    Box(Modifier.fillMaxWidth().height(1.dp)
                                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(label, modifier = Modifier.width(116.dp),
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    Text(value, modifier = Modifier.weight(1f),
                                        color = MiuixTheme.colorScheme.onSurface,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.End)
                                }
                            }
                        }
                    }
                    if (visibleStage == 4) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            progress = null,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (stage == 2 || stage == 3) {
                    TextButton(
                        "上一步",
                        { stage = if (stage == 3) 2 else if (rootWarning) 8 else 0 },
                        colors = ButtonDefaults.textButtonColors(
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                            textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        ),
                    )
                    Spacer(Modifier.weight(1f))
                }
                when (stage) {
                    0 -> TextButton("继续", {
                        if (checking) return@TextButton
                        checking = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                val kernel = System.getProperty("os.version")
                                    ?: android.system.Os.uname().release
                                val model = Build.MODEL ?: ""
                                val androidRelease = Build.VERSION.RELEASE ?: ""
                                val supported = kernel.startsWith("5.10.") && android.os.Process.is64Bit()
                                    && android.os.Process.myUid() / 100000 == 0
                                val installed = try {
                                    a.packageManager.getPackageInfo("me.weishu.kernelsu", 0)
                                    true
                                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                                    false
                                }
                                val rootAccess = com.lijinmu.arashi.jailbreak.RootAccessProbe.detect()
                                arrayOf(kernel, model, androidRelease, supported.toString(),
                                    installed.toString(), rootAccess.name)
                            }
                            kernelVersion = result[0]
                            deviceModel = result[1]
                            androidVersion = result[2]
                            managerInstalled = result[4].toBoolean()
                            rootWarning = result[5] == "OTHER"
                            problem = when {
                                deviceModel.isBlank() || kernelVersion.isBlank() -> "读取设备信息失败。"
                                result[3] != "true" -> "内核版本不支持，在该设备上无法使用越狱模式。"
                                else -> ""
                            }
                            checking = false
                            stage = when {
                                result[5] == "KERNELSU" -> 9
                                problem.isNotBlank() -> 1
                                rootWarning -> 8
                                !managerInstalled -> 7
                                else -> 2
                            }
                        }
                    }, colors = ButtonDefaults.textButtonColorsPrimary())
                    1, 9 -> TextButton("返回", { stage = 0 },
                        colors = ButtonDefaults.textButtonColors(
                            color = Color(0xFFB3261E),
                            textColor = Color.White,
                        ),
                    )
                    2 -> TextButton("继续", { stage = 3 }, colors = ButtonDefaults.textButtonColorsPrimary())
                    3 -> TextButton("继续", {
                        stage = 4
                        JailbreakController.start(
                            a,
                            disableModules = disableModules,
                            softReboot = softReboot,
                        )
                    }, colors = ButtonDefaults.textButtonColorsPrimary())
                    5 -> TextButton("打开 KernelSU", {
                        a.packageManager.getLaunchIntentForPackage("me.weishu.kernelsu")?.let(a::startActivity)
                    }, colors = ButtonDefaults.textButtonColorsPrimary(
                        textColor = Color.White,
                    ))
                    6 -> {
                        TextButton("查看详情", {
                            MiuixPages.showDetails(a, "提权详情",
                                operation.detail.ifBlank { "提权进程已中断，请重启设备后重试" })
                        }, colors = ButtonDefaults.textButtonColors(
                            color = Color.Transparent,
                            textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        ))
                        TextButton("返回", { stage = 0 },
                            colors = ButtonDefaults.textButtonColors(
                                color = Color(0xFFB3261E),
                                textColor = Color.White,
                            ),
                        )
                    }
                    8 -> {
                        TextButton("返回", { stage = 0 },
                            colors = ButtonDefaults.textButtonColors(
                                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            ),
                        )
                        TextButton("继续", { stage = if (managerInstalled) 2 else 7 },
                            colors = ButtonDefaults.textButtonColors(
                                color = Color(0xFFB3261E),
                                textColor = Color.White,
                            ),
                        )
                    }
                    7 -> {
                        TextButton("返回", { stage = 0 },
                            colors = ButtonDefaults.textButtonColors(
                                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            ),
                        )
                        TextButton("安装", {
                            a.startActivity(Intent(Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://github.com/tiann/KernelSU/releases")))
                        }, colors = ButtonDefaults.textButtonColors(
                            color = Color(0xFFB3261E),
                            textColor = Color.White,
                        ))
                    }
                }
            }
        }
    }
    AnimatedVisibility(
        visible = stage == 2 && !rootWarning,
        enter = expandVertically(
            animationSpec = tween(190, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Top,
        ) + fadeIn(tween(150)),
        exit = shrinkVertically(
            animationSpec = tween(190, easing = FastOutSlowInEasing),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(tween(110)),
        label = "jailbreakRootNotice",
    ) {
        InfoCard("如果设备已获得 Root 权限，不建议重复提权，以免提权失败或出现系统异常。")
    }
    AnimatedVisibility(
        visible = stage == 3,
        enter = expandVertically(
            animationSpec = tween(190, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Top,
        ) + fadeIn(tween(150)),
        exit = shrinkVertically(
            animationSpec = tween(190, easing = FastOutSlowInEasing),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(tween(110)),
        label = "jailbreakMoreOptions",
    ) {
        Group("更多选项") {
            CheckboxPreference(
                checked = disableModules,
                onCheckedChange = { disableModules = it },
                title = "禁用所有模块",
                summary = "在 KernelSU 接管前禁用所有已安装模块",
                checkboxLocation = CheckboxLocation.End,
            )
            CheckboxPreference(
                checked = softReboot,
                onCheckedChange = { softReboot = it },
                title = "越狱后软重启",
                summary = "越狱成功后重启系统进程而不重启内核",
                checkboxLocation = CheckboxLocation.End,
            )
        }
    }
}

@Composable
private fun HomePage(
    a: Main,
    onHookSettings: () -> Unit,
    onUninstallSettings: () -> Unit,
) =
    Page(a, "Arashi for Zybos") {
    val moduleActive by rememberSystemServerActivation(a)
    val statusColor = if (moduleActive) MiuixTheme.colorScheme.primary else Color.White
    val statusBackground = if (moduleActive) MiuixTheme.colorScheme.tertiaryContainer
        else Color(0xFFD32F2F)
    val versionColor = if (moduleActive) MiuixTheme.colorScheme.onSurfaceVariantSummary
        else Color.White.copy(alpha = 0.85f)
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(
            color = statusBackground,
            contentColor = if (moduleActive) MiuixTheme.colorScheme.onSurface else Color.White,
        ),
    ) {
        Box(Modifier.fillMaxWidth().clipToBounds()) {
            // Decorative status watermark: it does not duplicate accessibility text.
            Canvas(Modifier.matchParentSize()) {
                val extent = minOf(size.height * 1.25f, 190.dp.toPx())
                val left = size.width - extent * 0.92f
                val top = (size.height - extent) / 2f
                val watermark = statusColor.copy(alpha = 0.13f)
                if (moduleActive) {
                    val center = Offset(left + extent * 0.54f, top + extent * 0.5f)
                    drawCircle(watermark, radius = extent * 0.34f, center = center,
                        style = Stroke(width = extent * 0.07f))
                    val check = Path().apply {
                        moveTo(center.x - extent * 0.17f, center.y)
                        lineTo(center.x - extent * 0.04f, center.y + extent * 0.13f)
                        lineTo(center.x + extent * 0.18f, center.y - extent * 0.13f)
                    }
                    drawPath(check, watermark, style = Stroke(
                        width = extent * 0.07f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ))
                } else {
                    val center = Offset(left + extent * 0.54f, top + extent * 0.5f)
                    drawCircle(watermark, radius = extent * 0.34f, center = center,
                        style = Stroke(width = extent * 0.10f))
                    drawLine(watermark,
                        Offset(center.x, center.y - extent * 0.13f),
                        Offset(center.x, center.y + extent * 0.03f),
                        strokeWidth = extent * 0.07f, cap = StrokeCap.Round)
                    drawCircle(watermark, radius = extent * 0.04f,
                        center = Offset(center.x, center.y + extent * 0.16f))
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("LSPosed", color = statusColor, style = MiuixTheme.textStyles.body1)
                Text(
                    if (moduleActive) "已激活" else "未激活",
                    color = statusColor,
                    style = MiuixTheme.textStyles.title1.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    "版本 ${BuildConfig.VERSION_NAME}",
                    color = versionColor,
                    style = MiuixTheme.textStyles.footnote1,
                )
            }
        }
    }
    Group("功能") {
        Link("Hook 设置", "控制 Hook 是否启用", Icons.Rounded.Extension) { onHookSettings() }
        Link("包管理服务管控", "管控发起的卸载、冻结等请求", Icons.Rounded.Apps) { onUninstallSettings() }
    }
}

@Composable
private fun ToolboxPage(
    a: Main,
    onDeviceControl: () -> Unit,
    onSettingsEditor: () -> Unit,
) = Page(a, "工具箱") {
    Card(Modifier.fillMaxWidth()) {
        Column {
            Link("管控和云控", DEVICE_CONTROL_DESCRIPTION, Icons.Rounded.Block, action = onDeviceControl)
            Link("设置编辑器", SETTINGS_EDITOR_DESCRIPTION, Icons.Rounded.Edit, action = onSettingsEditor)
        }
    }
}

@Composable
private fun UnsupportedDevicePage(a: Main) = Page(a, "Arashi") {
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

/** Observe the initial pass so a row's switch does not swallow long presses. */
private fun Modifier.hookHelpLongPress(onShow: () -> Unit): Modifier =
    semantics { onLongClick(label = "查看说明") { onShow(); true } }
        .pointerInput(onShow) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any {
                                !it.pressed || (it.position - down.position).getDistance() > viewConfiguration.touchSlop
                            }) return@withTimeoutOrNull true
                    }
                }
                if (released == null) {
                    onShow()
                    // Consume release to keep a long press from toggling the Hook.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        }

private fun hookDescription(key: String): String? = when (key) {
    HookConfig.KEY_DISABLE_PADMS_WATCHDOG -> "禁止系统重新拉起、恢复 PadMs (com.zuoyebang.padms)，该看门狗机制最早于 V7.14.0 出现，用于解决杀 PadMs 后复活诈尸。该 Hook 与拦截 PadMs 行为无关，仅阻止系统强制干预 PadMs，所以你仍然需要自行处理 PadMs"
    HookConfig.KEY_DISABLE_INSTALLER_AUTH -> "特权安装者的定义是安装方为系统应用，或UID1000、UID0，UID2000 需要构建类型为非 user 的系统才能判定为特权安装者；无特权的安装者仅允许更新自身。(终止安装: Non-privileged caller can only self-update)；即便被判定为特权安装者，系统还会再查一遍安装者包名。安装者包名为null时 (空字符串\"\"与\"null\"有区别)，或安装者是系统应用会通过检查。如果根据安装来源包名找不到对应应用或不为系统应用，则该检查系统不予通过。(终止安装: Installer package not authorized)\n\n如果遇到上述错误，可尝试打开该 Hook 以禁用验证"
    HookConfig.KEY_DISABLE_FORCED_FREEZE -> "禁止系统框架 (system_server) 强制冻结应用。系统框架会尝试冻结黑名单应用，并且拒绝解冻它们，冻结状态不会随卸载后解除。该冻结与 PadMs 是有区别的，PadMs 在新版本中也会冻结应用，两者不能混为一谈。该 Hook 不会干预其它冻结"
    HookConfig.KEY_CLEAR_BLACKLIST -> "系统框架无条件禁止以下包名安装，名单因系统版本而异。系统框架仅作包名检查，如果更换包名，不绕过该限制同样也可以安装\n\nbin.mt.plus\ncom.modosa.apkinstaller\ncom.tencent.jkchess\ncom.tencent.tmgp.pubgmhd\ncom.guoshi.httpcanary\n\n它们分别对应为 MT管理器正式版、安装狮、金铲铲之战、和平精英、HttpCanary"
    else -> null
}

private const val IGNORE_HOOK_VERSION_LIMITS = "ignore_hook_version_limits"

@Composable
private fun rememberIgnoreHookRestrictions(a: Activity): MutableState<Boolean> {
    val prefs = remember(a) { a.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    val state = remember(prefs) { mutableStateOf(prefs.getBoolean(IGNORE_HOOK_VERSION_LIMITS, false)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == IGNORE_HOOK_VERSION_LIMITS) {
                state.value = changed.getBoolean(key, false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

private data class HookItem(val title: String, val summary: String, val key: String)

@Composable
private fun HookPage(
    a: ComponentActivity,
    back: () -> Unit = a::finish,
    onTcpHistory: () -> Unit = { a.startActivity(Intent(a, TcpHistoryActivity::class.java)) },
    onBackgroundWhitelist: () -> Unit = { a.startActivity(Intent(a, BackgroundWhitelistActivity::class.java)) },
) {
    LaunchedEffect(a) {
        if (a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL, false) &&
            com.lijinmu.arashi.notifications.NotificationPreferences.enabled(a,
                com.lijinmu.arashi.notifications.NotificationPreferences.TCP)) {
            com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
        }
    }
    val ignoreHookRestrictions by rememberIgnoreHookRestrictions(a)
    var query by rememberSaveable { mutableStateOf("") }
    var showHookHelp by rememberSaveable { mutableStateOf(false) }
    var hookHelpKey by rememberSaveable { mutableStateOf(HookConfig.KEY_DISABLE_PADMS_WATCHDOG) }
    var showRestartScopes by rememberSaveable { mutableStateOf(false) }
    val rootAvailable = rememberRootAvailable(a)
    var stoppingScopes by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun restartScopes(restartSystemUi: Boolean) {
        showRestartScopes = false
        if (stoppingScopes || !rootAvailable) return
        stoppingScopes = true
        coroutineScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ScopedAppStopper.stop(a, restartSystemUi)
                }
                MiuixPages.showMessage(
                    a,
                    if (result.ok) "已快速重启作用域" else "重启作用域失败",
                    if (result.ok) "" else result.output,
                )
            } finally {
                stoppingScopes = false
            }
        }
    }

    Page(a, "Hook 设置", back,
        snackbarHost = { SnackbarHost(snackbar) },
        overlay = {
            OverlayDialog(
                show = showRestartScopes && rootAvailable,
                title = "重启作用域应用",
                summary = "将会立即杀死作用域应用的后台进程，包括设置、桌面等。同时会杀死 SystemUI，短暂黑屏几秒钟是正常现象。相应进程会自动恢复，你的后台应用不会受影响",
                onDismissRequest = { showRestartScopes = false },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        "不重启 SystemUI",
                        { restartScopes(false) },
                        Modifier.weight(1f),
                    )
                    TextButton(
                        "确定",
                        { restartScopes(true) },
                        Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
            OverlayDialog(
                show = showHookHelp,
                summary = hookDescription(hookHelpKey),
                onDismissRequest = { showHookHelp = false },
            ) {
                TextButton(
                    "知道了",
                    { showHookHelp = false },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
        actions = {
            if (rootAvailable) {
                IconButton(
                    onClick = { if (!stoppingScopes) showRestartScopes = true },
                    modifier = Modifier.semantics { contentDescription = "快速重启作用域" },
                ) {
                    Icon(
                        imageVector = MiuixIcons.Refresh,
                        contentDescription = "快速重启作用域",
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
    }) {
    IntroCard("首次使用请启用模块并勾选推荐作用域并重启系统。修改应用作用域后需重启对应应用，部分需要重启系统")
    AppSearchBar(
        query = query,
        onQueryChange = { query = it },
        label = "搜索…",
    )
    val prefs = a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
    var backgroundSelected by remember {
        mutableStateOf(prefs.getStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, emptySet()).orEmpty().toSet())
    }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == HookConfig.KEY_KEEP_BACKGROUND_WHITELIST) {
                backgroundSelected = prefs.getStringSet(key, emptySet()).orEmpty().toSet()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var scopes by remember {
        mutableStateOf(HookScopes.Snapshot(isLsposedActive(a), false, emptySet<String>()))
    }
    LaunchedEffect(a) {
        while (true) {
            if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                scopes = withContext(Dispatchers.IO) { HookScopes.read(a) }
            }
            delay(1000)
        }
    }
    val developerMenuTitle = "注入开发者选项入口"
    val developerMenuSummary = "在系统设置的左侧菜单中添加 “开发者选项” 入口"
    val tcpHistoryTitle = "TCP 拦截记录"
    val tcpHistorySummary = "查看触发时间、错误码、响应状态和调用详情"
    val backgroundListTitle = "后台保留白名单"
    val backgroundListSummary = if (backgroundSelected.isEmpty()) "划卡及厂商熄屏清理时保护所有应用"
        else "划卡及厂商熄屏清理时只保护已选择的 ${backgroundSelected.size} 个应用"
    val groups = listOf(
        "安装" to listOf(
            HookItem("允许外部应用安装", "绕过 PackageInstaller 限制，允许自由安装外部应用", HookConfig.KEY_EXTERNAL_INSTALL),
            HookItem("允许 Shell 安装", "绕过系统的 Shell 安装限制，允许 ADB 和 pm install 安装应用", HookConfig.KEY_SHELL_INSTALL),
            HookItem("禁用安装器验证", "允许非特权安装器安装和更新其它应用", HookConfig.KEY_DISABLE_INSTALLER_AUTH),
            HookItem("禁用安装黑名单", "允许安装被硬编码 mZybBlacklistApp 中的包名", HookConfig.KEY_CLEAR_BLACKLIST),
        ),
        "限制" to listOf(
            HookItem("允许使用无线调试", "阻止系统强制禁用无线调试", HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING),
            HookItem("阻止卸载应用", "清空系统自动清理应用的硬编码黑名单并阻止清理卸载执行", HookConfig.KEY_BLOCK_APP_UNINSTALL),
						HookItem("阻止强制冻结应用", "解除系统强制禁用名单、禁止解冻及安装卸载时保留禁用状态的限制", HookConfig.KEY_DISABLE_FORCED_FREEZE),
            HookItem("禁用 PadMs 看门狗", "阻止系统恢复 PadMs", HookConfig.KEY_DISABLE_PADMS_WATCHDOG),
            HookItem("允许 WiFi 网页登录", "允许连接到认证型 WiFi 并正常跳转到 “登录到网络” 登录验证网页", HookConfig.KEY_CAPTIVE_PORTAL),
            HookItem("允许 USB 文件传输", "允许挂载外部 USB 设备和使用数据传输", HookConfig.KEY_ALLOW_USB),
            HookItem("解除应用详情页限制", "允许打开 WebView、 ZpReport 和 PadMs 的应用设置详情页", HookConfig.KEY_CLEAR_DETAIL_BLACK),
        ),
        "行为" to listOf(
            HookItem("允许打开开发者选项", "允许打开开发者选项及其子页面，解除开发者磁贴和 WebView 实现选择限制", HookConfig.KEY_DEV_OPTIONS),
            HookItem("保留后台进程", "拦截划卡清理和厂商熄屏清理，按后台保留白名单保护应用", HookConfig.KEY_KEEP_BACKGROUND),
            HookItem("壁纸设置支持", "解除应用设置壁纸的限制，让桌面显示系统壁纸，并启用 Android 14 锁屏动态壁纸支持。动态壁纸需系统提供壁纸选择器", HookConfig.KEY_ALLOW_WALLPAPER),
            HookItem("恢复 Monet 颜色", "修复基于壁纸的动态配色", HookConfig.KEY_SYSTEMUI_MONET),
            HookItem("恢复应用抽屉", "恢复桌面上滑打开全部应用列表，并允许移除桌面应用图标。适用于 AIbangOS V7.10.0、P20 V7.13.0 和 V9.1.2", HookConfig.KEY_LAUNCHER_DRAWER),
            HookItem("恢复桌面长按菜单", "长按桌面空白处打开菜单，可添加小组件。适用于 AIbangOS V7.10.0、P20 V7.13.0 和 V9.1.2", HookConfig.KEY_LAUNCHER_LONG_PRESS),
            HookItem("恢复通知长按操作", "允许使用通知卡片的长按菜单", HookConfig.KEY_NOTIFICATION_LONG_PRESS),
            HookItem("恢复原版最近任务页面", "恢复 Quickstep 平板网格任务卡片、截图操作及原生全部清除，移除厂商标题和底部清理按钮。重启桌面后生效", HookConfig.KEY_RESTORE_OVERVIEW),
            HookItem("恢复最近任务菜单", "恢复最近任务图标菜单，并解除分屏菜单的卡片位置限制", HookConfig.KEY_RECENTS_TASK_MENU),
            HookItem("修复自由窗口", "尝试修复从最近任务切换应用时，小窗变为全屏的问题", HookConfig.KEY_FIX_FREEFORM),
            HookItem("恢复通知快捷回复", "修复 SystemUI 通知回复框出现后立即关闭的问题", HookConfig.KEY_NOTIFICATION_REPLY),
						HookItem("恢复桌面移除小组件", "允许将桌面快捷方式和小组件拖至移除区域删除", HookConfig.KEY_LAUNCHER_SHORTCUT_REMOVAL),
            HookItem("恢复录屏声音", "修复 SystemUI 录屏菜单的设备声音、麦克风及混合音源选择选项", HookConfig.KEY_RECORD_INTERNAL_AUDIO),
            HookItem("始终使用传统电源菜单", "将长按电源键与下拉面板的电源菜单改为系统传统对话框。需要系统框架和系统界面作用域", HookConfig.KEY_LEGACY_POWER_MENU),
            HookItem("原版应用详情页设置", "恢复完整的 AOSP 原版应用信息页及应用通知设置，沿用系统控制器", HookConfig.KEY_AOSP_APP_DETAILS),
            HookItem("阻止禁用系统导航与下拉面板", "拦截返回、主页、最近任务及下拉面板的禁用限制。需要系统框架、系统界面和桌面的作用域", HookConfig.KEY_KEEP_NAVIGATION),
            HookItem("阻止重设默认浏览器", "拦截 SystemUI 开机时将 “学习网站” 设为默认浏览器", HookConfig.KEY_BLOCK_DEFAULT_BROWSER),
            HookItem("解除开机动画等待", "系统准备好显示桌面后立即结束开机动画，取消对原桌面的等待。适用于 Android 14", HookConfig.KEY_BOOT_ANIMATION_NO_WAIT),
            HookItem("屏蔽锁机广播", "拦截 ZpTcpService 发出的所有 login.fail 广播，以此防止云控锁机", HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL),
        ),
        "美化" to listOf(
            HookItem("原版状态栏图标", "将电池、WLAN、蓝牙图标恢复为 AOSP 原版样式", HookConfig.KEY_AOSP_STATUS_ICONS),
            HookItem("解除通知图标数量限制", "取消普通状态栏通知图标的固定数量上限，按可用宽度显示", HookConfig.KEY_UNLIMITED_NOTIFICATION_ICONS),
            HookItem("iOS 桌面图标样式", "统一桌面、快捷方式、最近任务及卸载界面的图标样式", HookConfig.KEY_IOS_ICONS),
            HookItem("隐藏应用快捷方式角标", "隐藏桌面快捷方式右下角的来源应用图标", HookConfig.KEY_HIDE_SHORTCUT_BADGE),
            HookItem("iOS 样式图标遮罩", "修改系统全局自适应图标遮罩，需要 Android 14 及更新版本", HookConfig.KEY_IOS_SYSTEM_ICON_MASK),
            HookItem("状态栏显示日期", "仿 iPadOS 在状态栏左侧时间后显示月日与星期，如 16:40  10月17日周六", HookConfig.KEY_STATUS_BAR_DATE),
        ),
    )
    val searchQuery = query.trim()
    val visibleGroups = groups.mapNotNull { (name, entries) ->
        val matching = entries.filter { entry ->
            val relatedText = when (entry.key) {
                HookConfig.KEY_DEV_OPTIONS -> developerMenuTitle + " " + developerMenuSummary
                HookConfig.KEY_KEEP_BACKGROUND -> backgroundListTitle + " " + backgroundListSummary
                HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL -> tcpHistoryTitle + " " + tcpHistorySummary
                else -> ""
            }
            searchQuery.isEmpty() || entry.title.contains(searchQuery, ignoreCase = true) ||
                entry.summary.contains(searchQuery, ignoreCase = true) ||
                relatedText.contains(searchQuery, ignoreCase = true)
        }
        if (matching.isEmpty()) null else name to matching
    }
    if (visibleGroups.isEmpty()) {
        InfoCard("没有匹配的 Hook 功能")
    }
    visibleGroups.forEach { (name, entries) ->
        key(name) {
            Group(name) {
                entries.forEach { entry ->
                    key(entry.key) {
                        val available = ignoreHookRestrictions || scopes.isAvailable(entry.key)
                        var checked by remember(entry.key, ignoreHookRestrictions) {
                            mutableStateOf(
                                HookConfig.isEnabled(prefs.all, entry.key, ignoreHookRestrictions),
                            )
                        }
                        DisposableEffect(prefs, entry.key, ignoreHookRestrictions) {
                            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                                if (key == entry.key) {
                                    a.runOnUiThread {
                                        checked = HookConfig.isEnabled(prefs.all, entry.key, ignoreHookRestrictions)
                                    }
                                }
                            }
                            prefs.registerOnSharedPreferenceChangeListener(listener)
                            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                        }
                        fun saveHook(enabled: Boolean) {
                            checked = enabled
                            prefs.edit().putBoolean(entry.key, enabled).apply()
                            val effectMessage = when (entry.key) {
                                HookConfig.KEY_NOTIFICATION_LONG_PRESS,
                                HookConfig.KEY_SYSTEMUI_MONET,
                                HookConfig.KEY_AOSP_STATUS_ICONS -> "重启 SystemUI 后生效"
                                HookConfig.KEY_DISABLE_FORCED_FREEZE,
                                HookConfig.KEY_DISABLE_PADMS_WATCHDOG,
                                HookConfig.KEY_ALLOW_WIRELESS_DEBUGGING,
                                HookConfig.KEY_BLOCK_APP_UNINSTALL,
                                HookConfig.KEY_BOOT_ANIMATION_NO_WAIT,
                                HookConfig.KEY_CLEAR_BLACKLIST -> "重启系统后生效"
                                HookConfig.KEY_STATUS_BAR_DATE -> "下一次时钟刷新后生效"
                                HookConfig.KEY_ALLOW_WALLPAPER -> "重启系统后生效"
                                HookConfig.KEY_FIX_FREEFORM -> "重启系统后生效"
                                HookConfig.KEY_LAUNCHER_DRAWER,
                                HookConfig.KEY_RESTORE_OVERVIEW, HookConfig.KEY_RECENTS_TASK_MENU -> "重启桌面后生效"
                                HookConfig.KEY_IOS_ICONS -> "设置已保存，请重启桌面刷新图标"
                                HookConfig.KEY_IOS_SYSTEM_ICON_MASK -> "系统遮罩已请求更新，部分系统图标需重启设备"
                                else -> null
                            }
                            if (effectMessage != null && available) {
                                coroutineScope.launch {
                                    snackbar.newestSnackbarData()?.dismiss()
                                    snackbar.showSnackbar(effectMessage)
                                }
                            }
                            if (entry.key == HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL && enabled &&
                                com.lijinmu.arashi.notifications.NotificationPreferences.enabled(a, com.lijinmu.arashi.notifications.NotificationPreferences.TCP)) {
                                com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
                            }

                        }
                        val hasHelp = hookDescription(entry.key) != null
                        Box(if (hasHelp) Modifier.hookHelpLongPress {
                            hookHelpKey = entry.key
                            showHookHelp = true
                        } else Modifier) {
                            SwitchPreference(
                                endActions = {
                                    if (hasHelp) {
                                        IconButton(onClick = {
                                            hookHelpKey = entry.key
                                            showHookHelp = true
                                        }) {
                                            Icon(
                                                imageVector = Icons.Rounded.HelpOutline,
                                                contentDescription = "查看${entry.title}说明",
                                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                },
                                checked = available && checked,
                                onCheckedChange = { enabled ->
                                    if (available) saveHook(enabled)
                                },
                                title = entry.title,
                                summary = entry.summary,
                                enabled = available,
                            )
                            if (!available && !hasHelp) {
                                Box(
                                    Modifier.matchParentSize()
                                        .semantics { contentDescription = entry.title + "，不可用，点击查看原因" }
                                        .clickable {
                                            coroutineScope.launch {
                                                snackbar.newestSnackbarData()?.dismiss()
                                                snackbar.showSnackbar(scopes.unavailableReason(entry.key))
                                            }
                                        },
                                )
                            }
                        }
                        if (entry.key == HookConfig.KEY_BLOCK_TCP_LOGIN_FAIL) {
                            ArrowPreference(
                                title = tcpHistoryTitle,
                                summary = tcpHistorySummary,
                                onClick = onTcpHistory,
                            )
                        }
                        if (entry.key == HookConfig.KEY_DEV_OPTIONS) {
                            var injectDeveloperMenu by remember {
                                mutableStateOf(
                                    prefs.getBoolean(
                                        HookConfig.KEY_DEV_OPTIONS_MENU,
                                        HookConfig.defaultEnabled(HookConfig.KEY_DEV_OPTIONS_MENU),
                                    ),
                                )
                            }
                            DisposableEffect(prefs) {
                                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                                    if (key == HookConfig.KEY_DEV_OPTIONS_MENU) {
                                        injectDeveloperMenu = prefs.getBoolean(
                                            HookConfig.KEY_DEV_OPTIONS_MENU,
                                            HookConfig.defaultEnabled(HookConfig.KEY_DEV_OPTIONS_MENU),
                                        )
                                    }
                                }
                                prefs.registerOnSharedPreferenceChangeListener(listener)
                                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                            }
                            AnimatedVisibility(
                                visible = available && checked,
                                enter = expandVertically(
                                    animationSpec = tween(250, easing = FastOutSlowInEasing),
                                    expandFrom = Alignment.Top,
                                ) + fadeIn(animationSpec = tween(200)),
                                exit = shrinkVertically(
                                    animationSpec = tween(250, easing = FastOutSlowInEasing),
                                    shrinkTowards = Alignment.Top,
                                ) + fadeOut(animationSpec = tween(150)),
                            ) {
                                SwitchPreference(
                                    checked = available && injectDeveloperMenu,
                                    onCheckedChange = {
                                        if (available) {
                                            injectDeveloperMenu = it
                                            prefs.edit().putBoolean(HookConfig.KEY_DEV_OPTIONS_MENU, it).apply()
                                        }
                                    },
                                    title = developerMenuTitle,
                                    summary = developerMenuSummary,
                                    enabled = available,
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = entry.key == HookConfig.KEY_KEEP_BACKGROUND && available && checked,
                            enter = expandVertically(
                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                expandFrom = Alignment.Top,
                            ) + fadeIn(animationSpec = tween(200)),
                            exit = shrinkVertically(
                                animationSpec = tween(250, easing = FastOutSlowInEasing),
                                shrinkTowards = Alignment.Top,
                            ) + fadeOut(animationSpec = tween(150)),
                        ) {
                            ArrowPreference(
                                title = backgroundListTitle,
                                summary = backgroundListSummary,
                                onClick = {
                                    onBackgroundWhitelist()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    InfoCard("开关修改后自动保存")
}
}

private data class BackgroundChoice(val packageName: String, val label: String, val isSystem: Boolean? = null)

private fun appPickerIcon(manager: PackageManager, packageName: String): Drawable =
    runCatching { manager.getApplicationIcon(packageName) }.getOrElse {
        runCatching { manager.getApplicationIcon("com.android.shell") }
            .getOrElse { manager.defaultActivityIcon }
    }

@Composable
private fun AppPickerCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    summary: String?,
    icon: Drawable?,
) {
    Card(Modifier.fillMaxWidth()) {
        // The icon is inside the preference's hit/press area, not a sibling.
        CheckboxPreference(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = title,
            summary = summary,
            checkboxLocation = CheckboxLocation.End,
            startAction = if (icon == null) null else {
                {
                    AndroidView(
                        factory = { context ->
                            ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                        },
                        update = { it.setImageDrawable(icon) },
                        modifier = Modifier.padding(end = 16.dp).size(40.dp),
                    )
                }
            },
        )
    }
}

@Composable
private fun BackgroundWhitelistPage(a: ComponentActivity, back: () -> Unit = a::finish) {
    val prefs = a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
    var selected by remember {
        mutableStateOf(prefs.getStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, emptySet()).orEmpty().toSet())
    }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppPickerFilter.USER) }
    var showManualAdd by remember { mutableStateOf(false) }
    val apps = rememberAppPickerData(a) {
        val manager = a.packageManager
        manager.getInstalledApplications(0)
            .filterNot { BackgroundPolicy.isExempt(it.packageName) }
            .map { info ->
                BackgroundChoice(info.packageName,
                    runCatching { info.loadLabel(manager).toString() }.getOrDefault(info.packageName),
                    (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0)
            }
            .sortedWith(compareBy<BackgroundChoice> { it.label.lowercase() }.thenBy { it.packageName })
    }
    // Re-rank on successful reload; checking a row does not move it under the finger.
    val selectedOnEntry = remember(apps.generation) { selected.toSet() }
    val choices = apps.choices
    val knownPackages = remember(choices) { choices.mapTo(HashSet<String>()) { it.packageName } }
    val missing = selected.filterNot { it in knownPackages || BackgroundPolicy.isExempt(it) }
        .sorted().map { BackgroundChoice(it, "未知") }
    val visible = (missing + choices).filter {
        val matchesCategory = filter.matches(when (it.isSystem) { true -> 2; false -> 1; null -> 0 }, it.packageName in selected)
        matchesCategory && (query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true))
    }.sortedWith(
        compareBy<BackgroundChoice> { if (it.packageName in selectedOnEntry) 0 else 1 }
            .thenBy { if (it.isSystem == true) 1 else 0 }
            .thenBy { it.label.lowercase() }
            .thenBy { it.packageName },
    )
    fun save(next: Set<String>) {
        selected = next
        prefs.edit().putStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, next).apply()
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            SmallTopAppBar(
                title = "后台保留白名单",
                navigationIcon = {
                    IconButton(onClick = back) {
                        Icon(MiuixIcons.Back, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showManualAdd = true }) {
                        Icon(MiuixIcons.Add, contentDescription = "手动添加")
                    }
                },
            )
        },
    ) { innerPadding ->
        ManualAppPickerDialog(showManualAdd, allowUid = false,
            onDismiss = { showManualAdd = false },
            onAdd = { key ->
                save(selected + key.removePrefix("pkg:"))
                query = ""
                filter = AppPickerFilter.SELECTED
            })
        AppPickerRefreshList(
            data = apps,
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            item {
                IntroCard(
                    "选中的应用划卡后不会被强杀，不选择任何应用时默认全不杀，系统原有豁免的应用（微信、QQ等）不显示。选择后立即保存")
            }
            item {
                AppSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    label = "搜索应用名或包名",
                )
            }
            item { AppPickerFilterTags(filter, { filter = it }) }
            item {
                AppPickerStatus(if (selected.isEmpty()) "当前保留全部应用" else "已选择 ${selected.size} 个应用")
            }
            items(visible, key = { it.packageName }) { choice ->
                val icon = remember(choice.packageName, apps.generation) {
                    appPickerIcon(a.packageManager, choice.packageName)
                }
                AppPickerCheckbox(
                    checked = choice.packageName in selected,
                    onCheckedChange = { checked ->
                        save(if (checked) selected + choice.packageName else selected - choice.packageName)
                    },
                    title = choice.label,
                    summary = choice.packageName,
                    icon = icon,
                )
            }
            if (!apps.loading && visible.isEmpty()) {
                item { InfoCard("没有匹配的应用") }
            }
        }
    }
}

private data class UninstallChoice(
    val key: String,
    val title: String,
    val summary: String,
    val kind: Int,
)

@Composable
private fun UninstallPage(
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
    var keepData by remember { mutableStateOf(prefs.getBoolean(UninstallConfig.KEEP_DATA, true)) }
    val durations = listOf(5, 10, 15, 20, 30)
    var duration by remember {
        mutableIntStateOf(durations.indexOf(UninstallConfig.normalizeTimeoutSeconds(
            prefs.getInt(UninstallConfig.TIMEOUT_SECONDS, UninstallConfig.DEFAULT_TIMEOUT))))
    }
    Group("设置") {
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
    Group("目标方策略") {
        Link("保护名单", "始终拒绝目标为保护名单应用的请求") {
            onBlockedTargets()
        }
        Link("不干预名单", "始终允许目标为不干预名单应用的请求，保护名单优先") {
            onUnmanagedTargets()
        }
    }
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
private fun UninstallHistoryPage(a: ComponentActivity, back: () -> Unit = a::finish) {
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
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            SmallTopAppBar(
                title = "管控记录",
                navigationIcon = {
                    IconButton(onClick = back) {
                        Icon(MiuixIcons.Back, contentDescription = "返回")
                    }
                },
            )
        },
    ) { innerPadding ->
        PullToRefresh(
            isRefreshing = refreshingRequested || (loading && !initialLoading),
            onRefresh = ::refreshRecords,
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
            refreshTexts = listOf("下拉刷新", "松开刷新", "正在刷新", "刷新完成"),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                    item { InfoCard("暂无管控记录") }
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

@Composable
private fun UninstallListPage(
    a: ComponentActivity,
    blacklist: Boolean,
    back: () -> Unit = a::finish,
    blockedTargets: Boolean = false,
    unmanagedTargets: Boolean = false,
) {
    val targetList = blockedTargets || unmanagedTargets
    val prefKey = when {
        blockedTargets -> UninstallConfig.BLOCKED_TARGETS
        unmanagedTargets -> UninstallConfig.UNMANAGED_TARGETS
        blacklist -> UninstallConfig.BLACKLIST
        else -> UninstallConfig.WHITELIST
    }
    val title = when {
        blockedTargets -> "保护名单"
        unmanagedTargets -> "不干预名单"
        blacklist -> "发起方黑名单"
        else -> "发起方白名单"
    }
    val prefs = a.getSharedPreferences(UninstallConfig.PREF_NAME, Context.MODE_PRIVATE)
    var selected by remember(prefKey) {
        mutableStateOf(prefs.getStringSet(prefKey, mutableSetOf()).orEmpty().toSet())
    }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppPickerFilter.USER) }
    var showManualAdd by remember { mutableStateOf(false) }
    val apps = rememberAppPickerData(a) {
        val manager = a.packageManager
        val installed = manager.getInstalledApplications(0)
        val applications = installed.map { info ->
            val label = runCatching { info.loadLabel(manager).toString() }.getOrDefault(info.packageName)
            val isSystem = (info.flags and
                (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
            UninstallChoice(
                "pkg:" + info.packageName,
                label,
                info.packageName,
                if (isSystem) 2 else 1,
            )
        }.sortedWith(compareBy<UninstallChoice> { it.kind }.thenBy { it.title.lowercase() })
        val systemUids = listOf(
            "root" to 0, "daemon" to 1, "bin" to 2,
            "sys" to 3, "system" to 1000, "shell" to 2000,
        )
        val uids = systemUids.map { (name, uid) ->
            UninstallChoice("uid:" + uid, name, "UID " + uid, 3)
        }
        if (targetList) applications else applications + uids
    }
    // Re-rank on successful reload; checking a row does not move it under the finger.
    val selectedOnEntry = remember(apps.generation) { selected.toSet() }
    val choices = apps.choices
    val knownKeys = remember(choices) { choices.mapTo(HashSet<String>()) { it.key } }
    val manualChoices = selected.filterNot { it in knownKeys }.sorted().map { key ->
        if (key.startsWith("uid:")) {
            UninstallChoice(key, "UID " + key.removePrefix("uid:"), "手动添加", 3)
        } else {
            UninstallChoice(key, "未知", key.removePrefix("pkg:"), 0)
        }
    }
    val visible = (manualChoices + choices).filter { choice ->
        val inFilter = (choice.kind != 3 || !targetList) && filter.matches(choice.kind, choice.key in selected)
        inFilter && (query.isBlank() || choice.title.contains(query, true) ||
            choice.summary.contains(query, true) || choice.key.contains(query, true))
    }.sortedWith(
        compareBy<UninstallChoice> { if (it.key in selectedOnEntry) 0 else 1 }
            .thenBy { it.kind }
            .thenBy { it.title.lowercase() }
            .thenBy { it.key },
    )
    fun save(next: Set<String>) {
        selected = next
        prefs.edit().putStringSet(prefKey, next).apply()
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            SmallTopAppBar(
                title = title,
                navigationIcon = {
                    IconButton(onClick = back) {
                        Icon(MiuixIcons.Back, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showManualAdd = true }) {
                        Icon(MiuixIcons.Add, contentDescription = "手动添加")
                    }
                },
            )
        },
    ) { innerPadding ->
        ManualAppPickerDialog(showManualAdd, allowUid = !targetList,
            onDismiss = { showManualAdd = false },
            onAdd = { key ->
                save(selected + key)
                query = ""
                filter = AppPickerFilter.SELECTED
            })
        AppPickerRefreshList(
            data = apps,
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            item {
                IntroCard(
                    when {
                        blockedTargets -> "始终拒绝目标为选中应用的请求，优先于发起方策略"
                        unmanagedTargets -> "始终允许目标为选中应用的请求，保护名单优先"
                        blacklist -> "直接拒绝选中发起方的操作请求"
                        else -> "直接允许选中发起方的操作请求，黑名单优先"
                    },
                )
            }
            item {
                AppSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    label = "搜索...",
                )
            }
            item {
                AppPickerFilterTags(filter, { filter = it }, allowUid = !targetList)
            }
            item {
                AppPickerStatus("已选择 " + selected.size + " 项 · 当前显示 " + visible.size + " 项")
            }
            items(visible, key = { it.key }) { choice ->
                val icon = if (choice.key.startsWith("pkg:")) {
                    remember(choice.key, apps.generation) {
                        appPickerIcon(a.packageManager, choice.key.removePrefix("pkg:"))
                    }
                } else null
                AppPickerCheckbox(
                    checked = choice.key in selected,
                    onCheckedChange = { checked ->
                        save(if (checked) selected + choice.key else selected - choice.key)
                    },
                    title = choice.title,
                    summary = choice.summary,
                    icon = icon,
                )
            }
            if (!apps.loading && visible.isEmpty()) {
                item { InfoCard("没有匹配的项目") }
            }
        }
    }
}

@Composable
private fun UninstallPrompt(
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
    Box(Modifier.fillMaxWidth().padding(12.dp)) {
        Card(Modifier.fillMaxWidth(), cornerRadius = 28.dp, insideMargin = PaddingValues(20.dp)) {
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

@Composable
private fun QuickCommandItem(title: String, summary: String? = null, action: () -> Unit) =
    BasicComponent(title = title, summary = summary, onClick = action)

private data class QuickOption(
    val label: String,
    val primary: Boolean = false,
    val execute: (QuickCommandController.Completion) -> Unit,
)
private data class QuickAction(val title: String, val options: List<QuickOption>, val successMessageOnly: Boolean = false)

@Composable
private fun QuickActionDialog(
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
private fun DeviceControlPage(a: ComponentActivity, back: () -> Unit, onFreezeApps: () -> Unit) {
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
private fun FreezeAppsPage(a: ComponentActivity, back: () -> Unit) {
    val commands = remember(a) { QuickCommandController(a) }
    val rootAvailable = rememberRootAvailable(a)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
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

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            SmallTopAppBar(
                title = "冻结 / 解冻",
                navigationIcon = {
                    IconButton(onClick = back) { Icon(MiuixIcons.Back, contentDescription = "返回") }
                },
            )
        },
    ) { padding ->
        AppPickerRefreshList(
            data = apps,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
        ) {
            item {
                IntroCard("这里包括了作业帮的系统组件，你可以选择冻结或解冻它们。请选择要操作的应用")
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        AppPickerFilterTags(listOf("全部", "已冻结", "未冻结"), filter) { filter = it }
                    }
                    TextButton(
                        if (checkedComponents.isEmpty()) "全选" else "反选",
                        {
                            checkedComponents = apps.choices.map { it.title }.toSet() - checkedComponents
                        },
                        enabled = ready && apps.choices.isNotEmpty(),
                    )
                    TextButton(
                        "取消",
                        { checkedComponents = emptySet() },
                        enabled = canExecute,
                    )
                    TextButton(
                        "完成",
                        { showOperation = true },
                        enabled = canExecute,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
            val visible = apps.choices.filter {
                when (filter) {
                    1 -> it.frozen
                    2 -> !it.frozen
                    else -> true
                }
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
            if (!apps.loading && visible.isEmpty()) item { InfoCard("未找到匹配的系统组件") }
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

private const val SHOW_EXTRA_SETTINGS_EDITOR_ITEMS = false
private const val SETTINGS_EDITOR_DESCRIPTION = "系统设置和属性修改"

private data class EditorToggle(val title: String, val key: String, val system: Boolean)

@Composable
private fun SettingsEditorPage(
    a: ComponentActivity,
    back: () -> Unit,
    onZybosEnv: () -> Unit,
) {
    val commands = remember(a) { QuickCommandController(a) }
    var selected by remember { mutableStateOf<EditorToggle?>(null) }
    var showToggle by remember { mutableStateOf(false) }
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

    fun openToggle(title: String, key: String, system: Boolean = false) {
        ready = false
        checked = false
        selected = EditorToggle(title, key, system)
        showToggle = true
    }

    Page(a, "设置编辑器", back, overlay = {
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
        Group("系统功能") {
            QuickCommandItem("USB 调试") {
                openToggle("USB 调试", "adb_enabled")
            }
            QuickCommandItem("启用自由窗口模式") {
                openToggle("启用自由窗口模式", "enable_freeform_support")
            }
        }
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
                openToggle("认证型 WLAN", "zyb_captiveportal_enabled", system = true)
            }
            QuickCommandItem("禁用下拉面板") {
                openToggle("禁用下拉面板", "control_panelbar")
            }
            Link("环境控制", "切换作业帮系统环境") {
                onZybosEnv()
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
    }
}

@Composable
private fun WorkModePage(a: ComponentActivity, back: () -> Unit) {
    var mode by remember(a) { mutableStateOf(WorkMode.get(a)) }
    var canWrite by remember(a) { mutableStateOf(Settings.System.canWrite(a)) }
    var canWriteSecure by remember(a) { mutableStateOf(QuickCommandController.canWriteSecureSettings(a)) }
    var showSecureGrant by rememberSaveable { mutableStateOf(false) }
    var grantSecure by rememberSaveable { mutableStateOf(true) }
    val grantCommand = "pm ${if (grantSecure) "grant" else "revoke"} ${a.packageName} android.permission.WRITE_SECURE_SETTINGS"
    var shellReady by remember { mutableStateOf(WorkMode.shellReady()) }

    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canWrite = Settings.System.canWrite(a)
                canWriteSecure = QuickCommandController.canWriteSecureSettings(a)
                shellReady = WorkMode.shellReady()
            }
        }
        val received = Shizuku.OnBinderReceivedListener { shellReady = WorkMode.shellReady() }
        val dead = Shizuku.OnBinderDeadListener { shellReady = false }
        val permission = Shizuku.OnRequestPermissionResultListener { _, _ ->
            shellReady = WorkMode.shellReady()
        }
        a.lifecycle.addObserver(observer)
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
        onDispose {
            a.lifecycle.removeObserver(observer)
            Shizuku.removeBinderReceivedListener(received)
            Shizuku.removeBinderDeadListener(dead)
            Shizuku.removeRequestPermissionResultListener(permission)
        }
    }

    Page(a, "工作模式", back, overlay = {
        OverlayDialog(
            show = showSecureGrant,
            title = "写入安全设置",
            summary = "请在有权限的 Shell（例如 adb shell）中执行下面的指令${if (grantSecure) "授予" else "撤销"}权限，完成后返回 Arashi 检查授权状态。",
            onDismissRequest = { showSecureGrant = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoCard(grantCommand)
                TextButton(
                    "复制命令",
                    {
                        a.getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("ADB 授权命令", grantCommand))
                        showSecureGrant = false
                    },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }) {
        IntroCard("默认使用 Root；开启 Shell 后优先使用 Shell，失败时尝试 Root。设置写入失败时继续尝试已授予的写入权限，全部失败后报错")
        Group("备用权限") {
            SwitchPreference(
                title = "写入系统设置",
                summary = if (canWrite) "已授权，点击前往系统设置撤销" else "前往系统设置授权",
                checked = canWrite,
                onCheckedChange = {
                    try {
                        a.startActivity(Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            android.net.Uri.fromParts("package", a.packageName, null),
                        ))
                    } catch (_: android.content.ActivityNotFoundException) {
                        MiuixPages.showMessage(a, "无法打开设置", "此系统未提供修改系统设置的授权页面")
                    }
                },
            )
            SwitchPreference(
                title = "写入安全设置",
                summary = if (canWriteSecure) "已授权，查看撤销权限命令" else "查看并复制 ADB 授权命令",
                checked = canWriteSecure,
                onCheckedChange = { enabled ->
                    grantSecure = enabled
                    showSecureGrant = true
                },
            )
            SwitchPreference(
                title = "使用 Shell 权限执行指令",
                summary = "优先通过 Shizuku 或 Sui 执行指令，失败时尝试 Root",
                checked = mode == WorkMode.SHELL,
                onCheckedChange = { enabled ->
                    mode = if (enabled) WorkMode.SHELL else WorkMode.ROOT
                    mode.save(a)
                },
            )
        }
        when (mode) {
            WorkMode.SHELL -> Group("权限") {
                Link("Shizuku / Sui", if (shellReady) "已授权" else "检查服务并授权") {
                    try {
                        when {
                            !Shizuku.pingBinder() || Shizuku.isPreV11() ->
                                MiuixPages.showMessage(a, "服务不可用", "请启动受支持的 Shizuku 或 Sui")
                            WorkMode.shellReady() -> shellReady = true
                            Shizuku.shouldShowRequestPermissionRationale() ->
                                MiuixPages.showMessage(a, "需要授权", "请在 Shizuku 或 Sui 的应用管理中授权 Arashi")
                            else -> Shizuku.requestPermission(1302)
                        }
                    } catch (_: RuntimeException) {
                        MiuixPages.showMessage(a, "无法请求授权", "请检查 Shizuku 或 Sui 是否正在运行")
                    }
                }
            }
            WorkMode.ROOT -> InfoCard(" 请授予 Arashi 完整的超级用户权限，如果弹出授权对话框请选择允许")
        }

    }
}

@Composable
private fun rememberRootAvailable(a: ComponentActivity): Boolean {
    var available by remember(a) { mutableStateOf(false) }
    var refresh by remember(a) { mutableIntStateOf(0) }
    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        a.lifecycle.addObserver(observer)
        onDispose { a.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(a, refresh) {
        available = withContext(Dispatchers.IO) { QuickCommandController.isRootAvailable() }
    }
    return available
}

@Composable
private fun FreezeModePage(a: ComponentActivity, back: () -> Unit) {
    var mode by remember(a) { mutableStateOf(DeviceFreezeMode.get(a)) }
    val rootAvailable = rememberRootAvailable(a)
    val effectiveMode = if (mode.available(rootAvailable)) mode else DeviceFreezeMode.USER
    Page(a, "冻结方式", back) {
        IntroCard("仅用于「管控和云控」")
        Group("冻结方式") {
            DeviceFreezeMode.values().forEach { option ->
                CheckboxPreference(
                    title = option.title,
                    summary = "pm ${option.command} · ${option.summary}",
                    checked = effectiveMode == option,
                    enabled = option.available(rootAvailable),
                    checkboxLocation = CheckboxLocation.End,
                    onCheckedChange = { checked ->
                        if (option.available(rootAvailable) && checked) {
                            option.save(a)
                            mode = option
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsPage(
    a: androidx.activity.ComponentActivity,
    onWorkMode: () -> Unit,
    onFreezeMode: () -> Unit,
    onNotifications: () -> Unit,
    onAbout: () -> Unit,
    onLogs: () -> Unit,
) = Page(a, "应用偏好设置") {
    val updatePackagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) com.lijinmu.arashi.tools.UpdatePackageInstaller.install(a, uri)
    }
    val prefs = a.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val logPrefs = remember(a) {
        a.getSharedPreferences(com.lijinmu.arashi.logs.RuntimeLogStore.PREFS, Context.MODE_PRIVATE)
    }
    var loggingEnabled by remember(logPrefs) {
        mutableStateOf(com.lijinmu.arashi.logs.RuntimeLogStore.isEnabled(a))
    }
    var togglingLogs by remember { mutableStateOf(false) }
    val logsScope = rememberCoroutineScope()
    DisposableEffect(logPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == com.lijinmu.arashi.logs.RuntimeLogStore.KEY_ENABLED) {
                loggingEnabled = changed.getBoolean(key, false)
            }
        }
        logPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { logPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val themeNames = listOf("默认", "开启", "关闭")
    val themeModes = listOf(0, 2, 1)
    var selectedTheme by remember {
        mutableIntStateOf(themeModes.indexOf(prefs.getInt("mode", 0)).coerceAtLeast(0))
    }
    // Keep persisted values: 0 = purple, 1 = blue, 2 = system Monet.
    val colorSchemeValues = listOf(1, 0, 2)
    var selectedColorScheme by remember {
        mutableIntStateOf(colorSchemeValues.indexOf(prefs.getInt("color_scheme", 1)).coerceAtLeast(0))
    }
    val launcher = remember(a) { android.content.ComponentName(a, "com.lijinmu.arashi.LauncherAlias") }
    var hidden by remember {
        mutableStateOf(a.packageManager.getComponentEnabledSetting(launcher) ==
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
    }
    var navigationStyle by remember { mutableIntStateOf(prefs.getInt("navigation_style", 0).coerceIn(0, 1)) }
    var moduleActive by rememberSystemServerActivation(a)
    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                moduleActive = isLsposedActive(a)
            }
        }
        a.lifecycle.addObserver(observer)
        onDispose { a.lifecycle.removeObserver(observer) }
    }
    val workPrefs = remember(a) { a.getSharedPreferences("work_mode", Context.MODE_PRIVATE) }
    var workMode by remember(a) { mutableStateOf(WorkMode.get(a)) }
    val rootAvailable = rememberRootAvailable(a)
    var freezeMode by remember(a) { mutableStateOf(DeviceFreezeMode.get(a)) }
    DisposableEffect(workPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            workMode = WorkMode.get(a)
            freezeMode = DeviceFreezeMode.get(a)
        }
        workPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { workPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var useInter by remember(prefs) { mutableStateOf(prefs.getBoolean("use_inter", true)) }
    Group("外观") {
        OverlayDropdownPreference(
            items = listOf("蓝色", "紫色", "系统默认的 Monet 颜色"),
            selectedIndex = selectedColorScheme,
            title = "配色模式",
            onSelectedIndexChange = { index ->
                selectedColorScheme = index
                prefs.edit().putInt("color_scheme", colorSchemeValues[index]).apply()
            },
        )
        OverlayDropdownPreference(
            items = themeNames,
            selectedIndex = selectedTheme,
            title = "深色模式",
            onSelectedIndexChange = { index ->
                selectedTheme = index
                prefs.edit().putInt("mode", themeModes[index]).apply()
            },
        )
        OverlayDropdownPreference(
            items = listOf("默认", "悬浮"),
            selectedIndex = navigationStyle,
            title = "导航栏样式",
            onSelectedIndexChange = { index ->
                navigationStyle = index
                prefs.edit().putInt("navigation_style", index).apply()
            },
        )
        SwitchPreference(
            title = "使用 Inter 字体",
            summary = "在应用内使用 Inter，中文等不支持的字符使用系统字体",
            checked = useInter,
            onCheckedChange = { enabled ->
                useInter = enabled
                prefs.edit().putBoolean("use_inter", enabled).apply()
            },
        )
    }
    Group("工作模式") {
        Link("工作模式", workMode.label) { onWorkMode() }
        Link("冻结方式", (if (freezeMode.available(rootAvailable)) freezeMode else DeviceFreezeMode.USER).title) { onFreezeMode() }
    }
    Group("通知") {
        Link("通知设置", "管理包管理服务管控与 TCP 拦截通知") {
            onNotifications()
        }
    }
    Group("其他") {
        var ignoreHookRestrictions by rememberIgnoreHookRestrictions(a)
        SwitchPreference(
            title = "关闭 Hook 版本限制",
            checked = ignoreHookRestrictions,
            onCheckedChange = { enabled ->
                ignoreHookRestrictions = enabled
                prefs.edit().putBoolean(IGNORE_HOOK_VERSION_LIMITS, enabled).apply()
            },
        )
        SwitchPreference(
            checked = loggingEnabled,
            onCheckedChange = { requested ->
                if (!togglingLogs) {
                    togglingLogs = true
                    loggingEnabled = requested
                    logsScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                        try {
                            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                                com.lijinmu.arashi.logs.RuntimeLogger.setEnabled(a, requested)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            MiuixPages.showMessage(a, "切换日志失败", failure.message ?: "无法更新运行日志状态")
                        } finally {
                            loggingEnabled = com.lijinmu.arashi.logs.RuntimeLogStore.isEnabled(a)
                            togglingLogs = false
                        }
                    }
                }
            },
            title = "运行日志",
            summary = "仅保留最近 12 小时的运行信息与异常",
            enabled = !togglingLogs,
        )
        AnimatedVisibility(
            visible = loggingEnabled,
            enter = expandVertically(
                animationSpec = tween(250, easing = FastOutSlowInEasing),
                expandFrom = Alignment.Top,
            ) + fadeIn(animationSpec = tween(200)),
            exit = shrinkVertically(
                animationSpec = tween(250, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(animationSpec = tween(150)),
        ) {
            ArrowPreference(
                title = "查看日志",
                summary = "查看、复制、导出或清除运行日志",
                enabled = !togglingLogs,
                onClick = { if (!togglingLogs && loggingEnabled) onLogs() },
            )
        }
        Link("选择更新包更新 Arashi") {
            updatePackagePicker.launch(arrayOf("application/vnd.android.package-archive"))
        }
        SwitchPreference(
            checked = hidden,
            onCheckedChange = { requested ->
                if (!isLsposedActive(a)) {
                    moduleActive = false
                } else {
                    try {
                        a.packageManager.setComponentEnabledSetting(
                            launcher,
                            if (requested) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                            else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            android.content.pm.PackageManager.DONT_KILL_APP,
                        )
                        hidden = requested
                        com.lijinmu.arashi.logs.RuntimeLogger.info("Settings", "隐藏桌面图标 = $requested")
                    } catch (error: RuntimeException) {
                        MiuixPages.showMessage(a, "切换失败", "无法更改桌面图标状态：${error.message}")
                    }
                }
            },
            title = "隐藏桌面图标",
            summary = if (moduleActive) "隐藏后仍可从 LSPosed 管理器打开" else "需要先激活 LSPosed 才能隐藏桌面图标",
            enabled = moduleActive,
        )

    }
    Group("关于") {
        Link("关于 Arashi", "有关 Arashi 的更多详细信息页") {
            onAbout()
        }
    }

}

@Composable
private fun AboutCard(
    title: String,
    value: String,
    arrow: Boolean = false,
    externalLink: Boolean = false,
    onClick: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        BasicComponent(
            title = title,
            summary = value,
            onClick = onClick,
            endActions = if (arrow || externalLink) {
                {
                    Icon(
                        if (externalLink) MiuixIcons.Link else MiuixIcons.Basic.ArrowRight,
                        contentDescription = null,
                        modifier = if (externalLink) Modifier.size(22.dp)
                            else Modifier.size(width = 10.dp, height = 16.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                }
            } else null,
        )
    }
}

@Composable
private fun AboutPage(a: androidx.activity.ComponentActivity, back: () -> Unit) = Page(a, "关于 Arashi", back) {
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapAt by remember { mutableLongStateOf(0L) }
    val prefs = remember(a) { a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE) }
    val uiPrefs = remember(a) { a.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var showConsole by remember { mutableStateOf(false) }
    var showUnpublishedHooks by remember { mutableStateOf(false) }
    var disableSnPackageFilter by remember { mutableStateOf(false) }
    var allowZybSystemApi by remember { mutableStateOf(false) }
    OverlayDialog(
        show = showUnpublishedHooks,
        title = "未公开使用的 Hook",
        onDismissRequest = { showUnpublishedHooks = false },
    ) {
        Column {
            SwitchPreference(
                title = "解除 SN 系统包扫描限制",
                checked = disableSnPackageFilter,
                onCheckedChange = { disableSnPackageFilter = it },
            )
            SwitchPreference(
                title = "允许调试调用厂商接口",
                checked = allowZybSystemApi,
                onCheckedChange = { allowZybSystemApi = it },
            )
            SwitchPreference(
                title = "显示控制台",
                checked = showConsole,
                onCheckedChange = { showConsole = it },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton("取消", { showUnpublishedHooks = false }, Modifier.weight(1f))
                TextButton(
                    "保存",
                    {
                        prefs.edit()
                            .putBoolean(HookConfig.KEY_DISABLE_SN_PACKAGE_FILTER, disableSnPackageFilter)
                            .putBoolean(HookConfig.KEY_ALLOW_ZYB_SYSTEM_API, allowZybSystemApi)
                            .apply()
                        uiPrefs.edit().putBoolean(SHOW_CONSOLE_TAB, showConsole).apply()
                        showUnpublishedHooks = false
                    },
                    Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
    AboutCard("版本号", BuildConfig.VERSION_NAME, onClick = {
            val now = SystemClock.elapsedRealtime()
            versionTapCount = if (now - lastVersionTapAt <= 1200L) versionTapCount + 1 else 1
            lastVersionTapAt = now
            if (versionTapCount >= 7) {
                versionTapCount = 0
                lastVersionTapAt = 0L
                disableSnPackageFilter = prefs.getBoolean(HookConfig.KEY_DISABLE_SN_PACKAGE_FILTER, false)
                allowZybSystemApi = prefs.getBoolean(HookConfig.KEY_ALLOW_ZYB_SYSTEM_API, false)
                showConsole = uiPrefs.getBoolean(SHOW_CONSOLE_TAB, false)
                showUnpublishedHooks = true
            }
    })
    AboutCard("作者", "李瑾沐", arrow = true, onClick = {
        MiuixPages.showDetails(a, "关于作者", "我的名字叫李瑾沐（€rustStore 或者是 H…Hey），一名独立开发者。可以在我的网站或者群聊上找到我")
    })
    AboutCard("Arashi 官网", "arashi.lijinmu.com", externalLink = true, onClick = {
        val url = "https://arashi.lijinmu.com"
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            MiuixPages.showMessage(a, "无法打开链接", "请先安装可打开网页的应用")
        }
    })
    AboutCard("GitHub 仓库", "lijinmu666/Arashi-for-Zybos", externalLink = true, onClick = {
        val url = "https://github.com/lijinmu666/Arashi-for-Zybos"
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            MiuixPages.showMessage(a, "无法打开链接", "请先安装可打开网页的应用")
        }
    })
    AboutCard("Telegram", "t.me/asi_zyb", externalLink = true, onClick = {
        val url = "https://t.me/asi_zyb"
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            MiuixPages.showMessage(a, "无法打开链接", "请先安装可打开网页的应用")
        }
    })
    AboutCard("QQ 群聊", "加入 Arashi 用户交流与反馈群", externalLink = true, onClick = {
        val url = "https://qun.qq.com/universal-share/share?ac=1&authKey=i%2Bh3ZyTelsMfhjWvc8srNCHnS4BMGrsr4hj1fDcEXx0fC5ECgHyUjh45kS5qiQ3W&busi_data=eyJncm91cENvZGUiOiIxMTI1MTkwMzUwIiwidG9rZW4iOiIrRFg2KzdBTHhRRlZKODZjUUt2U2gySFRBaHFBeFNIYTdFTFc0emcydXJuTEZsN1dvS3MwT1J4ZFF2dnNJNUhOIiwidWluIjoiODQxNTYzNjAifQ%3D%3D&data=PB0LIOhizgFR_GzQFzdDn6FEbw0rzkzMw5JbqCzMZp0t72lHOOiSfSqMcISpvsGOvjkcACA_44t9aKGSV3GaNQ&svctype=4&tempid=h5_group_info"
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            MiuixPages.showMessage(a, "无法打开链接", "请先安装可打开网页的应用")
        }
    })
     AboutCard("lijinmu.com", "前往我的主页", externalLink = true, onClick = {
        val url = "https://lijinmu.com"
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            MiuixPages.showMessage(a, "无法打开链接", "请先安装可打开网页的应用")
        }
    })
}

@Composable
private fun NotificationSettingsPage(a: androidx.activity.ComponentActivity, back: () -> Unit) = Page(a, "通知设置", back) {
    val prefs = a.getSharedPreferences(com.lijinmu.arashi.notifications.NotificationPreferences.PREFS, Context.MODE_PRIVATE)
    IntroCard("按类型设置消息提醒，点按通知可查看对应记录")
    Group("包管理服务管控") {
        listOf(
            com.lijinmu.arashi.notifications.NotificationPreferences.BLOCKED_TARGET to "保护名单拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.BLACKLIST to "黑名单拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.WHITELIST_ONLY_DENIED to "非白名单拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.WHITELIST to "白名单放行",
            com.lijinmu.arashi.notifications.NotificationPreferences.TIMEOUT to "验证超时自动拒绝",
            com.lijinmu.arashi.notifications.NotificationPreferences.SCREEN_OFF to "息屏自动拒绝",
        ).forEach { (key, title) ->
            var checked by remember(key) { mutableStateOf(prefs.getBoolean(key, true)) }
            SwitchPreference(
                checked = checked,
                onCheckedChange = {
                    checked = it
                    prefs.edit().putBoolean(key, it).apply()
                    if (it) com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
                },
                title = title,
            )
        }
    }
    Group("TCP 服务") {
        val key = com.lijinmu.arashi.notifications.NotificationPreferences.TCP
        var checked by remember { mutableStateOf(prefs.getBoolean(key, true)) }
        SwitchPreference(
            checked = checked,
            onCheckedChange = {
                checked = it
                prefs.edit().putBoolean(key, it).apply()
                if (it) com.lijinmu.arashi.notifications.AppNotifications.requestPermissionIfNeeded(a)
            },
            title = "login.fail 拦截成功",
        )
    }
    Group("系统") {
        Link("系统通知权限", "允许 Arashi 发送通知，或调整各类通知的声音与显示方式") {
            com.lijinmu.arashi.notifications.AppNotifications.openSettings(a)
        }
    }
}

@Composable
private fun ZybosEnvPage(a: ComponentActivity, back: () -> Unit = a::finish) = Page(a, "环境控制", back) {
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
    IntroCard("这些开关很危险，请谨慎使用，更改环境会影响登录和激活。重启应用或系统后写入生效")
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
private fun ZybosConsolePage(a: ComponentActivity) {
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

    Page(a, "控制台") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(Modifier.widthIn(max = 1000.dp).fillMaxWidth()) {
                val twoColumns = maxWidth >= 720.dp
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        "需要 Root · 适配 AIbangOS 9.1.2。系统 Hook 可能影响查询和执行结果。",
                        modifier = Modifier.padding(horizontal = 12.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1,
                    )
                    if (twoColumns) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                display()
                                status()
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                appControl()
                                pageControl()
                                packageControl()
                            }
                        }
                    } else {
                        display()
                        status()
                        appControl()
                        pageControl()
                        packageControl()
                    }
                }
            }
        }
    }
    OverlayDialog(show = showApps, title = "选择应用", onDismissRequest = { showApps = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppSearchBar(query = query, onQueryChange = { query = it }, label = "搜索应用名或包名")
            AppPickerFilterTags(filter, { filter = it })
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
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
