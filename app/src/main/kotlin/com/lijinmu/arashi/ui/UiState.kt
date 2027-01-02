package com.lijinmu.arashi.ui

import android.app.Activity
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lijinmu.arashi.tools.QuickCommandController
import com.lijinmu.arashi.xposed.HookScopes
import com.lijinmu.arashi.xposed.ModuleRuntimeStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun isLsposedActive(context: Context): Boolean {
    return HookScopes.isSystemServerActive(context)
}

@Composable
internal fun rememberSystemServerActivation(a: androidx.activity.ComponentActivity): MutableState<Boolean> {
    val active = remember(a) { mutableStateOf(isLsposedActive(a)) }
    LaunchedEffect(a) {
        while (true) {
            if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                active.value = withContext(Dispatchers.IO) { HookScopes.read(a).systemActive }
            }
            delay(1000)
        }
    }
    return active
}

@Composable
internal fun rememberModuleRuntimeStatus(a: ComponentActivity): State<ModuleRuntimeStatus?> {
    val status = remember(a) { mutableStateOf<ModuleRuntimeStatus?>(null) }
    LaunchedEffect(a) {
        suspend fun refresh() {
            status.value = withContext(Dispatchers.IO) {
                // Preserve the existing remote settings and system activation synchronization.
                HookScopes.read(a)
                HookScopes.readModuleStatus(a)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                launch { refresh() }
            }
        }
        a.lifecycle.addObserver(observer)
        if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) refresh()
        try {
            awaitCancellation()
        } finally {
            a.lifecycle.removeObserver(observer)
        }
    }
    return status
}

internal const val IGNORE_HOOK_VERSION_LIMITS = com.lijinmu.arashi.xposed.HookConflictPolicy.IGNORE_KEY

@Composable
internal fun rememberIgnoreHookRestrictions(a: Activity): MutableState<Boolean> {
    val prefs = remember(a) { a.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    val state = remember(prefs) { mutableStateOf(prefs.getBoolean(IGNORE_HOOK_VERSION_LIMITS, false)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == IGNORE_HOOK_VERSION_LIMITS) {
                state.value = changed.getBoolean(key, false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

@Composable
internal fun rememberRootAvailable(a: ComponentActivity): Boolean {
    var available by remember(a) { mutableStateOf(false) }
    var refresh by remember(a) { mutableIntStateOf(0) }
    DisposableEffect(a) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        a.lifecycle.addObserver(observer)
        onDispose { a.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(a, refresh) {
        available = withContext(Dispatchers.IO) { QuickCommandController.isRootAvailable() }
    }
    return available
}
