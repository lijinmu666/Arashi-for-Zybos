package com.lijinmu.arashi.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lijinmu.arashi.uninstall.UninstallConfig
import com.lijinmu.arashi.xposed.BackgroundPolicy
import com.lijinmu.arashi.xposed.HookConfig
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference

internal data class BackgroundChoice(val packageName: String, val label: String, val isSystem: Boolean? = null)

internal fun appPickerIcon(manager: PackageManager, packageName: String): Drawable =
    runCatching { manager.getApplicationIcon(packageName) }.getOrElse {
        runCatching { manager.getApplicationIcon("com.android.shell") }
            .getOrElse { manager.defaultActivityIcon }
    }

@Composable
internal fun AppPickerCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    summary: String?,
    icon: Drawable?,
) {
    Card(Modifier.fillMaxWidth()) {
        // The icon is inside the preference's hit/press area, not a sibling.
        CheckboxPreference(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = title,
            summary = summary,
            checkboxLocation = CheckboxLocation.End,
            startAction = if (icon == null) null else {
                {
                    AndroidView(
                        factory = { context ->
                            ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                        },
                        update = { it.setImageDrawable(icon) },
                        modifier = Modifier.padding(end = 16.dp).size(40.dp),
                    )
                }
            },
        )
    }
}

@Composable
internal fun BackgroundWhitelistPage(a: ComponentActivity, back: () -> Unit = a::finish) {
    val prefs = a.getSharedPreferences(HookConfig.PREF_NAME, Context.MODE_PRIVATE)
    var selected by remember {
        mutableStateOf(prefs.getStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, emptySet()).orEmpty().toSet())
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppPickerFilter.USER) }
    var showManualAdd by remember { mutableStateOf(false) }
    val apps = rememberAppPickerData(a) {
        val manager = a.packageManager
        manager.getInstalledApplications(0)
            .filterNot { BackgroundPolicy.isExempt(it.packageName) }
            .map { info ->
                BackgroundChoice(info.packageName,
                    runCatching { info.loadLabel(manager).toString() }.getOrDefault(info.packageName),
                    (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0)
            }
            .sortedWith(compareBy<BackgroundChoice> { it.label.lowercase() }.thenBy { it.packageName })
    }
    // Re-rank on successful reload; checking a row does not move it under the finger.
    val selectedOnEntry = remember(apps.generation) { selected.toSet() }
    val choices = apps.choices
    val knownPackages = remember(choices) { choices.mapTo(HashSet<String>()) { it.packageName } }
    val missing = selected.filterNot { it in knownPackages || BackgroundPolicy.isExempt(it) }
        .sorted().map { BackgroundChoice(it, "未知") }
    val visible = (missing + choices).filter {
        val matchesCategory = filter.matches(when (it.isSystem) { true -> 2; false -> 1; null -> 0 }, it.packageName in selected)
        matchesCategory && (query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true))
    }.sortedWith(
        compareBy<BackgroundChoice> { if (it.packageName in selectedOnEntry) 0 else 1 }
            .thenBy { if (it.isSystem == true) 1 else 0 }
            .thenBy { it.label.lowercase() }
            .thenBy { it.packageName },
    )
    fun save(next: Set<String>) {
        selected = next
        prefs.edit().putStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, next).apply()
    }
    ListPage(
        "后台保留白名单", back,
        actions = {
            IconButton(onClick = { showManualAdd = true }) {
                Icon(MiuixIcons.Add, contentDescription = "手动添加")
            }
        },
    ) { innerPadding ->
        ManualAppPickerDialog(showManualAdd, allowUid = false,
            onDismiss = { showManualAdd = false },
            onAdd = { key ->
                save(selected + key.removePrefix("pkg:"))
                query = ""
                filter = AppPickerFilter.SELECTED
            })
        AppPickerRefreshList(
            data = apps,
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            item {
                IntroCard(
                    "选中的应用划卡后不会被强杀，不选择任何应用时默认全不杀，系统原有豁免的应用（微信、QQ等）不显示。选择后立即保存")
            }
            item {
                AppSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    label = "搜索应用名或包名",
                )
            }
            item { AppPickerFilterTags(filter, { filter = it }) }
            item {
                AppPickerStatus(if (selected.isEmpty()) "当前保留全部应用" else "已选择 ${selected.size} 个应用")
            }
            items(visible, key = { it.packageName }) { choice ->
                val icon = remember(choice.packageName, apps.generation) {
                    appPickerIcon(a.packageManager, choice.packageName)
                }
                AppPickerCheckbox(
                    checked = choice.packageName in selected,
                    onCheckedChange = { checked ->
                        save(if (checked) selected + choice.packageName else selected - choice.packageName)
                    },
                    title = choice.label,
                    summary = choice.packageName,
                    icon = icon,
                )
            }
            if (!apps.loading && apps.error == null && visible.isEmpty()) {
                item { EmptyState("没有匹配的应用") }
            }
        }
    }
}

private data class UninstallChoice(
    val key: String,
    val title: String,
    val summary: String,
    val kind: Int,
)

