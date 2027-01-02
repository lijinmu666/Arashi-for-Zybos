package com.lijinmu.arashi.ui

import android.app.WallpaperManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lijinmu.arashi.wallpaper.LiveWallpaperPickerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog

@Composable
internal fun LiveWallpaperPickerPage(a: LiveWallpaperPickerActivity) {
    var applying by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var homeOnly by remember { mutableStateOf(false) }
    var lockOnly by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()
    fun setWallpaper(which: Int) {
        if (applying) return
        choosing = false
        applying = true
        error = null
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) { a.applyWallpaper(which) }
            if (result.isEmpty()) a.finishSuccess()
            else {
                error = result
                applying = false
            }
        }
    }
    BackHandler(enabled = applying) {}
    Page(a, "设置动态壁纸", { if (!applying) a.finish() }) {
        Group {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("将「${a.wallpaperLabel}」设置为动态壁纸？")
                Text("Arashi 将使用系统壁纸服务应用所选动态壁纸，不提供预览。")
                error?.let { Text(it) }
                if (applying) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), height = 6.dp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton("取消", { a.finish() }, Modifier.weight(1f), enabled = !applying)
                    TextButton("确定", {
                        if (!applying) {
                            homeOnly = a.supportsHomeOnly()
                            lockOnly = a.supportsIndependentLock()
                            choosing = true
                        }
                    }, Modifier.weight(1f), enabled = !applying,
                        colors = ButtonDefaults.textButtonColorsPrimary())
                }
            }
        }
        OverlayDialog(
            show = choosing,
            title = "设置壁纸范围",
            summary = if (!lockOnly) "当前系统不支持独立锁屏动态壁纸" else null,
            onDismissRequest = { choosing = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton("主屏幕", { setWallpaper(WallpaperManager.FLAG_SYSTEM) },
                    Modifier.fillMaxWidth(), enabled = homeOnly)
                TextButton("锁屏", { setWallpaper(WallpaperManager.FLAG_LOCK) },
                    Modifier.fillMaxWidth(), enabled = lockOnly)
                TextButton("主屏幕和锁屏", {
                    setWallpaper(WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                }, Modifier.fillMaxWidth(), colors = ButtonDefaults.textButtonColorsPrimary())
                TextButton("取消", { choosing = false }, Modifier.fillMaxWidth())
            }
        }
    }
}
