package com.lijinmu.arashi.xposed;

public final class HookConfig {
    private HookConfig() {}

    public static final String PREF_NAME = "hook_settings";
    public static final String KEY_BLOCK_TCP_LOGIN_FAIL = "hook_block_tcp_login_fail";
    public static final String KEY_BOOT_ANIMATION_NO_WAIT = "hook_boot_animation_no_wait";
    public static final String KEY_DISABLE_INSTALLER_AUTH = "hook_disable_installer_auth";
    public static final String KEY_ALLOW_WIRELESS_DEBUGGING = "hook_allow_wireless_debugging";
    public static final String KEY_DISABLE_FORCED_FREEZE = "hook_disable_forced_freeze";
    public static final String KEY_DISABLE_PADMS_WATCHDOG = "hook_disable_padms_watchdog";
    public static final String KEY_ALLOW_ZYB_SYSTEM_API = "hook_allow_zyb_system_api";
    public static final String KEY_DISABLE_SN_PACKAGE_FILTER = "hook_disable_sn_package_filter";
    public static final String KEY_BLOCK_APP_UNINSTALL = "hook_block_app_uninstall";
    public static final String KEY_REMOTE_READY = "remote_config_ready";

public static final boolean DEFAULT_ENABLED = true;

    // Kept for users upgrading from the single PackageInstaller switch.
    public static final String KEY_EXTERNAL_INSTALL = "hook_external_install";
    public static final String KEY_PACKAGE_INSTALL = "hook_package_install";
    public static final String KEY_PACKAGE_UPDATE = "hook_package_update";
    public static final String KEY_PACKAGE_INSTALLER_ERROR_TEXT = "hook_package_installer_error_text";
    public static final String KEY_SHELL_INSTALL = "hook_shell_install";
    public static final String KEY_CLEAR_BLACKLIST = "hook_clear_blacklist";

public static final String KEY_CAPTIVE_PORTAL = "hook_captive_portal";

    public static final String KEY_ALLOW_USB = "hook_allow_usb";
    public static final String KEY_RECORD_INTERNAL_AUDIO = "hook_record_internal_audio";
    public static final String KEY_KEEP_NAVIGATION = "hook_keep_navigation";
    public static final String KEY_FIX_FREEFORM = "hook_fix_freeform";
    public static final String KEY_RESTORE_OVERVIEW = "hook_restore_overview";
    public static final String KEY_RECENTS_TASK_MENU = "hook_recents_task_menu";
    public static final String KEY_NOTIFICATION_LONG_PRESS = "hook_notification_long_press";
    public static final String KEY_NOTIFICATION_REPLY = "hook_notification_reply";
    public static final String KEY_AOSP_STATUS_ICONS = "hook_aosp_status_icons";
    // Kept only to migrate preferences saved by versions with three separate switches.
    public static final String KEY_AOSP_BLUETOOTH = "hook_aosp_bluetooth";
    public static final String KEY_AOSP_WIFI = "hook_aosp_wifi";
    public static final String KEY_AOSP_BATTERY = "hook_aosp_battery";
    public static final String KEY_SYSTEMUI_MONET = "hook_systemui_monet";
    public static final String KEY_LEGACY_POWER_MENU = "hook_legacy_power_menu";
    public static final String KEY_UNLIMITED_NOTIFICATION_ICONS = "hook_unlimited_notification_icons";
    public static final String KEY_STATUS_BAR_DATE = "hook_status_bar_date";
    public static final String KEY_HIDE_SHORTCUT_BADGE = "hook_hide_shortcut_badge";
    public static final String KEY_RESTORE_SYSTEM_ICON_MASK = "hook_restore_system_icon_mask";
    public static final String KEY_IOS_ICONS = "hook_ios_icons";
    public static final String KEY_IOS_SYSTEM_ICON_MASK = "hook_ios_system_icon_mask";
    public static final String KEY_LAUNCHER_ICON_SIZE = "hook_launcher_icon_size";
    public static final String KEY_LAUNCHER_NOTIFICATION_COUNT = "hook_launcher_notification_count";
    public static final String KEY_LAUNCHER_ICON_SIZE_SMALL = "hook_launcher_icon_size_small";
    public static final String KEY_LAUNCHER_DRAWER = "hook_launcher_drawer";
    public static final String KEY_LAUNCHER_LONG_PRESS = "hook_launcher_long_press";
    public static final String KEY_LAUNCHER_ICON_MENU = "hook_launcher_icon_menu";
    public static final String KEY_LAUNCHER_SHORTCUT_REMOVAL = "hook_launcher_shortcut_removal";
    public static final String KEY_ALLOW_WALLPAPER = "hook_allow_wallpaper";
    public static final String KEY_TAKEOVER_LIVE_WALLPAPER_PICKER = "hook_takeover_live_wallpaper_picker";
    public static final String KEY_AOSP_APP_DETAILS = "hook_aosp_app_details";
    public static final String KEY_CLEAR_DETAIL_BLACK = "hook_clear_detail_black";

