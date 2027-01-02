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
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

private data class AccentColors(
    val primary: Long,
    val primaryVariant: Long,
    val onPrimaryVariant: Long,
    val disabledPrimary: Long,
    val disabledPrimarySlider: Long,
    val primaryContainer: Long,
    val tertiaryContainer: Long,
    val onTertiaryContainer: Long,
) {
    fun toColorScheme(dark: Boolean): Colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = Color(primary),
        primaryVariant = Color(primaryVariant),
        onPrimaryVariant = Color(onPrimaryVariant),
        disabledPrimary = Color(disabledPrimary),
        disabledPrimaryButton = Color(disabledPrimary),
        disabledPrimarySlider = Color(disabledPrimarySlider),
        primaryContainer = Color(primaryContainer),
        tertiaryContainer = Color(tertiaryContainer),
        onTertiaryContainer = Color(onTertiaryContainer),
    )
}

private data class AccentPalette(val light: AccentColors, val dark: AccentColors)

private val DeepPurplePalette = AccentPalette(
    light = AccentColors(
        primary = 0xFF5B3FC4,
        primaryVariant = 0xFF4A2FA8,
        onPrimaryVariant = 0xFFD8CCFF,
        disabledPrimary = 0xFFCFC4EE,
        disabledPrimarySlider = 0xFFB8A8E0,
        primaryContainer = 0xFF6A4BD4,
        tertiaryContainer = 0xFFEAE3FF,
        onTertiaryContainer = 0xFF4A2FA8,
    ),
    dark = AccentColors(
        primary = 0xFF9E7DFF,
        primaryVariant = 0xFF8663F0,
        onPrimaryVariant = 0xFFE0D6FF,
        disabledPrimary = 0xFF3A2D5E,
        disabledPrimarySlider = 0xFF4C3B78,
        primaryContainer = 0xFF5B3FC4,
        tertiaryContainer = 0xFF2B2150,
        onTertiaryContainer = 0xFFB7A0FF,
    ),
)

private val GreenPalette = AccentPalette(
    light = AccentColors(
        primary = 0xFF2F9E63,
        primaryVariant = 0xFF24824F,
        onPrimaryVariant = 0xFFC9F2D8,
        disabledPrimary = 0xFFC2E8D0,
        disabledPrimarySlider = 0xFFAEDCC0,
        primaryContainer = 0xFF3CB371,
        tertiaryContainer = 0xFFE3F6EA,
        onTertiaryContainer = 0xFF24824F,
    ),
    dark = AccentColors(
        primary = 0xFF6FD69A,
        primaryVariant = 0xFF52C184,
        onPrimaryVariant = 0xFFD6F5E1,
        disabledPrimary = 0xFF24452F,
        disabledPrimarySlider = 0xFF325F42,
        primaryContainer = 0xFF2F9E63,
        tertiaryContainer = 0xFF1F3A2B,
        onTertiaryContainer = 0xFF8FE0B0,
    ),
)

private val TealPalette = AccentPalette(
    light = AccentColors(
        primary = 0xFF0F9AA8,
        primaryVariant = 0xFF0A7F8C,
        onPrimaryVariant = 0xFFC5F1F5,
        disabledPrimary = 0xFFBFE6EA,
        disabledPrimarySlider = 0xFFA9D9DE,
        primaryContainer = 0xFF25ADBA,
        tertiaryContainer = 0xFFE0F6F8,
        onTertiaryContainer = 0xFF0A7F8C,
    ),
    dark = AccentColors(
        primary = 0xFF5FD3DE,
        primaryVariant = 0xFF3BBCC9,
        onPrimaryVariant = 0xFFD3F6FA,
        disabledPrimary = 0xFF1F454A,
        disabledPrimarySlider = 0xFF2C5E65,
        primaryContainer = 0xFF128E9B,
        tertiaryContainer = 0xFF1B363A,
        onTertiaryContainer = 0xFF8AE2EB,
    ),
)

private val OrangePalette = AccentPalette(
    light = AccentColors(
        primary = 0xFFE07818,
        primaryVariant = 0xFFC46710,
        onPrimaryVariant = 0xFFFFE3C2,
        disabledPrimary = 0xFFF5D9BC,
        disabledPrimarySlider = 0xFFEBC7A3,
        primaryContainer = 0xFFEE8A2E,
        tertiaryContainer = 0xFFFFF0DF,
        onTertiaryContainer = 0xFFC46710,
    ),
    dark = AccentColors(
        primary = 0xFFFFA94D,
        primaryVariant = 0xFFF08A2A,
        onPrimaryVariant = 0xFFFFE6CC,
        disabledPrimary = 0xFF5A3A1C,
        disabledPrimarySlider = 0xFF7A4E26,
        primaryContainer = 0xFFC96A16,
        tertiaryContainer = 0xFF3D2A17,
        onTertiaryContainer = 0xFFFFC285,
    ),
)

