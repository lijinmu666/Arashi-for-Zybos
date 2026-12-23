// Adapted from compose-miuix-ui/miuix v0.9.4 example AboutPage.kt
// Copyright 2025, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.lijinmu.arashi.ui

import android.content.Context
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.*
import top.yukonga.miuix.kmp.icon.extended.Back
import android.content.Intent
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.ImageView
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.ui.effect.BgEffectBackground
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
internal fun AboutPage(a: ComponentActivity, back: () -> Unit) {
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapAt by remember { mutableLongStateOf(0L) }
    val prefs = remember(a) { a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE) }
    var showAuthor by remember { mutableStateOf(false) }
    var showUnpublishedHooks by remember { mutableStateOf(false) }
    var disableSnPackageFilter by remember { mutableStateOf(false) }
    var allowZybSystemApi by remember { mutableStateOf(false) }

    val state = rememberLazyListState()
    val progress by remember(state) {
        derivedStateOf {
            val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
            when {
                state.firstVisibleItemIndex > 0 -> 1f
                first == null || first.size == 0 -> 0f
                else -> (state.firstVisibleItemScrollOffset.toFloat() / first.size).coerceIn(0f, 1f)
            }
        }
    }
    val scheme = MiuixTheme.colorScheme
    val dark = scheme.background.luminance() < 0.4f
    val backdrop = if (android.os.Build.VERSION.SDK_INT >= 33) rememberLayerBackdrop() else null
    val blend = remember(dark) {
        if (dark) listOf(
            BlendColorEntry(Color(0x4DA9A9A9), BlurBlendMode.Luminosity),
            BlendColorEntry(Color(0x1A9C9C9C), BlurBlendMode.PlusDarker),
        ) else listOf(
            BlendColorEntry(Color(0x340034F9), BlurBlendMode.Overlay),
            BlendColorEntry(Color(0xB3FFFFFF), BlurBlendMode.HardLight),
        )
    }
    val glass = if (backdrop == null) Modifier else Modifier.textureBlur(
        backdrop = backdrop,
        shape = RoundedCornerShape(16.dp),
        blurRadius = 60f,
        noiseCoefficient = BlurDefaults.NoiseCoefficient,
        colors = BlurDefaults.blurColors(
            blendColors = blend, brightness = 0f, contrast = 1f, saturation = 1f,
        ),
    )
    val tint = if (backdrop == null) scheme.surfaceContainer.copy(alpha = 0.46f) else Color.Transparent
    BgEffectBackground(
        dynamicBackground = true,
        isFullSize = true,
        modifier = Modifier.fillMaxSize(),
        bgModifier = if (backdrop == null) Modifier else Modifier.layerBackdrop(backdrop),
        alpha = { 1f - progress },
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                val fade = ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f)
                SmallTopAppBar(
                    title = "关于 Arashi",
                    titleColor = scheme.onSurface.copy(alpha = fade),
                    color = scheme.surface.copy(alpha = fade),
                    navigationIcon = {
                        IconButton(onClick = back) {
                            Icon(MiuixIcons.Back, contentDescription = "返回", tint = scheme.onSurface)
                        }
                    },
                )
            },
        ) { padding ->
            ReadingPane(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = state,
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 32.dp,
                        start = 12.dp, end = 12.dp,
                    ),
                ) {
                    item("identity") { AboutIdentity(a) { progress } }
                    item("details") {
                        Box {
                            Spacer(Modifier.fillParentMaxHeight())
                            Column(Modifier.fillMaxWidth()) {
                                AboutGroup("应用信息", glass, tint) {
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
                                AboutGroup("链接", glass, tint) {
                                    ExternalLink(a, "Arashi 官网", "arashi.lijinmu.com", "https://arashi.lijinmu.com")
                                    ExternalLink(a, "GitHub 仓库", "lijinmu666/Arashi-for-Zybos", "https://github.com/lijinmu666/Arashi-for-Zybos")
                                    ExternalLink(a, "Telegram", "t.me/asi_zyb", "https://t.me/asi_zyb")
                                    ExternalLink(a, "QQ 群聊", "加入 Arashi 用户交流与反馈群", "https://qun.qq.com/universal-share/share?ac=1&authKey=i%2Bh3ZyTelsMfhjWvc8srNCHnS4BMGrsr4hj1fDcEXx0fC5ECgHyUjh45kS5qiQ3W&busi_data=eyJncm91cENvZGUiOiIxMTI1MTkwMzUwIiwidG9rZW4iOiIrRFg2KzdBTHhRRlZKODZjUUt2U2gySFRBaHFBeFNIYTdFTFc0emcydXJuTEZsN1dvS3MwT1J4ZFF2dnNJNUhOIiwidWluIjoiODQxNTYzNjAifQ%3D%3D&data=PB0LIOhizgFR_GzQFzdDn6FEbw0rzkzMw5JbqCzMZp0t72lHOOiSfSqMcISpvsGOvjkcACA_44t9aKGSV3GaNQ&svctype=4&tempid=h5_group_info")
                                }
                            }
                        }
                    }
                }
            }
            MiuixPages.MessageDialog(a)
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
        }
    }
}

@Composable
private fun AboutGroup(title: String, glass: Modifier, tint: Color, rows: @Composable ColumnScope.() -> Unit) {
    Text(title, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 14.sp)
    Card(
        modifier = Modifier.fillMaxWidth().then(glass),
        colors = CardDefaults.defaultColors(tint, Color.Transparent),
    ) { Column(content = rows) }
}

@Composable
private fun AboutIdentity(a: ComponentActivity, progress: () -> Float) {
    val icon = remember(a) { a.packageManager.getApplicationIcon(a.applicationInfo) }
    Column(
        Modifier.fillMaxWidth().graphicsLayer {
            translationY = size.height * progress()
        }.padding(top = 92.dp, bottom = 110.dp),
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
            modifier = Modifier.size(88.dp).graphicsLayer {
                val p = ((progress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                alpha = 1f - p
                scaleX = 1f - p * 0.05f
                scaleY = scaleX
            }.clip(RoundedCornerShape(24.dp)),
        )
        Text(
            "Arashi",
            modifier = Modifier.graphicsLayer { alpha = 1f - ((progress() - 0.2f) / 0.15f).coerceIn(0f, 1f) },
            fontSize = 35.sp, fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            modifier = Modifier.graphicsLayer { alpha = 1f - ((progress() - 0.05f) / 0.15f).coerceIn(0f, 1f) },
            fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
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
