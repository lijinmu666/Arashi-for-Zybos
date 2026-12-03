package com.lijinmu.arashi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class AppPickerFilter(val title: String) {
    USER("用户"), SYSTEM("系统"), UID("UID"), SELECTED("已选择");

    fun matches(kind: Int, isSelected: Boolean): Boolean = when (this) {
        USER -> kind == 1
        SYSTEM -> kind == 2
        UID -> kind == 3
        SELECTED -> isSelected
    }
}

@Composable
internal fun AppPickerFilterTags(
    filter: AppPickerFilter,
    onFilterChange: (AppPickerFilter) -> Unit,
    allowUid: Boolean = false,
) {
    val options = AppPickerFilter.entries.filter { allowUid || it != AppPickerFilter.UID }
    AppPickerFilterTags(options.map { it.title }, options.indexOf(filter)) { index ->
        onFilterChange(options[index])
    }
}

@Composable
internal fun AppPickerFilterTags(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            // Chip proportions and feedback follow SukiSU Nova's SuperUserMiuix header.
            val isSelected = selectedIndex == index
            Text(
                text = label,
                modifier = Modifier
                    .semantics { selected = isSelected }
                    .clip(CircleShape)
                    .background(if (isSelected) colors.primary else colors.surfaceContainer)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onSelect(index)
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (isSelected) colors.onPrimary else colors.onSurfaceVariantSummary,
            )
        }
    }
}

/** Package existence is deliberately not checked: future/unknown packages are valid entries. */
internal fun manualAppPickerKey(input: String, allowUid: Boolean): String? {
    val value = input.trim()
    val uid = value.removePrefix("uid:").toIntOrNull()
    if (allowUid && uid != null && uid >= 0) return "uid:$uid"
    val packageName = value.removePrefix("pkg:")
    return if (Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*").matches(packageName))
        "pkg:$packageName" else null
}

@Composable
internal fun ManualAppPickerDialog(
    show: Boolean,
    allowUid: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(show) { if (show) { input = ""; error = false } }
    OverlayDialog(show = show, title = "手动添加", onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = input,
                onValueChange = { input = it; error = false },
                modifier = Modifier.fillMaxWidth(),
                label = if (allowUid) "输入数字 UID 或应用包名" else "输入应用包名",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            if (error) Text(if (allowUid) "请输入非负数字 UID 或有效应用包名" else "请输入有效应用包名")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton("取消", onDismiss, Modifier.weight(1f))
                TextButton("确定", {
                    val key = manualAppPickerKey(input, allowUid)
                    if (key == null) error = true else { onAdd(key); onDismiss() }
                }, Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
            }
        }
    }
}

@Composable
internal fun AppPickerStatus(status: String) {
    Text(status, modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
        color = MiuixTheme.colorScheme.primary, style = MiuixTheme.textStyles.footnote1)
}
