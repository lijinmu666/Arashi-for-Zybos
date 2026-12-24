package com.lijinmu.arashi.tools;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Submits the selected document unchanged; PackageInstaller validates the APK. */
public final class UpdatePackageInstaller extends BroadcastReceiver {
    private static final String STATUS_ACTION = "com.lijinmu.arashi.UPDATE_INSTALL_STATUS";

    public static void install(Context context, Uri uri) {
        Context app = context.getApplicationContext();
        new Thread(() -> submit(app, uri), "Arashi-UpdateInstaller").start();
    }

    private static void submit(Context context, Uri uri) {
        try {
            submitSource(context, () -> context.getContentResolver().openInputStream(uri), null);
        } catch (IOException | RuntimeException error) {
            show(context, "无法发起安装：" + error.getMessage());
        }
    }

    /** Only online updates must match the running app and advertised version. */
    static void installDownloaded(Context context, File apk, int expectedVersion) throws IOException {
        PackageInfo archive = context.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
        if (archive == null) throw new IOException("下载的文件不是有效的 APK");
        if (!context.getPackageName().equals(archive.packageName)) {
            throw new IOException("安装包不是 Arashi");
        }
        if (archive.getLongVersionCode() != expectedVersion) {
            throw new IOException("安装包版本与更新信息不一致");
        }
        // PackageInstaller still enforces the installed app's signing identity.
        submitSource(context, () -> new FileInputStream(apk), context.getPackageName());
    }

    private interface InputSource {
        InputStream open() throws IOException;
    }

    private static void submitSource(Context context, InputSource source, String packageName) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        int sessionId = -1;
        PendingIntent callback = null;
        boolean committed = false;
        try {
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
            if (packageName != null) params.setAppPackageName(packageName);
            // Creating the session through our own PackageManager records Arashi
            // as its installer. Do not impersonate Shell or another package.
            sessionId = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                try (InputStream input = source.open()) {
                    if (input == null) throw new IOException("无法读取所选文件");
                    try (OutputStream output = session.openWrite("base.apk", 0, -1)) {
                        byte[] buffer = new byte[64 * 1024];
                        int count;
                        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                        session.fsync(output);
                    }
                }
                Intent status = new Intent(context, UpdatePackageInstaller.class).setAction(STATUS_ACTION);
                callback = PendingIntent.getBroadcast(context, sessionId, status,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                session.commit(callback.getIntentSender());
                committed = true;
            }
        } finally {
            if (!committed) {
                if (callback != null) callback.cancel();
                if (sessionId != -1) {
                    try { installer.abandonSession(sessionId); }
                    catch (RuntimeException ignored) { }
                }
            }
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                try {
                    context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException error) {
                    show(context, "无法打开安装确认：" + error.getMessage());
                }
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            show(context, "安装完成");
        } else {
            show(context, "安装失败：" + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }

    private static void show(Context context, String message) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context, message, Toast.LENGTH_LONG).show());
    }
}
