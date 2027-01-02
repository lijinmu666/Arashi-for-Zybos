package com.lijinmu.arashi.wallpaper;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;

import com.lijinmu.arashi.ui.BasePage;
import com.lijinmu.arashi.ui.MiuixPages;
import com.lijinmu.arashi.xposed.LiveWallpaperPickerBridge;

/** Small confirmation-only replacement for a missing system picker, not a renderer. */
public final class LiveWallpaperPickerActivity extends BasePage {
    private static final int NATIVE_PICKER = 701;
    private ComponentName component;
    private String wallpaperLabel;

    @Override protected void populate() {
        setResult(RESULT_CANCELED);
        Intent request = getIntent();
        if (request == null || !WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER.equals(request.getAction())) {
            finish();
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                component = request.getParcelableExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        ComponentName.class);
            } else {
                component = request.getParcelableExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT);
            }
        } catch (RuntimeException invalid) {
            finish();
            return;
        }
        if (component == null) {
            finish();
            return;
        }
        // A native picker may have been restored since the alias was enabled. Never
        // apply the wallpaper ourselves in this case; return the native picker's result.
        LiveWallpaperPickerPolicy.syncRegistration(this);
        ComponentName nativePicker = LiveWallpaperPickerPolicy.nativePickerComponent(this);
        if (nativePicker != null) {
            try {
                startActivityForResult(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                        .setComponent(nativePicker)
                        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component), NATIVE_PICKER);
            } catch (RuntimeException unavailable) {
                finish();
            }
            return;
        }
        if (!LiveWallpaperPickerPolicy.enabled(this)
                || LiveWallpaperPickerPolicy.nativePicker(this) != LiveWallpaperPickerPolicy.NativePicker.MISSING) {
            finish();
            return;
        }
        WallpaperInfo info = LiveWallpaperPickerPolicy.wallpaperInfo(this, component);
        if (info == null) {
            finish();
            return;
        }
        CharSequence label = info.loadLabel(getPackageManager());
        wallpaperLabel = label == null || label.length() == 0 ? component.getPackageName() : label.toString();
        MiuixPages.renderLiveWallpaperPicker(this);
    }

    public String getWallpaperLabel() { return wallpaperLabel == null ? "" : wallpaperLabel; }

    /** Called only after the visible confirmation button is pressed, on an IO thread. */
    public String applyWallpaper() {
        try {
            if (!LiveWallpaperPickerPolicy.enabled(this)
                    || LiveWallpaperPickerPolicy.nativePicker(this) != LiveWallpaperPickerPolicy.NativePicker.MISSING) {
                return "接管已关闭，或系统壁纸选择器已恢复";
            }
            if (LiveWallpaperPickerPolicy.wallpaperInfo(this, component) == null) return "动态壁纸服务已不可用";
            WallpaperManager manager = WallpaperManager.getInstance(this);
            if (!manager.isWallpaperSupported() || !manager.isSetWallpaperAllowed()) {
                return "系统不允许设置动态壁纸，请检查「壁纸设置支持」";
            }
            if (!LiveWallpaperPickerBridge.apply(this, component)) return "系统未接受动态壁纸设置请求";
            // The older void Binder setters do not report whether binding succeeded.
            // Read back the actual component rather than reporting a false success.
            for (int attempt = 0; attempt < 15; attempt++) {
                WallpaperInfo active = manager.getWallpaperInfo();
                if (active != null && component.equals(active.getComponent())) return "";
                Thread.sleep(200);
            }
            return "未能确认动态壁纸已生效，请检查系统框架 Hook 是否加载";
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return "设置已中断";
        } catch (Throwable error) {
            String detail = error.getMessage();
            return "设置动态壁纸失败，请确认系统框架 Hook 已加载" +
                    (detail == null || detail.isEmpty() ? "" : "：" + detail);
        }
    }

    public void finishSuccess() {
        setResult(RESULT_OK);
        finish();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == NATIVE_PICKER) {
            setResult(resultCode, data);
            finish();
        }
    }
}
