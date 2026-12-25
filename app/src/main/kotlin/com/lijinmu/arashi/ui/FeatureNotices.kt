package com.lijinmu.arashi.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog

internal enum class FeatureNotice(val message: String) {
    LEARNING_APPS("从初中年级开始，桌面默认不显示「素养」和「精选应用」，在这里打开也没用。"),
    RESTRICTED_SETTINGS("这个功能不会在设置主页面添加入口。自行打开对应的活动后才能看到效果，例如使用 ActivityManager。"),
    FREEFORM("先在「设置编辑器」中打开「启用自由窗口模式」，再打开「Hook 设置 → 桌面」的「恢复最近任务菜单」。长按最近任务中的应用图标才能看到效果。"),
    NOTIFICATION_DOTS("先打开「主屏幕设置」中的「通知圆点」，桌面才能显示数字角标。"),
    CAPTIVE_PORTAL("该设置跟随家长端「认证型 WiFi」管控，如果在这里干预可能会稍后被管控服务写回原值。"),
    ;

    fun isSuppressed(context: Context): Boolean = preferences(context).getBoolean(name, false)

    fun suppress(context: Context) {
        preferences(context).edit().putBoolean(name, true).apply()
    }

    companion object {
        private fun preferences(context: Context) =
            context.getSharedPreferences("feature_notices", Context.MODE_PRIVATE)

        fun reset(context: Context) = preferences(context).edit().clear().apply()
    }
}

@Composable
internal fun FeatureNoticeDialog(context: Context, notice: FeatureNotice?, onClose: () -> Unit) {
    if (notice == null) return
    key(notice) {
        var suppress by rememberSaveable { mutableStateOf(false) }
        OverlayDialog(show = true, onDismissRequest = {}) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(notice.message)
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(value = suppress, role = Role.Checkbox) { suppress = it }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Checkbox(
                        state = ToggleableState(suppress),
                        onClick = null,
                        modifier = Modifier.scale(0.8f),
                    )
                    Text("不再提示", fontWeight = FontWeight.Bold)
                }
                TextButton(
                    "知道了",
                    {
                        if (suppress) notice.suppress(context)
                        onClose()
                    },
                    Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
