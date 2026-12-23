package com.lijinmu.arashi.ui

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.SearchDevice
import top.yukonga.miuix.kmp.icon.extended.ScreenMirroring
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.Scan
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Refresh
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Miuix 0.9.4 icons used by the application. */
internal object ArashiSymbols {
    val Device: ImageVector get() = MiuixIcons.SearchDevice
    val PadDevice: ImageVector get() = MiuixIcons.ScreenMirroring
    val Processor: ImageVector get() = MiuixIcons.Layers
    val NumericPasswordWithFrame: ImageVector get() = MiuixIcons.Scan
    val Tags: ImageVector get() = MiuixIcons.Layers
    val HomeScreen: ImageVector get() = MiuixIcons.Home
    val Maintenance: ImageVector get() = MiuixIcons.Tune
    val AppSettings: ImageVector get() = MiuixIcons.Settings
    val ControlCenter: ImageVector get() = MiuixIcons.GridView
    val Security1: ImageVector get() = MiuixIcons.Blocklist
    val Prohibit: ImageVector get() = MiuixIcons.Blocklist
    val Tune: ImageVector get() = MiuixIcons.Tune
    val Search: ImageVector get() = MiuixIcons.Search
    val Play: ImageVector get() = MiuixIcons.Refresh
}
/** A small trailing chevron for navigation rows. */
internal val RowChevron: ImageVector by lazy {
    ImageVector.Builder(name = "RowChevron", defaultWidth = 10.dp, defaultHeight = 16.dp,
        viewportWidth = 10f, viewportHeight = 16f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(1f, 2f)
            lineTo(3f, 0f)
            lineTo(10f, 8f)
            lineTo(3f, 16f)
            lineTo(1f, 14f)
            lineTo(6f, 8f)
            close()
        }
    }.build()
}
