package com.lijinmu.arashi.xposed;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.Map;

import io.github.libxposed.service.XposedService;

public final class HookSettingsSync {
    private HookSettingsSync() {
    }

    public static synchronized void publish(Context context, XposedService service) {
        try {
            SharedPreferences local = context.getSharedPreferences(
                    HookConfig.PREF_NAME, Context.MODE_PRIVATE);
            SharedPreferences remote = service.getRemotePreferences(HookConfig.PREF_NAME);
            Map<String, ?> saved = remote.getAll();
            SharedPreferences.Editor editor = remote.edit();
            boolean changed = !Boolean.TRUE.equals(saved.get(HookConfig.KEY_REMOTE_READY));
            Map<String, ?> values = local.getAll();
            for (String key : HookConfig.keys()) {
                HookConfig.SwitchMode mode = HookConfig.switchMode(values, key);
                // Publish the user's intent, not today's effective value. Remote readers
                // must reevaluate defaults after OTA without requiring Arashi to open.
                if (mode == HookConfig.SwitchMode.DEFAULT) {
                    if (saved.containsKey(key)) {
                        editor.remove(key);
                        changed = true;
                    }
                    continue;
                }
                boolean value = mode == HookConfig.SwitchMode.ENABLED;
                if (!Boolean.valueOf(value).equals(saved.get(key))) {
                    editor.putBoolean(key, value);
                    changed = true;
                }
            }
            String shape = HookConfig.iconShape(values.get(HookConfig.KEY_ICON_SHAPE));
            if (!shape.equals(saved.get(HookConfig.KEY_ICON_SHAPE))) {
                editor.putString(HookConfig.KEY_ICON_SHAPE, shape);
                changed = true;
            }
            java.util.Set<String> selected = new java.util.HashSet<>(local.getStringSet(
                    HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, java.util.Collections.emptySet()));
            if (!selected.equals(saved.get(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST))) {
                editor.putStringSet(HookConfig.KEY_KEEP_BACKGROUND_WHITELIST, selected);
                changed = true;
            }
            if (changed) {
                editor.putBoolean(HookConfig.KEY_REMOTE_READY, true).apply();
            }
        } catch (RuntimeException error) {
            Log.w("[Arashi-Settings]", "Remote settings synchronization unavailable", error);
        }
    }
}
