package com.lijinmu.arashi.ui

import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lijinmu.arashi.tools.OnlineUpdateChecker
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.lijinmu.arashi.Main
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Enum names form a stable, Bundle-saveable route format without reflection/serialization.
internal enum class ArashiRoute : NavKey {
    Main, HookSettings, BackgroundWhitelist, TcpHistory, UninstallSettings,
    UninstallWhitelist, UninstallBlacklist, UninstallBlockedTargets, UninstallUnmanagedTargets,
    UninstallHistory, Notifications, About, ZybosEnv, DeviceControl, FreezeApps,
    SettingsEditor, WorkModeSettings, FreezeModeSettings, Console, SetupWizard, LauncherLayout,
    HookFramework, HookInstaller, HookSettingsApp, HookSystemUi, HookLauncher, HookOther, HookSearch,
}

private val hookRoutes = mapOf(
    "系统框架" to ArashiRoute.HookFramework,
    "软件包安装程序" to ArashiRoute.HookInstaller,
    "设置" to ArashiRoute.HookSettingsApp,
    "系统界面" to ArashiRoute.HookSystemUi,
    "桌面" to ArashiRoute.HookLauncher,
    "其它" to ArashiRoute.HookOther,
)

private val ArashiBackStackSaver = Saver<NavBackStack, ArrayList<String>>(
    save = { stack -> ArrayList(stack.map { (it as ArashiRoute).name }) },
    restore = { names ->
        val routes = names.mapNotNull { name -> ArashiRoute.entries.find { it.name == name } }
        navBackStackOf(*routes.ifEmpty { listOf(ArashiRoute.Main) }.toTypedArray())
    },
)

@Composable
internal fun MainNavigationPage(a: Main) {
    // Observe the Activity, not a pager tab, so returning to Arashi also checks.
    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) OnlineUpdateChecker.checkIfDue(a)
        }
        a.lifecycle.addObserver(observer)
        onDispose { a.lifecycle.removeObserver(observer) }
    }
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
                    { open(ArashiRoute.TcpHistory) }, { open(ArashiRoute.BackgroundWhitelist) },
                    onCategory = { title -> hookRoutes[title]?.let(open) },
                    onSearch = { open(ArashiRoute.HookSearch) })
                ArashiRoute.HookSearch -> HookPage(a, back,
                    { open(ArashiRoute.TcpHistory) }, { open(ArashiRoute.BackgroundWhitelist) },
                    searchPage = true)
                ArashiRoute.HookFramework, ArashiRoute.HookInstaller, ArashiRoute.HookSettingsApp,
                ArashiRoute.HookSystemUi, ArashiRoute.HookLauncher, ArashiRoute.HookOther -> HookPage(
                    a, back, { open(ArashiRoute.TcpHistory) }, { open(ArashiRoute.BackgroundWhitelist) },
                    categoryKey = hookRoutes.entries.first { it.value == destination }.key,
                )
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
                ArashiRoute.SetupWizard -> SetupWizard(a, replay = true, finish = back)
                ArashiRoute.Console -> ZybosConsolePage(a, back)
                ArashiRoute.LauncherLayout -> LauncherLayoutPage(a, back)
                ArashiRoute.Main -> ArashiNavigation(a) { tab ->
                    when (tab) {
                        ArashiTab.Home -> HomePage(a, onAbout = { open(ArashiRoute.About) })
                        ArashiTab.Features -> FeaturesPage(a,
                            onHookSettings = { open(ArashiRoute.HookSettings) },
                            onUninstallSettings = { open(ArashiRoute.UninstallSettings) })
                        ArashiTab.Tools -> ToolsPage(a,
                            onDeviceControl = { open(ArashiRoute.DeviceControl) },
                            onSettingsEditor = { open(ArashiRoute.SettingsEditor) },
                            onConsole = { open(ArashiRoute.Console) },
                            onLauncherLayout = { open(ArashiRoute.LauncherLayout) })
                        ArashiTab.Settings -> SettingsPage(a,
                            onWorkMode = { open(ArashiRoute.WorkModeSettings) },
                            onFreezeMode = { open(ArashiRoute.FreezeModeSettings) },
                            onNotifications = { open(ArashiRoute.Notifications) },
                            onSetupWizard = { open(ArashiRoute.SetupWizard) })
                    }
                }
            }
        }
    }
}
