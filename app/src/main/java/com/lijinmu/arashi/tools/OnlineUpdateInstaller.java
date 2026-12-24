package com.lijinmu.arashi.tools;

import android.content.Context;

import com.lijinmu.arashi.BuildConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;

import javax.net.ssl.HttpsURLConnection;

/** Downloads an explicitly requested update, validates its identity and submits it for confirmation. */
public final class OnlineUpdateInstaller {
    public static final int UNKNOWN_PROGRESS = -1;
    public static final int PREPARING_INSTALL = -2;
    private static final long MAX_APK_BYTES = 256L * 1024 * 1024;
    private static final int MAX_REDIRECTS = 8;
    private static final AtomicBoolean running = new AtomicBoolean();

    private OnlineUpdateInstaller() {}

    /** Blocking; call on a worker thread. No browser or silent install. */
    public static void downloadAndInstall(Context context, OnlineUpdateChecker.UpdateInfo update,
                                          IntConsumer progress) throws IOException {
        if (update.versionCode <= BuildConfig.VERSION_CODE) throw new IOException("该版本无需更新");
        if (!running.compareAndSet(false, true)) throw new IOException("已有更新正在下载");
        File apk = null;
        try {
            Context app = context.getApplicationContext();
            apk = File.createTempFile("arashi-update-", ".apk", app.getCacheDir());
            download(update.downloadUrl, apk, progress);
            progress.accept(PREPARING_INSTALL);
            UpdatePackageInstaller.installDownloaded(app, apk, update.versionCode);
        } finally {
            if (apk != null) apk.delete();
            running.set(false);
        }
    }

    // Resolve relative and GitHub release redirects, without accepting insecure schemes.
    private static URI httpsUri(String value) throws IOException {
        try {
            URI uri = URI.create(value);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null) return uri;
        } catch (IllegalArgumentException ignored) { }
        throw new IOException("更新下载地址必须是有效的 HTTPS 链接");
    }

    static void download(String url, File target, IntConsumer progress) throws IOException {
        URI uri = httpsUri(url);
        progress.accept(UNKNOWN_PROGRESS);
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            HttpsURLConnection connection = (HttpsURLConnection) new URL(uri.toString()).openConnection();
            try {
                connection.setConnectTimeout(15_000);
                connection.setReadTimeout(20_000);
                connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("Accept-Encoding", "identity");
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || redirects == MAX_REDIRECTS) throw new IOException("下载链接重定向失败");
                    try {
                        uri = httpsUri(uri.resolve(location).toString());
                    } catch (IllegalArgumentException error) {
                        throw new IOException("无效的下载重定向", error);
                    }
                    continue;
                }
                if (status != 200) throw new IOException("下载失败（HTTP " + status + "）");
                String type = connection.getContentType();
                if (type != null && type.toLowerCase(java.util.Locale.ROOT).startsWith("text/html")) {
                    throw new IOException("下载链接指向网页而不是 APK 文件");
                }
                long total = connection.getContentLengthLong();
                if (total == 0 || total > MAX_APK_BYTES) throw new IOException("安装包大小无效");
                int previous = -1;
                long received = 0;
                if (total > 0) progress.accept(0);
                try (InputStream input = connection.getInputStream();
                     FileOutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        received += count;
                        if (received > MAX_APK_BYTES || (total > 0 && received > total)) {
                            throw new IOException("安装包大小超出限制");
                        }
                        output.write(buffer, 0, count);
                        if (total > 0) {
                            int percent = (int) (received * 100 / total);
                            if (percent != previous) { progress.accept(percent); previous = percent; }
                        }
                    }
                }
                if (received == 0 || (total > 0 && received != total)) throw new IOException("安装包下载不完整");
                progress.accept(100);
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("下载链接重定向过多");
    }
}