    public static final String KEY_DEV_OPTIONS = "hook_dev_options";
    public static final String KEY_HIDE_SETTINGS_USER_MANUAL = "hook_hide_settings_user_manual";
    public static final String KEY_HIDE_SETTINGS_FEEDBACK = "hook_hide_settings_feedback";
    public static final String KEY_DEV_OPTIONS_MENU = "hook_dev_options_menu";
    public static final String KEY_KEEP_BACKGROUND = "hook_keep_background";
    public static final String KEY_KEEP_BACKGROUND_WHITELIST = "hook_keep_background_whitelist";

    /** Version requirements always take precedence over defaults and saved values. */
    public static boolean isVersionSupported(String key) {
        if (KEY_IOS_ICONS.equals(key)) return false;
        if (KEY_RECORD_INTERNAL_AUDIO.equals(key)) return BehaviorCompatibility.isScreenRecordingSupported();
        if (KEY_DISABLE_FORCED_FREEZE.equals(key)) return BehaviorCompatibility.isForcedFreezeSupported();
        if (KEY_DISABLE_INSTALLER_AUTH.equals(key)) return BehaviorCompatibility.isInstallerAuthSupported();
        if (KEY_DISABLE_PADMS_WATCHDOG.equals(key)) return BehaviorCompatibility.isPadMsWatchdogSupported();
        return !BehaviorCompatibility.requiresVersion(key) || BehaviorCompatibility.isSupported();
    }

    /** A missing preference follows the preset; only user actions store a Boolean. */
    public enum SwitchMode { DEFAULT, ENABLED, DISABLED }

    public static SwitchMode switchMode(java.util.Map<String, ?> values, String key) {
        Object saved = values.get(key);
        if (saved instanceof Boolean) return (Boolean) saved ? SwitchMode.ENABLED : SwitchMode.DISABLED;
        if (KEY_PACKAGE_INSTALL.equals(key) || KEY_PACKAGE_UPDATE.equals(key)
                || KEY_PACKAGE_INSTALLER_ERROR_TEXT.equals(key)) {
            Object legacy = values.get(KEY_EXTERNAL_INSTALL);
            if (legacy instanceof Boolean) {
                return (Boolean) legacy ? SwitchMode.ENABLED : SwitchMode.DISABLED;
            }
        }
        if (KEY_AOSP_STATUS_ICONS.equals(key)
                && (values.containsKey(KEY_AOSP_BLUETOOTH)
                || values.containsKey(KEY_AOSP_WIFI) || values.containsKey(KEY_AOSP_BATTERY))) {
            return statusBarIconsEnabled(values) ? SwitchMode.ENABLED : SwitchMode.DISABLED;
        }
        return SwitchMode.DEFAULT;
    }

    /** Availability never changes the stored mode, even across firmware updates. */
    public static boolean isEnabled(java.util.Map<String, ?> values, String key) {
        return isEnabled(values, key, false);
    }