@Composable
internal fun UninstallListPage(
    a: ComponentActivity,
    blacklist: Boolean,
    back: () -> Unit = a::finish,
    blockedTargets: Boolean = false,
    unmanagedTargets: Boolean = false,
) {
    val targetList = blockedTargets || unmanagedTargets
    val prefKey = when {
        blockedTargets -> UninstallConfig.BLOCKED_TARGETS
        unmanagedTargets -> UninstallConfig.UNMANAGED_TARGETS
        blacklist -> UninstallConfig.BLACKLIST
        else -> UninstallConfig.WHITELIST
    }
    val title = when {
        blockedTargets -> "保护名单"
        unmanagedTargets -> "不干预名单"
        blacklist -> "发起方黑名单"
        else -> "发起方白名单"
    }
    val prefs = a.getSharedPreferences(UninstallConfig.PREF_NAME, Context.MODE_PRIVATE)
    var selected by remember(prefKey) {
        mutableStateOf(prefs.getStringSet(prefKey, mutableSetOf()).orEmpty().toSet())
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppPickerFilter.USER) }
    var showManualAdd by remember { mutableStateOf(false) }
    val apps = rememberAppPickerData(a) {
        val manager = a.packageManager
        val installed = manager.getInstalledApplications(0)
        val applications = installed.map { info ->
            val label = runCatching { info.loadLabel(manager).toString() }.getOrDefault(info.packageName)
            val isSystem = (info.flags and
                (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
            UninstallChoice(
                "pkg:" + info.packageName,
                label,
                info.packageName,
                if (isSystem) 2 else 1,
            )
        }.sortedWith(compareBy<UninstallChoice> { it.kind }.thenBy { it.title.lowercase() })
        val systemUids = listOf(
            "root" to 0, "daemon" to 1, "bin" to 2,
            "sys" to 3, "system" to 1000, "shell" to 2000,
        )
        val uids = systemUids.map { (name, uid) ->
            UninstallChoice("uid:" + uid, name, "UID " + uid, 3)
        }
        if (targetList) applications else applications + uids
    }
    // Re-rank on successful reload; checking a row does not move it under the finger.
    val selectedOnEntry = remember(apps.generation) { selected.toSet() }
    val choices = apps.choices
    val knownKeys = remember(choices) { choices.mapTo(HashSet<String>()) { it.key } }
    val manualChoices = selected.filterNot { it in knownKeys }.sorted().map { key ->
        if (key.startsWith("uid:")) {
            UninstallChoice(key, "UID " + key.removePrefix("uid:"), "手动添加", 3)
        } else {
            UninstallChoice(key, "未知", key.removePrefix("pkg:"), 0)
        }
    }
    val visible = (manualChoices + choices).filter { choice ->
        val inFilter = (choice.kind != 3 || !targetList) && filter.matches(choice.kind, choice.key in selected)
        inFilter && (query.isBlank() || choice.title.contains(query, true) ||
            choice.summary.contains(query, true) || choice.key.contains(query, true))
    }.sortedWith(
        compareBy<UninstallChoice> { if (it.key in selectedOnEntry) 0 else 1 }
            .thenBy { it.kind }
            .thenBy { it.title.lowercase() }
            .thenBy { it.key },
    )
    fun save(next: Set<String>) {
        selected = next
        prefs.edit().putStringSet(prefKey, next).apply()
    }
    ListPage(
        title, back,
        actions = {
            IconButton(onClick = { showManualAdd = true }) {
                Icon(MiuixIcons.Add, contentDescription = "手动添加")
            }
        },
    ) { innerPadding ->
        ManualAppPickerDialog(showManualAdd, allowUid = !targetList,
            onDismiss = { showManualAdd = false },
            onAdd = { key ->
                save(selected + key)
                query = ""
                filter = AppPickerFilter.SELECTED
            })
        AppPickerRefreshList(
            data = apps,
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            item {
                IntroCard(
                    when {
                        blockedTargets -> "始终拒绝目标为选中应用的请求，优先于发起方策略"
                        unmanagedTargets -> "始终允许目标为选中应用的请求，保护名单优先"
                        blacklist -> "直接拒绝选中发起方的操作请求"
                        else -> "直接允许选中发起方的操作请求，黑名单优先"
                    },
                )
            }
            item {
                AppSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    label = if (targetList) "搜索应用名或包名" else "搜索应用名、包名或 UID",
                )
            }
            item {
                AppPickerFilterTags(filter, { filter = it }, allowUid = !targetList)
            }
            item {
                AppPickerStatus("已选择 " + selected.size + " 项 · 当前显示 " + visible.size + " 项")
            }
            items(visible, key = { it.key }) { choice ->
                val icon = if (choice.key.startsWith("pkg:")) {
                    remember(choice.key, apps.generation) {
                        appPickerIcon(a.packageManager, choice.key.removePrefix("pkg:"))
                    }
                } else null
                AppPickerCheckbox(
                    checked = choice.key in selected,
                    onCheckedChange = { checked ->
                        save(if (checked) selected + choice.key else selected - choice.key)
                    },
                    title = choice.title,
                    summary = choice.summary,
                    icon = icon,
                )
            }
            if (!apps.loading && apps.error == null && visible.isEmpty()) {
                item { EmptyState("没有匹配的项目") }
            }
        }
    }
}
