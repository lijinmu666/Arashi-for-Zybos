package com.lijinmu.arashi.ui

import android.app.Activity
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.WindowInsetsController
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import com.lijinmu.arashi.Main
import com.lijinmu.arashi.UninstallPromptActivity
import com.lijinmu.arashi.settings.BackgroundWhitelistActivity
import com.lijinmu.arashi.settings.HookSettings
import com.lijinmu.arashi.tcp.TcpHistoryActivity
import com.lijinmu.arashi.uninstall.UninstallHistoryActivity
import com.lijinmu.arashi.uninstall.UninstallListActivity
import com.lijinmu.arashi.uninstall.UninstallSettings
import java.util.WeakHashMap
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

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
