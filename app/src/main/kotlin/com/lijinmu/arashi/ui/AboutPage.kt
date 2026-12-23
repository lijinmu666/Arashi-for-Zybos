package com.lijinmu.arashi.ui

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.BuildConfig
import com.lijinmu.arashi.xposed.HookConfig
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun AboutRow(
    title: String,
    value: String,
    arrow: Boolean = false,
    externalLink: Boolean = false,
    onClick: () -> Unit,
) {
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

@Composable
internal fun AboutPage(a: androidx.activity.ComponentActivity, back: () -> Unit) = Page(
    a, "关于 Arashi", back,
    pageBackground = { AboutWaveBackground(Modifier.matchParentSize()) },
) {
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapAt by remember { mutableLongStateOf(0L) }
    val prefs = remember(a) { a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE) }
    var showAuthor by remember { mutableStateOf(false) }
    var showUnpublishedHooks by remember { mutableStateOf(false) }
    var disableSnPackageFilter by remember { mutableStateOf(false) }
    var allowZybSystemApi by remember { mutableStateOf(false) }
    OverlayDialog(
        show = showUnpublishedHooks,
        title = "未公开使用的 Hook",
        // Require an explicit Cancel or Save action; ignore outside taps and back requests.
        onDismissRequest = {},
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton("取消", { showUnpublishedHooks = false }, Modifier.weight(1f))
                TextButton(
                    "保存",
                    {
                        prefs.edit()
                            .putBoolean(HookConfig.KEY_DISABLE_SN_PACKAGE_FILTER, disableSnPackageFilter)
                            .putBoolean(HookConfig.KEY_ALLOW_ZYB_SYSTEM_API, allowZybSystemApi)
                            .apply()
                        showUnpublishedHooks = false
                    },
                    Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
    OverlayDialog(
        show = showAuthor,
        onDismissRequest = { showAuthor = false },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton("取消", { showAuthor = false }, Modifier.weight(1f))
            TextButton(
                "主页",
                {
                    showAuthor = false
                    openExternalLink(a, "https://lijinmu.com")
                },
                Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
    AboutIdentity(a)
    Group("应用信息") {
        AboutRow("版本号", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", onClick = {
            val now = SystemClock.elapsedRealtime()
            versionTapCount = if (now - lastVersionTapAt <= 1200L) versionTapCount + 1 else 1
            lastVersionTapAt = now
            if (versionTapCount >= 7) {
                versionTapCount = 0
                lastVersionTapAt = 0L
                disableSnPackageFilter = prefs.getBoolean(HookConfig.KEY_DISABLE_SN_PACKAGE_FILTER, false)
                allowZybSystemApi = prefs.getBoolean(HookConfig.KEY_ALLOW_ZYB_SYSTEM_API, false)
                showUnpublishedHooks = true
            }
        })
        AboutRow("作者", "李瑾沐", arrow = true, onClick = {
            showAuthor = true
        })
    }
    Group("链接") {
        ExternalLink(a, "Arashi 官网", "arashi.lijinmu.com", "https://arashi.lijinmu.com")
        ExternalLink(a, "GitHub 仓库", "lijinmu666/Arashi-for-Zybos", "https://github.com/lijinmu666/Arashi-for-Zybos")
        ExternalLink(a, "Telegram", "t.me/asi_zyb", "https://t.me/asi_zyb")
        ExternalLink(a, "QQ 群聊", "加入 Arashi 用户交流与反馈群", "https://qun.qq.com/universal-share/share?ac=1&authKey=i%2Bh3ZyTelsMfhjWvc8srNCHnS4BMGrsr4hj1fDcEXx0fC5ECgHyUjh45kS5qiQ3W&busi_data=eyJncm91cENvZGUiOiIxMTI1MTkwMzUwIiwidG9rZW4iOiIrRFg2KzdBTHhRRlZKODZjUUt2U2gySFRBaHFBeFNIYTdFTFc0emcydXJuTEZsN1dvS3MwT1J4ZFF2dnNJNUhOIiwidWluIjoiODQxNTYzNjAifQ%3D%3D&data=PB0LIOhizgFR_GzQFzdDn6FEbw0rzkzMw5JbqCzMZp0t72lHOOiSfSqMcISpvsGOvjkcACA_44t9aKGSV3GaNQ&svctype=4&tempid=h5_group_info")
    }
}


@Composable
private fun AboutIdentity(a: ComponentActivity) {
    val icon = remember(a) { a.packageManager.getApplicationIcon(a.applicationInfo) }
    Column(
        Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AndroidView(
            factory = { context ->
                ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
            },
            update = { it.setImageDrawable(icon) },
            modifier = Modifier.size(80.dp).clip(RoundedCornerShape(22.dp)),
        )
        Text(
            "Arashi",
            style = MiuixTheme.textStyles.title1.copy(fontWeight = FontWeight.SemiBold),
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

/** Original layered waves, softly blended against the current Miuix background. */
@Composable
private fun AboutWaveBackground(modifier: Modifier = Modifier) {
    val background = MiuixTheme.colorScheme.background
    val dark = background.luminance() < 0.4f
    val transition = rememberInfiniteTransition(label = "aboutWaves")
    val phase by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wavePhase",
    )
    val strength = if (dark) 0.25f else 0.36f
    val aqua = lerp(background, Color(0xFF4ECAC8), strength)
    val blue = lerp(background, Color(0xFF6599F4), strength)
    val violet = lerp(background, Color(0xFFAC80E8), strength)
    val rose = lerp(background, Color(0xFFF6A3BF), strength)
    val peach = lerp(background, Color(0xFFF8C78A), strength)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        drawRect(Brush.verticalGradient(listOf(blue, background), endY = h * 0.9f))
        fun wave(level: Float, amplitude: Float, direction: Float, colors: List<Color>) {
            val y = h * level
            val offset = h * amplitude
            val drift = phase * offset * 0.28f * direction
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(0f, y + drift)
                cubicTo(w * 0.16f, y - offset + drift, w * 0.32f, y - offset - drift, w * 0.51f, y + drift)
                cubicTo(w * 0.70f, y + offset + drift, w * 0.85f, y + offset - drift, w, y - drift)
                lineTo(w, 0f)
                close()
            }
            drawPath(path, brush = Brush.horizontalGradient(colors, endX = w))
        }
        wave(0.82f, 0.075f, 1f, listOf(aqua, blue, violet))
        wave(0.55f, 0.11f, -1f, listOf(blue, violet, rose))
        wave(0.30f, 0.085f, 1f, listOf(violet, rose, peach))
    }
}

@Composable
private fun ExternalLink(a: ComponentActivity, title: String, summary: String, url: String) {
    AboutRow(title, summary, externalLink = true) {
        openExternalLink(a, url)
    }
}

private fun openExternalLink(a: ComponentActivity, url: String) {
    try {
        a.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
    } catch (_: android.content.ActivityNotFoundException) {
        MiuixPages.showMessage(a, "无法打开链接", "请先安装可打开网页的应用")
    }
}
