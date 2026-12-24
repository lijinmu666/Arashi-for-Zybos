package com.lijinmu.arashi.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lijinmu.arashi.tools.SystemIconShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

private fun shapeLabel(context: Context, name: String): String = when (name.removePrefix("com.android.theme.icon.")) {
    "circle" -> "圆形"
    "square" -> "方形"
    "roundedrect", "roundedrectangle" -> "圆角矩形"
    "squircle" -> "方圆形"
    "teardrop" -> "水滴形"
    "hexagon" -> "六边形"
    "pebble" -> "鹅卵石形"
    "flower" -> "花形"
    "taperedrect" -> "渐缩矩形"
    "vessel" -> "容器形"
    else -> runCatching {
        context.packageManager.getApplicationInfo(name, 0).loadLabel(context.packageManager).toString()
    }.getOrDefault(name)
}

@Composable
internal fun SystemIconShapePreference(
    activity: ComponentActivity,
    rootAvailable: Boolean,
    iosEnabled: Boolean,
    onMessage: (String) -> Unit,
) {
    val store = remember(activity) {
        val prefs = activity.getSharedPreferences("system_icon_shape_state", Context.MODE_PRIVATE)
        object : SystemIconShapes.Store {
            override fun load(user: String): String? = prefs.getString("user_$user", null)
            override fun save(user: String, value: String?): Boolean =
                prefs.edit().putString("user_$user", value).commit()
        }
    }
    var snapshot by remember { mutableStateOf<SystemIconShapes.Snapshot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var applying by remember { mutableStateOf(false) }
    var readError by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(rootAvailable, refresh, applying) {
        if (!rootAvailable) {
            snapshot = null
            loading = false
        } else if (!applying) {
            loading = true
            val result = withContext(Dispatchers.IO) { runCatching { SystemIconShapes.read(store) } }
            snapshot = result.getOrNull()
            readError = result.isFailure
            loading = false
        }
    }

    val shapes = snapshot?.shapes().orEmpty()
    val managed = snapshot?.selectedPackage()
    val names = shapes.map { shapeLabel(activity, it.packageName()) }
    val labels = listOf("系统默认") + names.mapIndexed { index, label ->
        if (names.count { it == label } > 1) "$label（${shapes[index].packageName()}）" else label
    }
    val missingSelection = managed != null && shapes.none { it.packageName() == managed }
    val items = when {
        loading || applying -> listOf("读取中")
        !rootAvailable || readError -> listOf("不可用")
        else -> labels + if (missingSelection) listOf("原选择已不可用") else emptyList()
    }
    val selected = when {
        loading || applying || managed == null -> 0
        missingSelection -> labels.size
        else -> shapes.indexOfFirst { it.packageName() == managed } + 1
    }.coerceIn(items.indices)
    OverlayDropdownPreference(
        title = "系统图标遮罩",
        summary = when {
            !rootAvailable -> "需要 Root 权限"
            iosEnabled -> "请先关闭独立的 iOS 样式图标遮罩"
            loading || applying -> "正在读取系统遮罩"
            readError -> "无法读取系统遮罩，请重新打开页面"
            shapes.isEmpty() && managed == null -> "系统未预装可切换的图标遮罩"
            managed == null -> "不干预系统原有图标遮罩"
            else -> "仅使用系统预装的图标形状，部分图标需重启设备刷新"
        },
        items = items,
        selectedIndex = selected,
        enabled = rootAvailable && !iosEnabled && !loading && !applying && !readError && (shapes.isNotEmpty() || managed != null),
        onSelectedIndexChange = { index ->
            val user = snapshot?.user()
            if (user != null && !applying && index in labels.indices && index != selected) {
                val target = shapes.getOrNull(index - 1)?.packageName()
                applying = true
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) { runCatching { SystemIconShapes.select(store, user, target) } }
                        result.onSuccess {
                            snapshot = it
                            onMessage(if (target == null) "已恢复系统默认，不再干预图标遮罩"
                                else "系统遮罩已切换，部分图标需重启桌面或设备刷新")
                        }.onFailure {
                            onMessage(it.message ?: "系统遮罩切换失败")
                        }
                    } finally {
                        applying = false
                    }
                }
            }
        },
    )
}