    /** Settings-page override; runtime callers retain normal compatibility checks. */
    public static boolean isEnabled(java.util.Map<String, ?> values, String key,
                                    boolean ignoreRestrictions) {
        if (KEY_IOS_ICONS.equals(key)) return false;
        if (KEY_HIDE_SHORTCUT_BADGE.equals(key)) return false;
        if (!ignoreRestrictions && !isVersionSupported(key)) return false;
        SwitchMode mode = switchMode(values, key);
        return mode == SwitchMode.DEFAULT ? defaultEnabled(key, ignoreRestrictions) : mode == SwitchMode.ENABLED;
    }

    public static boolean defaultEnabled(String key) {
        if (KEY_IOS_ICONS.equals(key)) return false;
        return defaultEnabled(key, false);
    }

    private static boolean defaultEnabled(String key, boolean ignoreRestrictions) {
        if (KEY_ALLOW_ZYB_SYSTEM_API.equals(key) || KEY_DISABLE_SN_PACKAGE_FILTER.equals(key)) return false;
        if (KEY_IOS_ICONS.equals(key)) return false;
        if (!ignoreRestrictions && !isVersionSupported(key)) return false;
        // All items in the Installation and Restrictions categories default to enabled.
        if (KEY_EXTERNAL_INSTALL.equals(key)
                || KEY_PACKAGE_INSTALL.equals(key)
                || KEY_PACKAGE_UPDATE.equals(key)
                || KEY_PACKAGE_INSTALLER_ERROR_TEXT.equals(key)
                || KEY_SHELL_INSTALL.equals(key)
                || KEY_DISABLE_INSTALLER_AUTH.equals(key)
                || KEY_CLEAR_BLACKLIST.equals(key)
                || KEY_ALLOW_WIRELESS_DEBUGGING.equals(key)
                || KEY_BLOCK_APP_UNINSTALL.equals(key)
                || KEY_DISABLE_PADMS_WATCHDOG.equals(key)
                || KEY_DISABLE_FORCED_FREEZE.equals(key)
                || KEY_CAPTIVE_PORTAL.equals(key)
                || KEY_ALLOW_USB.equals(key)) return true;
        return !KEY_LAUNCHER_SHORTCUT_REMOVAL.equals(key)
                && !KEY_LAUNCHER_LONG_PRESS.equals(key)
                && !KEY_LAUNCHER_ICON_MENU.equals(key)
                && !KEY_LAUNCHER_DRAWER.equals(key)
                && !KEY_LAUNCHER_ICON_SIZE.equals(key)
                && !KEY_LAUNCHER_NOTIFICATION_COUNT.equals(key)
                && !KEY_LAUNCHER_ICON_SIZE_SMALL.equals(key)
                && !KEY_BOOT_ANIMATION_NO_WAIT.equals(key)
                && !KEY_AOSP_APP_DETAILS.equals(key)
                && !KEY_UNLIMITED_NOTIFICATION_ICONS.equals(key)
                && !KEY_AOSP_STATUS_ICONS.equals(key)
                && !KEY_LEGACY_POWER_MENU.equals(key)
                && !KEY_SYSTEMUI_MONET.equals(key)
                && !KEY_AOSP_BLUETOOTH.equals(key)
                && !KEY_AOSP_WIFI.equals(key)
                && !KEY_AOSP_BATTERY.equals(key)
                && !KEY_FIX_FREEFORM.equals(key)
                && !KEY_RESTORE_OVERVIEW.equals(key)
                && !KEY_RECENTS_TASK_MENU.equals(key)
                && !KEY_NOTIFICATION_LONG_PRESS.equals(key)
                && !KEY_NOTIFICATION_REPLY.equals(key)
                && !KEY_BLOCK_TCP_LOGIN_FAIL.equals(key)
                && !KEY_KEEP_NAVIGATION.equals(key)
                && !KEY_STATUS_BAR_DATE.equals(key)
                && !KEY_RESTORE_SYSTEM_ICON_MASK.equals(key)
                && !KEY_IOS_ICONS.equals(key)
                && !KEY_IOS_SYSTEM_ICON_MASK.equals(key)
                && !KEY_HIDE_SETTINGS_USER_MANUAL.equals(key)
                && !KEY_HIDE_SETTINGS_FEEDBACK.equals(key)
                && !KEY_DEV_OPTIONS_MENU.equals(key)
                && !KEY_KEEP_BACKGROUND.equals(key)
                && !KEY_TAKEOVER_LIVE_WALLPAPER_PICKER.equals(key);
    }

