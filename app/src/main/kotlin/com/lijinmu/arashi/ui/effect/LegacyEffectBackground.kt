// Copyright 2026 Arashi contributors
// SPDX-License-Identifier: GPL-3.0-only
package com.lijinmu.arashi.ui.effect

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

/** Android 12 fallback using the same animated control points and palette. */
@Composable
internal fun LegacyEffectBackground(modifier: Modifier = Modifier) {
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.4f
    val type = if (LocalConfiguration.current.smallestScreenWidthDp >= 600) DeviceType.PAD else DeviceType.PHONE
    val preset = remember(type, dark) { BgEffectConfig.get(type, dark, true) }
    val surface = MiuixTheme.colorScheme.surface
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (isActive) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }
    Canvas(modifier) {
        drawRect(surface)
        val stage = time / preset.colorInterpPeriod
        val base = stage.toInt()
        fun palette(index: Int) = when (index.mod(4)) {
            1 -> preset.colors1
            3 -> preset.colors3
            else -> preset.colors2
        }
        val from = palette(base)
        val to = palette(base + 1)
        val fraction = stage - base
        for (i in 0 until 4) {
            val x = preset.points[i * 3]
            val y = preset.points[i * 3 + 1]
            val animatedX = x + sin(time + y) * preset.pointOffset
            val animatedY = y + cos(time + animatedX) * preset.pointOffset
            fun channel(k: Int) = from[i * 4 + k] + (to[i * 4 + k] - from[i * 4 + k]) * fraction
            val color = Color(channel(0), channel(1), channel(2), channel(3))
            drawRect(Brush.radialGradient(
                colors = listOf(color, color.copy(alpha = 0f)),
                center = Offset(animatedX * size.width, (1f - animatedY) * size.height * 0.8f),
                radius = size.maxDimension * 0.75f,
            ))
        }
    }
}
