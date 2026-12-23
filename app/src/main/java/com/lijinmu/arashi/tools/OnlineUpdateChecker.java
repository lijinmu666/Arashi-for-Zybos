package com.lijinmu.arashi.tools;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.lijinmu.arashi.BuildConfig;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.net.ssl.HttpsURLConnection;

/** Checks only while the app is opened; never downloads or installs an APK. */
public final class OnlineUpdateChecker {
    public static final String PREFS = "online_update";
    public static final String ENABLED = "enabled";
    private static final String LAST_CHECK = "last_check";
    private static final String VERSION_NAME = "version_name";
    private static final String VERSION_CODE = "version_code";
    private static final String DOWNLOAD_URL = "download_url";
    private static final String ENDPOINT = "https://arashi.lijinmu.com/cloud/update.json";
    private static final long INTERVAL_MS = 30 * 60 * 1000L;
    private static final int MAX_RESPONSE_BYTES = 32 * 1024;
    private static boolean checking;
    private static final List<Consumer<UpdateInfo>> pending = new ArrayList<>();

    private OnlineUpdateChecker() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(ENABLED, true);
    }

    public static final class UpdateInfo {
        public final String versionName;
        public final int versionCode;
        public final String downloadUrl;

        UpdateInfo(String versionName, int versionCode, String downloadUrl) {
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.downloadUrl = downloadUrl;
        }
    }

    public static UpdateInfo available(SharedPreferences prefs) {
        if (!isEnabled(prefs)) return null;
        int code = prefs.getInt(VERSION_CODE, 0);
        String name = prefs.getString(VERSION_NAME, "");
        String url = prefs.getString(DOWNLOAD_URL, "");
        return code > BuildConfig.VERSION_CODE && name != null && !name.trim().isEmpty() && isWebUrl(url)
                ? new UpdateInfo(name, code, url) : null;
    }

    static boolean due(long now, long lastCheck) {
        return lastCheck <= 0 || now < lastCheck || now - lastCheck >= INTERVAL_MS;
    }

    static boolean isWebUrl(String url) {
        if (url == null) return false;
        try {
            URI uri = URI.create(url);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    static UpdateInfo parse(JSONObject json) throws Exception {
        Object rawName = json.get("versionName");
        Object rawCode = json.get("versionCode");
        Object rawUrl = json.get("downloadUrl");
        if (!(rawName instanceof String name) || name.trim().isEmpty()
                || !(rawCode instanceof Number code)
                || !(rawUrl instanceof String url) || !isWebUrl(url)) {
            throw new IllegalArgumentException("Invalid update metadata");
        }
        // Reject fractional, overflowing and non-positive version codes.
        int versionCode = code.intValue();
        if (versionCode <= 0 || code.doubleValue() != versionCode) {
            throw new IllegalArgumentException("Invalid versionCode");
        }
        return new UpdateInfo(name.trim(), versionCode, url);
    }

    public static synchronized void checkIfDue(Context context) {
        SharedPreferences prefs = preferences(context.getApplicationContext());
        long now = System.currentTimeMillis();
        if (!isEnabled(prefs) || checking || !due(now, prefs.getLong(LAST_CHECK, 0))) return;

        startCheck(prefs, now);
    }

    /** Manual checks ignore the automatic switch and cooldown, joining any active request.
     * Completion runs on the worker thread; null indicates a failed request. */
    public static synchronized void checkNow(Context context, Consumer<UpdateInfo> completion) {
        pending.add(completion);
        if (!checking) startCheck(preferences(context.getApplicationContext()), System.currentTimeMillis());
    }

    // Caller holds the class lock. Manual checks also refresh the automatic cooldown.
    private static void startCheck(SharedPreferences prefs, long now) {
        checking = true;
        prefs.edit().putLong(LAST_CHECK, now).apply();
        new Thread(() -> {
            UpdateInfo result = null;
            try {
                UpdateInfo info = fetch();
                prefs.edit()
                        .putString(VERSION_NAME, info.versionName)
                        .putInt(VERSION_CODE, info.versionCode)
                        .putString(DOWNLOAD_URL, info.downloadUrl)
                        .apply();
                result = info;
            } catch (Exception error) {
                // Keep the last valid result and never interrupt normal app use.
                Log.w("Arashi-Update", "Update check failed", error);
            } finally {
                List<Consumer<UpdateInfo>> callbacks;
                synchronized (OnlineUpdateChecker.class) {
                    checking = false;
                    callbacks = new ArrayList<>(pending);
                    pending.clear();
                }
                for (Consumer<UpdateInfo> callback : callbacks) {
                    try { callback.accept(result); }
                    catch (RuntimeException error) { Log.w("Arashi-Update", "Update callback failed", error); }
                }
            }
        }, "Arashi-OnlineUpdate").start();
    }

    private static UpdateInfo fetch() throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
        try {
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Cache-Control", "no-cache");
            if (connection.getResponseCode() != 200) {
                throw new IllegalStateException("HTTP " + connection.getResponseCode());
            }
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_RESPONSE_BYTES) {
                        throw new IllegalArgumentException("Update metadata too large");
                    }
                    output.write(buffer, 0, count);
                }
                return parse(new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8)));
            }
        } finally {
            connection.disconnect();
        }
    }
}
