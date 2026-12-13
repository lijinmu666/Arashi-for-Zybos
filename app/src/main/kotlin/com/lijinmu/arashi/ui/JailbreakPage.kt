package com.lijinmu.arashi.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.Main
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Guided UI only: no privileged native code is loaded or executed here. */
@Composable
internal fun JailbreakPage(a: Main) = Page(a, "越狱") {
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
        targetValue = if (error) warningColor().copy(alpha = 0.20f)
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
                        2 -> Icons.AutoMirrored.Rounded.FactCheck
                        4 -> Icons.Rounded.HourglassTop
                        5 -> Icons.Rounded.CheckCircle
                        7 -> Icons.Rounded.Download
                        else -> Icons.Rounded.Shield
                    }
                    val statusColor = if (visibleStage == 1 || visibleStage == 6 || visibleStage == 7 || visibleStage == 8 || visibleStage == 9)
                        warningColor() else MiuixTheme.colorScheme.primary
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
                        2 -> "确认设备信息后继续。"
                        3 -> "Arashi 即将开始提权操作。"
                        4 -> "正在处理，请稍候。"
                        5 -> "提权完毕，请前往 KernelSU 继续。"
                        6 -> "提权未完成，可查看详情了解原因。"
                        7 -> "未安装 KernelSU（me.weishu.kernelsu），请先安装。"
                        8 -> "Arashi 已获得超级用户权限，不建议继续提权。"
                        9 -> "Arashi 已获得 KernelSU 的超级用户权限，无需提权。"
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
                            color = warningColor(),
                            textColor = MiuixTheme.colorScheme.background,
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
                                operation.detail.ifBlank { "提权进程已中断，请重启设备后重试。" })
                        }, colors = ButtonDefaults.textButtonColors(
                            color = Color.Transparent,
                            textColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        ))
                        TextButton("返回", { stage = 0 },
                            colors = ButtonDefaults.textButtonColors(
                                color = warningColor(),
                                textColor = MiuixTheme.colorScheme.background,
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
                                color = warningColor(),
                                textColor = MiuixTheme.colorScheme.background,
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
                            color = warningColor(),
                            textColor = MiuixTheme.colorScheme.background,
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
                summary = "在 KernelSU 接管前禁用所有已安装模块。",
                checkboxLocation = CheckboxLocation.End,
            )
            CheckboxPreference(
                checked = softReboot,
                onCheckedChange = { softReboot = it },
                title = "越狱后软重启",
                summary = "越狱成功后重启系统进程而不重启内核。",
                checkboxLocation = CheckboxLocation.End,
            )
        }
    }
}
