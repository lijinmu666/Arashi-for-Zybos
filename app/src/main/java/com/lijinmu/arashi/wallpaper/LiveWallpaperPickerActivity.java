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

    /** Independent lock wallpaper is a runtime platform capability, not just an SDK version. */
    public boolean supportsIndependentLock() {
        return LiveWallpaperPickerBridge.supportsIndependentLock(this);
    }

    public boolean supportsHomeOnly() {
        if (supportsIndependentLock()) return true;
        try {
            WallpaperManager manager = WallpaperManager.getInstance(this);
            // Legacy Android can keep an existing lock-only image or migrate a real
            // shared static home image. It cannot preserve a shared live wallpaper.
            return manager.getWallpaperId(WallpaperManager.FLAG_LOCK) > 0
                    || (manager.getWallpaperInfo() == null
                    && manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM) > 0);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private boolean matches(WallpaperInfo info) {
        return info != null && component.equals(info.getComponent());
    }

    private boolean matchesDestination(WallpaperManager manager, int which, boolean independent) {
        if (which == WallpaperManager.FLAG_LOCK) {
            return independent && Build.VERSION.SDK_INT >= 34
                    && matches(manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK));
        }
        if (!matches(manager.getWallpaperInfo())) return false;
        int lockId = manager.getWallpaperId(WallpaperManager.FLAG_LOCK);
        if (which == WallpaperManager.FLAG_SYSTEM) return lockId > 0;
        // In AOSP a shared wallpaper has no independent lock record. Some OEMs
        // may return the same live component for an explicit lock record.
        return lockId < 0 || (independent && Build.VERSION.SDK_INT >= 34
                && matches(manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK)));
    }

    /** Called only after the visible destination is selected, on an IO thread. */
    public String applyWallpaper(int which) {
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
            boolean independent = supportsIndependentLock();
            if (which < 1 || which > 3 || (which == WallpaperManager.FLAG_LOCK && !independent)
                    || (which == WallpaperManager.FLAG_SYSTEM && !supportsHomeOnly())) {
                return "系统当前不支持所选壁纸设置范围";
            }
            if (!LiveWallpaperPickerBridge.apply(this, component, which)) return "系统未接受动态壁纸设置请求";
            // The older void Binder setters do not report whether binding succeeded.
            // Read back the actual component rather than reporting a false success.
            boolean clearedLegacyLock = false;
            for (int attempt = 0; attempt < 15; attempt++) {
                // Legacy platforms require clearing the separate lock image AFTER
                // the new home component has been verified, and only for "both".
                if (!independent && !clearedLegacyLock
                        && which == (WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK)
                        && matches(manager.getWallpaperInfo())
                        && manager.getWallpaperId(WallpaperManager.FLAG_LOCK) > 0) {
                    manager.clear(WallpaperManager.FLAG_LOCK);
                    clearedLegacyLock = true;
                }
                if (matchesDestination(manager, which, independent)) return "";
                Thread.sleep(200);
            }
            return "未能确认所选范围的动态壁纸已生效，请检查系统框架 Hook 是否加载";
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