    public static final String KEY_BLOCK_DEFAULT_BROWSER = "hook_block_default_browser";

    public static String[] keys() {
        return new String[] {
                KEY_LAUNCHER_ICON_MENU,
                KEY_DISABLE_FORCED_FREEZE, KEY_DISABLE_PADMS_WATCHDOG, KEY_DISABLE_INSTALLER_AUTH, KEY_ALLOW_WIRELESS_DEBUGGING, KEY_BLOCK_APP_UNINSTALL,
                KEY_ALLOW_ZYB_SYSTEM_API, KEY_DISABLE_SN_PACKAGE_FILTER,
                KEY_BOOT_ANIMATION_NO_WAIT, KEY_AOSP_APP_DETAILS, KEY_BLOCK_TCP_LOGIN_FAIL, KEY_EXTERNAL_INSTALL,
                KEY_PACKAGE_INSTALL, KEY_PACKAGE_UPDATE, KEY_PACKAGE_INSTALLER_ERROR_TEXT, KEY_SHELL_INSTALL,
                KEY_CLEAR_BLACKLIST, KEY_CAPTIVE_PORTAL, KEY_IOS_SYSTEM_ICON_MASK,
                KEY_ALLOW_USB, KEY_LEGACY_POWER_MENU, KEY_UNLIMITED_NOTIFICATION_ICONS,
                KEY_RECORD_INTERNAL_AUDIO, KEY_FIX_FREEFORM, KEY_RESTORE_OVERVIEW, KEY_RECENTS_TASK_MENU, KEY_NOTIFICATION_LONG_PRESS, KEY_NOTIFICATION_REPLY, KEY_KEEP_NAVIGATION, KEY_STATUS_BAR_DATE, KEY_AOSP_STATUS_ICONS, KEY_SYSTEMUI_MONET, KEY_RESTORE_SYSTEM_ICON_MASK, KEY_LAUNCHER_SHORTCUT_REMOVAL, KEY_LAUNCHER_LONG_PRESS, KEY_LAUNCHER_DRAWER, KEY_LAUNCHER_ICON_SIZE, KEY_LAUNCHER_ICON_SIZE_SMALL, KEY_LAUNCHER_NOTIFICATION_COUNT, KEY_ALLOW_WALLPAPER, KEY_TAKEOVER_LIVE_WALLPAPER_PICKER, KEY_CLEAR_DETAIL_BLACK, KEY_DEV_OPTIONS, KEY_DEV_OPTIONS_MENU,
                KEY_HIDE_SETTINGS_USER_MANUAL, KEY_HIDE_SETTINGS_FEEDBACK, KEY_KEEP_BACKGROUND, KEY_BLOCK_DEFAULT_BROWSER
        };
    }

    public static boolean statusBarIconsEnabled(java.util.Map<String, ?> values) {
        Object unified = values.get(KEY_AOSP_STATUS_ICONS);
        if (unified instanceof Boolean) return (Boolean) unified;
        return Boolean.TRUE.equals(values.get(KEY_AOSP_BLUETOOTH))
                || Boolean.TRUE.equals(values.get(KEY_AOSP_WIFI))
                || Boolean.TRUE.equals(values.get(KEY_AOSP_BATTERY));
    }
}


