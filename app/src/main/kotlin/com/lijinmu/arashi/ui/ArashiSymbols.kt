package com.lijinmu.arashi.ui

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Device
import top.yukonga.miuix.kmp.icon.symbol.PadDevice
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.icon.symbol.NumericPasswordWithFrame
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Maintenance
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.ControlCenter
import top.yukonga.miuix.kmp.icon.symbol.Security1
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.toImageVector

/** Miuix variable symbols at the default regular weight. */
internal object ArashiSymbols {
    val Device by lazy { MiuixIcons.Symbol.Device.toImageVector() }
    val PadDevice by lazy { MiuixIcons.Symbol.PadDevice.toImageVector() }
    val Processor by lazy { MiuixIcons.Symbol.Processor.toImageVector() }
    val NumericPasswordWithFrame by lazy { MiuixIcons.Symbol.NumericPasswordWithFrame.toImageVector() }
    val Tags by lazy { MiuixIcons.Symbol.Tags.toImageVector() }
    val HomeScreen by lazy { MiuixIcons.Symbol.HomeScreen.toImageVector() }
    val Maintenance by lazy { MiuixIcons.Symbol.Maintenance.toImageVector() }
    val AppSettings by lazy { MiuixIcons.Symbol.AppSettings.toImageVector() }
    val ControlCenter by lazy { MiuixIcons.Symbol.ControlCenter.toImageVector() }
    val Security1 by lazy { MiuixIcons.Symbol.Security1.toImageVector() }
    val Prohibit by lazy { MiuixIcons.Symbol.Prohibit.toImageVector() }
    val Tune by lazy { MiuixIcons.Symbol.Tune.toImageVector() }
    val Search by lazy { MiuixIcons.Symbol.Search.toImageVector() }
    val Play by lazy { MiuixIcons.Symbol.Play.toImageVector() }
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