private val RedPalette = AccentPalette(
    light = AccentColors(
        primary = 0xFFE0433C,
        primaryVariant = 0xFFC22F29,
        onPrimaryVariant = 0xFFFFD9D6,
        disabledPrimary = 0xFFF5C7C4,
        disabledPrimarySlider = 0xFFEAB1AD,
        primaryContainer = 0xFFEB5A52,
        tertiaryContainer = 0xFFFFECEA,
        onTertiaryContainer = 0xFFC22F29,
    ),
    dark = AccentColors(
        primary = 0xFFFF7B72,
        primaryVariant = 0xFFF05A50,
        onPrimaryVariant = 0xFFFFDCD8,
        disabledPrimary = 0xFF5C2623,
        disabledPrimarySlider = 0xFF7A3430,
        primaryContainer = 0xFFD43C34,
        tertiaryContainer = 0xFF3E1F1D,
        onTertiaryContainer = 0xFFFFA39C,
    ),
)

private val PinkPalette = AccentPalette(
    light = AccentColors(
        primary = 0xFFDB4A87,
        primaryVariant = 0xFFC1336F,
        onPrimaryVariant = 0xFFFFD9E8,
        disabledPrimary = 0xFFF5C6DB,
        disabledPrimarySlider = 0xFFEAAFC9,
        primaryContainer = 0xFFE86199,
        tertiaryContainer = 0xFFFFE6F0,
        onTertiaryContainer = 0xFFC1336F,
    ),
    dark = AccentColors(
        primary = 0xFFFF8AB8,
        primaryVariant = 0xFFF06AA0,
        onPrimaryVariant = 0xFFFFDCEB,
        disabledPrimary = 0xFF5A2740,
        disabledPrimarySlider = 0xFF7A3557,
        primaryContainer = 0xFFD43F7F,
        tertiaryContainer = 0xFF3D1E2E,
        onTertiaryContainer = 0xFFFFA8CB,
    ),
)

// Persisted values: 0 = deep purple, 1 = blue (Miuix default), 2 = Monet,
// 3 = green, 4 = orange, 5 = red, 6 = teal, 7 = pink.
private fun arashiColorScheme(value: Int, dark: Boolean): Colors {
    val palette = when (value) {
        0 -> DeepPurplePalette
        3 -> GreenPalette
        4 -> OrangePalette
        5 -> RedPalette
        6 -> TealPalette
        7 -> PinkPalette
        else -> return if (dark) darkColorScheme() else lightColorScheme()
    }
    return (if (dark) palette.dark else palette.light).toColorScheme(dark)
}


object MiuixPages {
    private data class Message(
        val title: String,
        val body: String,
        val buttonLabel: String = "知道了",
        val feedback: Boolean = false,
        val id: Long = System.nanoTime(),
    )
    private val messages = WeakHashMap<Activity, MutableState<Message?>>()

    @JvmStatic fun renderHome(a: Main) = render(a) { LaunchPage(a) }
    @JvmStatic fun renderLiveWallpaperPicker(a: com.lijinmu.arashi.wallpaper.LiveWallpaperPickerActivity) =
        render(a) { LiveWallpaperPickerPage(a) }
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
    @JvmStatic fun showMessage(a: Activity, message: String) {
        a.runOnUiThread { messageState(a).value = Message(message, "", feedback = true) }
    }

    @JvmStatic fun showMessage(a: Activity, title: String, body: String) {
        a.runOnUiThread { messageState(a).value = Message(title, body, feedback = true) }
    }

    @JvmStatic fun showDetails(a: Activity, title: String, body: String) {
        a.runOnUiThread { messageState(a).value = Message(title, body) }
    }

    /** Feedback for a shell/command result: status follows the exit code, details stay in the dialog. */
    @JvmStatic fun showCommandResult(a: Activity, success: Boolean, output: String) {
        val title = when {
            !success -> "执行异常"
            output.isBlank() -> "执行成功"
            else -> "执行完成"
        }
        a.runOnUiThread { messageState(a).value = Message(title, output, feedback = true) }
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
                } else {
                    arashiColorScheme(colorScheme, dark)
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
                        Box(Modifier.fillMaxSize().background(colors.background)) {
                            page()
                            // Keep the snackbar host at the Activity root so switching
                            // pages cannot replay or restart an in-flight message.
                            FeedbackSnackbar(a)
                        }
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
    private fun FeedbackSnackbar(a: Activity) {
        val message = messageState(a)
        val current = message.value
        val feedbackHost = remember(current?.id) { SnackbarHostState() }
        LaunchedEffect(current?.id) {
            val result = current ?: return@LaunchedEffect
            if (!result.feedback) return@LaunchedEffect
            val body = result.body.trim()
            val singleLine = body.replace(Regex("\\s+"), " ")
            val detailed = body.length > 80 || body.lines().size > 2
            val preview = body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            val summary = if (detailed) {
                // Keep long output out of the snackbar; the status line is enough,
                // and the full text stays available through "查看详情".
                result.title.ifBlank { preview.take(70) + if (body.length > preview.take(70).length) "…" else "" }
            } else if (result.title.isBlank()) {
                singleLine
            } else if (singleLine.isEmpty() || singleLine == result.title) {
                result.title
            } else {
                result.title + "：" + singleLine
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
        Box(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            SnackbarHost(feedbackHost)
        }
    }

    @Composable
    fun MessageDialog(a: Activity) {
        val message = messageState(a)
        val current = message.value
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
